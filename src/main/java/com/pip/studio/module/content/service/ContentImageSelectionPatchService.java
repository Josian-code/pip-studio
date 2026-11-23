package com.pip.studio.module.content.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.ContentImageEditOperationEnum;
import com.pip.studio.common.enums.ContentMediaRoleEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.content.model.dto.ContentDocumentDTO;
import com.pip.studio.module.content.model.dto.ContentImageEditTargetDTO;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;

/** 基于冻结母稿构造五种单图候选；无模型、存储、费用或工作稿写入。 */
@Service
@RequiredArgsConstructor
public class ContentImageSelectionPatchService {
    /** 原文档媒体清单上限；新增位置须在报价前判定，而非收费后才拒绝候选。 */
    private static final int MAX_MEDIA_REFS = 20;
    private final ContentDocumentService documents;
    private final ContentRichTextService richText;
    private final Validator validator;

    /**
     * 报价前校验精确目标并返回实际原图引用；新增位置没有原图。
     * @param original 已保存的原文档
     * @param target 用户选择的互斥位置
     * @return 原位置图片证据，不按相同asset全局搜索替代位置
     */
    public ContentDocumentDTO.MediaRef validateTarget(ContentDocumentDTO original, ContentImageEditTargetDTO target) {
        if (original == null || target == null || !validator.validate(target).isEmpty()) invalid();
        documents.validate(original, false);
        var operation = target.operation();
        boolean gallery = operation == ContentImageEditOperationEnum.APPEND_GALLERY
                || operation == ContentImageEditOperationEnum.REPLACE_GALLERY
                || operation == ContentImageEditOperationEnum.CROP && target.role() == ContentMediaRoleEnum.GALLERY;
        if (gallery) {
            if (!Objects.equals(original.schemaVersion(), ContentDocumentService.IMAGE_SCHEMA_VERSION)) invalid();
            if (operation == ContentImageEditOperationEnum.APPEND_GALLERY) {
                if (original.media().size() >= MAX_MEDIA_REFS) invalid();
                return null;
            }
            if (target.mediaIndex() >= original.media().size()) conflict();
            var ref = original.media().get(target.mediaIndex());
            if (!Objects.equals(ref.assetId(), target.sourceAssetId())) conflict();
            return ref;
        }
        if (!List.of(ContentDocumentService.RICH_SCHEMA_VERSION, ContentDocumentService.MEDIA_SCHEMA_VERSION)
                .contains(original.schemaVersion())) invalid();
        if (operation == ContentImageEditOperationEnum.SET_COVER
                || operation == ContentImageEditOperationEnum.CROP && target.role() == ContentMediaRoleEnum.COVER) {
            var cover = original.media().stream().filter(ref -> ref.role() == ContentMediaRoleEnum.COVER)
                    .findFirst().orElse(null);
            if (!Objects.equals(cover == null ? null : cover.assetId(), target.sourceAssetId())) conflict();
            if (cover == null && original.media().size() >= MAX_MEDIA_REFS) invalid();
            return cover;
        }
        if (operation == ContentImageEditOperationEnum.INSERT_INLINE) {
            if (original.media().size() >= MAX_MEDIA_REFS) invalid();
            var blocks = original.richText().path("content");
            if (!(blocks instanceof ArrayNode) || target.afterBlockIndex() >= blocks.size()) conflict();
            return null;
        }
        var node = node(original.richText(), target.nodePath());
        if (!"image".equals(node.path("type").asText())
                || !target.sourceAssetId().toString().equals(node.at("/attrs/assetId").asText())) conflict();
        return original.media().stream().filter(ref -> ref.role() == ContentMediaRoleEnum.INLINE
                && ref.assetId().equals(target.sourceAssetId())).findFirst().orElseThrow(
                        () -> new BusinessException(Code.CONTENT_REVISION_INVALID));
    }

    /**
     * 仅修改冻结位置并重建有序去重inline清单，正文重复引用与封面角色分开保留。
     * @param original 不可变母稿值
     * @param target 已冻结且再次校验的目标
     * @param generated 新素材的真实不可变图片证据
     * @return 完整且经原Codec校验的候选，母稿保持不变
     */
    public ContentDocumentDTO replace(ContentDocumentDTO original, ContentImageEditTargetDTO target,
            ContentDocumentDTO.MediaRef generated) {
        validateTarget(original, target);
        if (generated == null || !validator.validate(generated).isEmpty() || generated.role() != target.role()) invalid();
        var media = new ArrayList<>(original.media());
        JsonNode tree = original.richText() == null ? null : original.richText().deepCopy();
        int schema = original.schemaVersion();
        switch (target.operation()) {
            case APPEND_GALLERY -> media.add(generated);
            case REPLACE_GALLERY -> media.set(target.mediaIndex(), generated);
            case SET_COVER -> {
                media.removeIf(ref -> ref.role() == ContentMediaRoleEnum.COVER);
                media.add(generated);
                schema = ContentDocumentService.MEDIA_SCHEMA_VERSION;
            }
            case INSERT_INLINE -> {
                var blocks = (ArrayNode) tree.get("content");
                var image = blocks.objectNode().put("type", "image");
                image.putObject("attrs").put("assetId", generated.assetId().toString()).put("alt", "");
                blocks.insert(target.afterBlockIndex() + 1, image);
                media = inlineMedia(original, tree, generated);
                schema = ContentDocumentService.MEDIA_SCHEMA_VERSION;
            }
            case REPLACE_INLINE -> {
                var image = (ObjectNode) node(tree, target.nodePath());
                ((ObjectNode) image.get("attrs")).put("assetId", generated.assetId().toString());
                media = inlineMedia(original, tree, generated);
            }
            case CROP -> throw new BusinessException(Code.CONTENT_REVISION_INVALID, "裁切请使用确定性裁切动作");
        }
        return documents.validate(new ContentDocumentDTO(schema, original.contentType(), original.presentationSubtype(),
                original.title(), original.summary(), original.markdown(), media, tree,
                original.mediaAssets(), original.contentPlan()), false);
    }

    /**
     * 用新的不可变图片替换裁切目标，沿用同一份图片位置校验和文档 Codec。
     *
     * @param original 当前工作稿
     * @param target 裁切位置
     * @param generated 裁切后图片证据
     * @return 回写后的完整工作稿文档
     */
    public ContentDocumentDTO replaceCrop(ContentDocumentDTO original, ContentImageEditTargetDTO target,
            ContentDocumentDTO.MediaRef generated) {
        validateTarget(original, target);
        if (target.role() == ContentMediaRoleEnum.GALLERY) {
            return replace(original, new ContentImageEditTargetDTO(ContentImageEditOperationEnum.REPLACE_GALLERY,
                    ContentMediaRoleEnum.GALLERY, target.mediaIndex(), null, null, target.sourceAssetId()), generated);
        }
        if (target.role() == ContentMediaRoleEnum.COVER) {
            return replace(original, new ContentImageEditTargetDTO(ContentImageEditOperationEnum.SET_COVER,
                    ContentMediaRoleEnum.COVER, null, null, null, target.sourceAssetId()), generated);
        }
        return replace(original, new ContentImageEditTargetDTO(ContentImageEditOperationEnum.REPLACE_INLINE,
                ContentMediaRoleEnum.INLINE, null, target.nodePath(), null, target.sourceAssetId()), generated);
    }

    /**
     * 判断当前工作稿是否已经采用了指定裁切请求产生的图片。
     *
     * <p>裁切请求恢复时，当前工作稿的 CAS 通常已经前进，不能再用旧正文版本
     * 重新执行一次保存；这里只验证目标位置仍然指向原请求的派生资产。</p>
     */
    public boolean cropResultMatches(ContentDocumentDTO document, ContentImageEditTargetDTO target, Long assetId) {
        if (document == null || target == null || assetId == null || assetId <= 0) return false;
        try {
            if (!validator.validate(target).isEmpty()) return false;
            documents.validate(document, false);
            return switch (target.role()) {
                case GALLERY -> target.mediaIndex() != null && target.mediaIndex() < document.media().size()
                        && Objects.equals(document.media().get(target.mediaIndex()).assetId(), assetId);
                case COVER -> document.media().stream()
                        .anyMatch(ref -> ref.role() == ContentMediaRoleEnum.COVER
                                && Objects.equals(ref.assetId(), assetId));
                case INLINE -> {
                    JsonNode image = node(document.richText(), target.nodePath());
                    yield "image".equals(image.path("type").asText())
                            && Objects.equals(image.at("/attrs/assetId").asLong(), assetId);
                }
            };
        } catch (RuntimeException exception) {
            return false;
        }
    }

    private ArrayList<ContentDocumentDTO.MediaRef> inlineMedia(ContentDocumentDTO original, JsonNode tree,
            ContentDocumentDTO.MediaRef generated) {
        var refs = new LinkedHashMap<Long, ContentDocumentDTO.MediaRef>();
        for (var ref : original.media()) {
            if (ref.role() == ContentMediaRoleEnum.INLINE) refs.put(ref.assetId(), ref);
        }
        var previous = refs.put(generated.assetId(), generated);
        if (previous != null && !previous.image().equals(generated.image())) invalid();
        var result = new ArrayList<ContentDocumentDTO.MediaRef>();
        for (Long id : richText.inspect(tree, true).imageIds()) {
            var ref = refs.get(id);
            if (ref == null) invalid();
            result.add(ref);
        }
        original.media().stream().filter(ref -> ref.role() == ContentMediaRoleEnum.COVER).forEach(result::add);
        return result;
    }

    private JsonNode node(JsonNode tree, List<Integer> path) {
        JsonNode current = tree;
        for (Integer index : path) {
            if (!(current.get("content") instanceof ArrayNode children) || index >= children.size()) conflict();
            current = current.get("content").get(index);
        }
        return current;
    }

    private void invalid() {
        throw new BusinessException(Code.CONTENT_REVISION_INVALID, "图片操作或位置不合法");
    }

    private void conflict() {
        throw new BusinessException(Code.CONTENT_REVISION_CONFLICT, "原图片位置已变化，请重新审阅工作稿");
    }
}
