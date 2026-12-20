package com.pip.studio.module.publish.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.enums.ContentMediaRoleEnum;
import com.pip.studio.common.enums.CreationContentTypeEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.account.model.dto.PlatformRuleSpecDTO;
import com.pip.studio.module.account.model.dto.PlatformSceneRefDTO;
import com.pip.studio.module.account.service.PlatformSceneResourceQueryService;
import com.pip.studio.module.account.service.PlatformRuleValidationService;
import com.pip.studio.module.content.model.dto.ContentDocumentDTO;
import com.pip.studio.module.content.service.ContentDocumentService;
import com.pip.studio.module.material.model.dto.ImmutableImageRefDTO;
import com.pip.studio.module.publish.service.adapter.PublishPackageProjector;
import com.pip.studio.module.publish.service.adapter.PublishPackageProjectorRegistry;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 当前实例的无副作用平台投影探针。只使用内存中的合成作品和图片证据，不接触租户资产。
 */
@Service
@RequiredArgsConstructor
public class SyntheticPublishProjectionService {
    /** 合成素材固定 ID 只存在于本次调用内，不可作为业务或平台媒体 ID。 */
    private static final long INLINE_ASSET_ID = 910001L;
    private static final long COVER_ASSET_ID = 910002L;
    private static final long GALLERY_ASSET_ID = 910003L;
    /** 合成图片的稳定摘要；仅用于构造不可变证据，不代表任何真实文件。 */
    private static final String INLINE_CHECKSUM =
            "0000000000000000000000000000000000000000000000000000000000000001";
    private static final String COVER_CHECKSUM =
            "0000000000000000000000000000000000000000000000000000000000000002";
    private static final String GALLERY_CHECKSUM =
            "0000000000000000000000000000000000000000000000000000000000000003";
    private static final String ARTICLE_SUBTYPE = "richArticle";
    private static final String IMAGE_SUBTYPE = "imageGallery";

    private final ObjectMapper objectMapper;
    private final ContentDocumentService contentDocumentService;
    private final PlatformRuleValidationService ruleValidationService;
    private final PublishMediaManifestValidationService mediaValidationService;
    private final PublishPackageProjectorRegistry projectorRegistry;
    private final PlatformSceneResourceQueryService sceneResources;

    /**
     * 用当前已部署投影器、字段规则和媒体规则检查最小合成作品。
     *
     * @param scene 固定平台场景
     * @param rule 固定规则版本
     * @return 合成投影、字段和媒体门禁是否全部通过
     */
    public boolean supported(PlatformSceneRefDTO scene, PlatformRuleSpecDTO rule) {
        try {
            if (scene == null || rule == null) return false;
            PublishPackageProjector projector = projectorRegistry.require(rule.adapterKey(), scene);
            ContentDocumentDTO document = document(scene, rule);
            contentDocumentService.validate(document, true);
            Map<Long, ImmutableImageRefDTO> verified = verifiedImages(document);
            ObjectNode requestedFields = requestedFields(scene, rule);
            var styleTemplate = sceneResources.activeStyleTemplate(scene, rule);
            var projection = projector.project(document, requestedFields, verified, styleTemplate);
            if (projection == null || projection.fields() == null || projection.mediaManifest() == null
                    || !ruleValidationService.acceptsFields(rule, projection.fields()) || !projector.acceptsFields(projection.fields())) {
                return false;
            }
            if (projection.mediaManifest().has("schemaVersion")) {
                mediaValidationService.validateFrozenImages(projection.mediaManifest(), rule, verified);
            } else {
                mediaValidationService.validate(1L, projection.mediaManifest(), rule);
            }
            return true;
        } catch (BusinessException | IllegalArgumentException exception) {
            return false;
        }
    }

    private ContentDocumentDTO document(PlatformSceneRefDTO scene, PlatformRuleSpecDTO rule) {
        if (CreationContentTypeEnum.ARTICLE.getValue().equals(scene.contentType())
                && ARTICLE_SUBTYPE.equals(scene.presentationSubtype())) {
            boolean inline = hasRole(rule, "inlineImages");
            boolean cover = hasRole(rule, "cover");
            List<ContentDocumentDTO.MediaRef> media = new java.util.ArrayList<>();
            if (inline) media.add(media(INLINE_ASSET_ID, ContentMediaRoleEnum.INLINE, INLINE_CHECKSUM,
                    rule, "inlineImages"));
            if (cover) media.add(media(COVER_ASSET_ID, ContentMediaRoleEnum.COVER, COVER_CHECKSUM,
                    rule, "cover"));
            Integer schema = media.isEmpty()
                    ? ContentDocumentService.RICH_SCHEMA_VERSION
                    : ContentDocumentService.MEDIA_SCHEMA_VERSION;
            return new ContentDocumentDTO(schema, CreationContentTypeEnum.ARTICLE, ARTICLE_SUBTYPE,
                    "离线合成标题", "离线合成摘要", "",
                    media, articleTree(inline));
        }
        if (CreationContentTypeEnum.IMAGE.getValue().equals(scene.contentType())
                && IMAGE_SUBTYPE.equals(scene.presentationSubtype())) {
            return new ContentDocumentDTO(ContentDocumentService.IMAGE_SCHEMA_VERSION,
                    CreationContentTypeEnum.IMAGE, IMAGE_SUBTYPE, "离线合成图片", "离线合成说明", "",
                    List.of(media(GALLERY_ASSET_ID, ContentMediaRoleEnum.GALLERY, GALLERY_CHECKSUM,
                            rule, "images")), null);
        }
        throw new IllegalArgumentException("unsupported synthetic scene");
    }

    private ObjectNode articleTree(boolean inline) {
        ObjectNode root = objectMapper.createObjectNode().put("type", "doc");
        ArrayNode content = root.putArray("content");
        content.add(objectMapper.createObjectNode().put("type", "paragraph")
                .putArray("content").add(objectMapper.createObjectNode()
                        .put("type", "text").put("text", "离线合成正文")));
        if (inline) {
            content.add(objectMapper.createObjectNode().put("type", "image")
                    .set("attrs", objectMapper.createObjectNode()
                            .put("assetId", String.valueOf(INLINE_ASSET_ID)).put("alt", "离线合成图片")));
        }
        return root;
    }

    private ObjectNode requestedFields(PlatformSceneRefDTO scene, PlatformRuleSpecDTO rule) {
        ObjectNode fields = objectMapper.createObjectNode();
        if (!CreationContentTypeEnum.ARTICLE.getValue().equals(scene.contentType())) return fields;
        var properties = rule.fieldsSchema().path("properties");
        properties.fieldNames().forEachRemaining(key -> {
            if ("author".equals(key)) fields.put(key, "离线合成作者");
            else if (!"title".equals(key) && !"content".equals(key) && !"digest".equals(key)) {
                fields.put(key, "离线合成字段");
            }
        });
        return fields;
    }

    private boolean hasRole(PlatformRuleSpecDTO rule, String role) {
        return rule.mediaRules().stream().anyMatch(value -> role.equals(value.role()));
    }

    private ContentDocumentDTO.MediaRef media(long assetId, ContentMediaRoleEnum role, String checksum,
            PlatformRuleSpecDTO rule, String ruleRole) {
        var mediaRule = rule.mediaRules().stream().filter(value -> ruleRole.equals(value.role())).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("synthetic media role missing"));
        String contentType = mediaRule.mimeTypes().stream()
                .filter(value -> "image/jpeg".equals(value) || "image/png".equals(value))
                .findFirst().orElseThrow(() -> new IllegalArgumentException("synthetic image MIME unsupported"));
        long sizeBytes = mediaRule.maxBytes() == null ? 1024L : Math.min(1024L, mediaRule.maxBytes());
        int width = mediaRule.minWidthPx() == null ? 100 : mediaRule.minWidthPx();
        int height = mediaRule.minHeightPx() == null ? 100 : mediaRule.minHeightPx();
        if (mediaRule.maxWidthPx() != null) width = Math.min(width, mediaRule.maxWidthPx());
        if (mediaRule.maxHeightPx() != null) height = Math.min(height, mediaRule.maxHeightPx());
        return new ContentDocumentDTO.MediaRef(assetId, role,
                new ContentDocumentDTO.ImageEvidence(1, contentType, sizeBytes, width, height, checksum));
    }

    private Map<Long, ImmutableImageRefDTO> verifiedImages(ContentDocumentDTO document) {
        Map<Long, ImmutableImageRefDTO> result = new HashMap<>();
        for (var media : document.media()) {
            var image = media.image();
            result.put(media.assetId(), new ImmutableImageRefDTO(image.schemaVersion(), media.assetId(),
                    1L, "synthetic.png", image.contentType(), image.sizeBytes(), image.width(),
                    image.height(), image.checksum()));
        }
        return result;
    }
}
