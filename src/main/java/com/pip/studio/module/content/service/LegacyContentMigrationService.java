package com.pip.studio.module.content.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.CreationContentTypeEnum;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.content.entity.TbContentBody;
import com.pip.studio.module.content.entity.TbContentItem;
import com.pip.studio.module.content.model.dto.LegacyStickerPlanEvidenceDTO;
import com.pip.studio.module.content.mapper.TbContentBodyMapper;
import com.pip.studio.module.content.mapper.TbContentItemMapper;
import com.pip.studio.module.content.mapper.TbArticleMapper;
import com.pip.studio.module.content.entity.TbArticle;
import com.pip.studio.module.content.model.dto.LegacyContentSnapshotDTO;
import com.pip.studio.module.content.model.dto.LegacyContentImageDTO;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.material.service.ImmutableImageService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Objects;
import java.util.List;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import org.jsoup.Jsoup;
import org.commonmark.parser.Parser;
import org.commonmark.renderer.html.HtmlRenderer;

/** 旧作品读取与快照核验；不覆盖旧表，不读取外链，不自动猜测图片顺序或生成方式。 */
@Service
@RequiredArgsConstructor
public class LegacyContentMigrationService {
    /** 中立图片组上限；超出时拒绝整组，不截断原稿。 */
    private static final int MAX_IMAGES = 20;
    /** 迁移临时图片位置，覆盖原文同名属性；不会成为成品持久化字段。 */
    private static final String LEGACY_IMAGE_POSITION = "data-pip-legacy-index";
    /** 不参与可见正文的主动内容整体移除，前端仍须独立清洗全部 HTML。 */
    private static final String EXCLUDED_HTML = "script,style,template,noscript,iframe,object,embed,svg,math";
    private final Parser markdownParser = Parser.builder().build();
    private final HtmlRenderer markdownRenderer = HtmlRenderer.builder().build();
    private final TbContentItemMapper items;
    private final TbContentBodyMapper bodies;
    private final ContentDocumentService documents;
    private final WorkspaceService workspaces;
    private final ImmutableImageService images;
    private final TbArticleMapper articles;

    /**
     * 按原操作者和明确空间定位唯一的旧文章内容资产；不创建缺失的资产，也不推断任务结果。
     * @param context 当前空间与操作者
     * @param articleId 旧编辑器文章 ID，不是内容资产 ID
     * @return 可进入历史作品审阅的内容资产 ID
     */
    @Transactional(readOnly = true)
    public Long resolveArticleContentItem(WorkspaceRequestContext context, Long articleId) {
        requirePermission(context);
        if (articleId == null || articleId <= 0) throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        var article = articles.selectById(articleId);
        if (article == null || !Objects.equals(article.getWorkspaceId(), context.getWorkspaceId())
                || !Objects.equals(article.getUserId(), context.getOperatorUserId())) {
            throw new BusinessException(Code.CONTENT_REVISION_NOT_FOUND);
        }
        // 旧关联在 JSON 中；SQL 仅返回两条身份，重复时拒绝挑选任一版本。
        var candidates = items.findLegacyArticleContentItemIds(context.getWorkspaceId(), articleId.toString());
        if (candidates == null || candidates.isEmpty()) throw new BusinessException(Code.CONTENT_REVISION_NOT_FOUND);
        if (candidates.size() != 1) {
            throw new BusinessException(Code.CONTENT_REVISION_INVALID, "原文章关联多个历史作品，请人工核对");
        }
        Long matchedId = candidates.getFirst();
        var body = bodies.selectPage(new Page<>(1, 1, false), Wrappers.<TbContentBody>lambdaQuery()
                .eq(TbContentBody::getWorkspaceId, context.getWorkspaceId())
                .eq(TbContentBody::getContentItemId, matchedId)
                .eq(TbContentBody::getBodyType, ContentService.BODY_TYPE_PRIMARY)
                .isNull(TbContentBody::getSchemaVersion)).getRecords();
        if (body.isEmpty()) throw new BusinessException(Code.CONTENT_REVISION_NOT_FOUND);
        return matchedId;
    }

    /**
     * 只读查找旧贴图 Command 的原作品；没有匹配不代表未执行，重复匹配不挑选作品。
     * @param context 当前空间与原操作者
     * @param commandId 原同步规划命令
     * @param accountId 原命令绑定账号，可空或零
     * @param completedItemId 新协议已完成响应中的作品 ID，可空
     * @return 仅唯一且有旧正文时提供可审阅作品 ID
     */
    @Transactional(readOnly = true)
    public LegacyStickerPlanEvidenceDTO findStickerPlanEvidence(WorkspaceRequestContext context, Long commandId,
                                                                Long accountId, Long completedItemId) {
        requirePermission(context);
        if (commandId == null || commandId <= 0) throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        Long originalAccountId = accountId != null && accountId > 0 ? accountId : null;
        var candidates = new LinkedHashSet<Long>();
        var matched = items.findLegacyStickerPlanContentItemIds(context.getWorkspaceId(),
                context.getOperatorUserId(), originalAccountId, commandId);
        if (matched != null) candidates.addAll(matched);
        if (completedItemId != null && completedItemId > 0
                && legacyStickerItem(context, completedItemId, originalAccountId) != null) {
            candidates.add(completedItemId);
        }
        int count = Math.min(candidates.size(), 2);
        if (count != 1) return new LegacyStickerPlanEvidenceDTO(null, count);
        Long itemId = candidates.iterator().next();
        if (legacyStickerItem(context, itemId, originalAccountId) == null) {
            return new LegacyStickerPlanEvidenceDTO(null, 1);
        }
        var body = bodies.selectPage(new Page<>(1, 1, false), Wrappers.<TbContentBody>lambdaQuery()
                .eq(TbContentBody::getWorkspaceId, context.getWorkspaceId())
                .eq(TbContentBody::getContentItemId, itemId)
                .eq(TbContentBody::getBodyType, ContentService.BODY_TYPE_PRIMARY)
                .isNull(TbContentBody::getSchemaVersion)).getRecords();
        return new LegacyStickerPlanEvidenceDTO(body.isEmpty() ? null : itemId, 1);
    }

    private TbContentItem legacyStickerItem(WorkspaceRequestContext context, Long itemId, Long accountId) {
        var query = Wrappers.<TbContentItem>lambdaQuery()
                .eq(TbContentItem::getWorkspaceId, context.getWorkspaceId())
                .eq(TbContentItem::getId, itemId)
                .eq(TbContentItem::getCreateUserId, context.getOperatorUserId())
                .eq(TbContentItem::getContentType, ContentService.CONTENT_TYPE_STICKER_POST)
                .isNull(TbContentItem::getRevisionSchemaVersion);
        if (accountId != null) query.eq(TbContentItem::getPlatformAccountId, accountId);
        var item = items.selectOne(query);
        if (item == null || !Objects.equals(item.getWorkspaceId(), context.getWorkspaceId())
                || !Objects.equals(item.getCreateUserId(), context.getOperatorUserId())
                || !Objects.equals(item.getId(), itemId)
                || !ContentService.CONTENT_TYPE_STICKER_POST.equals(item.getContentType())
                || item.getRevisionSchemaVersion() != null
                || accountId != null && !Objects.equals(item.getPlatformAccountId(), accountId)) {
            return null;
        }
        return item;
    }

    /**
     * 读取明确历史正文及快照摘要，不把旧 published 状态转换成公开发布事实。
     * @param context 当前空间与有内容读取权限的操作者
     * @param contentItemId 历史作品 ID
     * @param bodyId 历史正文 ID；未指定时读取当前主正文，采用必须提交返回的精确 ID
     * @return 不含旧平台载荷、Prompt 与回执的转换输入
     */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public LegacyContentSnapshotDTO preview(WorkspaceRequestContext context, Long contentItemId, Long bodyId) {
        requirePermission(context);
        var item = items.selectOne(Wrappers.<TbContentItem>lambdaQuery()
                .eq(TbContentItem::getWorkspaceId, context.getWorkspaceId()).eq(TbContentItem::getId, contentItemId));
        var query = Wrappers.<TbContentBody>lambdaQuery()
                .eq(TbContentBody::getWorkspaceId, context.getWorkspaceId())
                .eq(TbContentBody::getContentItemId, contentItemId)
                .eq(TbContentBody::getBodyType, ContentService.BODY_TYPE_PRIMARY)
                .isNull(TbContentBody::getSchemaVersion);
        TbContentBody body;
        if (bodyId != null) {
            body = bodies.selectOne(query.eq(TbContentBody::getId, bodyId));
        } else {
            var result = bodies.selectPage(new Page<>(1, 1, false),
                    query.orderByDesc(TbContentBody::getVersionNo).orderByDesc(TbContentBody::getId)).getRecords();
            body = result.isEmpty() ? null : result.getFirst();
        }
        return snapshot(context, item, body, false);
    }

    /**
     * 在采用事务内按作品头、正文顺序加锁并核实原快照；不修改旧行。
     * @param context 当前明确空间
     * @param contentItemId 原历史作品
     * @param bodyId 原历史正文
     * @param expectedHash 用户实际查看的快照摘要
     * @return 经锁定核实的历史来源，供版本 Owner 创建迁移关系
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public LegacyContentSnapshotDTO lockReviewed(WorkspaceRequestContext context, Long contentItemId,
                                                 Long bodyId, String expectedHash) {
        requirePermission(context);
        var item = items.lockRevisionHead(context.getWorkspaceId(), contentItemId);
        var body = bodies.lockLegacyBody(context.getWorkspaceId(), contentItemId, bodyId);
        var snapshot = snapshot(context, item, body, true);
        if (!Objects.equals(expectedHash, snapshot.sourceHash())) {
            throw new BusinessException(Code.CONTENT_REVISION_CONFLICT, "历史正文已变化，请重新读取并审阅转换稿");
        }
        return snapshot;
    }

    private LegacyContentSnapshotDTO snapshot(WorkspaceRequestContext context, TbContentItem item, TbContentBody body, boolean lockCover) {
        if (item == null || body == null || item.getRevisionSchemaVersion() != null || body.getSchemaVersion() != null
                || !Objects.equals(item.getWorkspaceId(), context.getWorkspaceId())
                || !Objects.equals(body.getContentItemId(), item.getId())
                || !ContentService.BODY_TYPE_PRIMARY.equals(body.getBodyType()) || item.getContentType() == null) {
            throw new BusinessException(Code.CONTENT_REVISION_NOT_FOUND);
        }
        var type = switch (item.getContentType()) {
            case ContentService.CONTENT_TYPE_ARTICLE -> CreationContentTypeEnum.ARTICLE;
            case ContentService.CONTENT_TYPE_STICKER_POST -> CreationContentTypeEnum.IMAGE;
            default -> throw new BusinessException(Code.CONTENT_REVISION_INVALID);
        };
        String coverReference = type == CreationContentTypeEnum.ARTICLE ? articleCover(context, item, lockCover) : "";
        String sourceEvidence = documents.encode(new SourceIdentity(context.getWorkspaceId(), item.getId(),
                item.getContentType(), body.getId(), body.getVersionNo(), body.getContentFormat(), body.getTitle(),
                body.getSummary(), body.getMarkdownContent(), body.getHtmlContent(), body.getCaption(),
                body.getTagsJson(), body.getPlanJson(), body.getPayloadJson(), coverReference));
        String hash = documents.hash(sourceEvidence);
        var cover = coverReference.isBlank() ? null : imageReference(context, item.getId(), 0, coverReference);
        var article = type == CreationContentTypeEnum.ARTICLE ? articleImages(context, item.getId(), body)
                : new ArticleConversion("", List.of());
        return new LegacyContentSnapshotDTO(context.getWorkspaceId(), item.getId(), body.getId(), body.getVersionNo(),
                type, body.getContentFormat(), hash, text(body.getTitle()), text(body.getSummary()),
                text(body.getMarkdownContent()), text(body.getHtmlContent()), text(body.getCaption()), text(body.getTagsJson()),
                type == CreationContentTypeEnum.IMAGE ? galleryImages(context, item.getId(), body.getPayloadJson()) : article.images(),
                sourceEvidence, article.html(), cover);
    }

    private String articleCover(WorkspaceRequestContext context, TbContentItem item, boolean lock) {
        var meta = JsonPayloads.parseJson(item.getMetaJson());
        var source = JsonPayloads.parseJson(item.getSourceJson());
        String raw = meta == null ? "" : meta.path("articleId").asText("");
        if (raw.isBlank() && source != null) raw = source.path("articleId").asText("");
        if (!raw.matches("[1-9][0-9]{0,18}")) return "";
        try {
            var query = Wrappers.<TbArticle>lambdaQuery()
                    .eq(TbArticle::getWorkspaceId, context.getWorkspaceId()).eq(TbArticle::getId, Long.valueOf(raw));
            if (lock) query.last("FOR UPDATE");
            var article = articles.selectOne(query);
            return article == null ? "" : text(article.getCoverImagePath());
        } catch (NumberFormatException invalid) {
            return "";
        }
    }

    /** 复用 Jsoup/CommonMark 提取原图位置；解析不联网，原样 Markdown/HTML 继续保留在证据中。 */
    private ArticleConversion articleImages(WorkspaceRequestContext context, Long itemId, TbContentBody body) {
        String source = text(body.getHtmlContent());
        boolean markdown = source.isBlank();
        if (markdown) source = markdownRenderer.render(markdownParser.parse(text(body.getMarkdownContent())));
        var parsed = Jsoup.parseBodyFragment(source);
        parsed.select(EXCLUDED_HTML).remove();
        var nodes = parsed.select("img");
        if (nodes.size() > MAX_IMAGES) throw new BusinessException(Code.CONTENT_REVISION_INVALID, "原文插图超过迁移上限，请拆分审阅");
        // 无图 Markdown 的转换表达可用于封面交接，浏览器仍可选择保留原样 Markdown。
        var result = new ArrayList<LegacyContentImageDTO>();
        for (int position = 0; position < nodes.size(); position++) {
            var node = nodes.get(position);
            String reference = node.attr("src").isBlank() ? node.attr("data-src") : node.attr("src");
            result.add(imageReference(context, itemId, position, reference));
            String alt = node.attr("alt");
            node.clearAttributes();
            node.attr(LEGACY_IMAGE_POSITION, Integer.toString(position)).attr("alt", alt);
        }
        return new ArticleConversion(parsed.body().html(), List.copyOf(result));
    }

    /** 原对象的定位身份与归档所得字节证据分开；未登记旧素材不冒充已存在素材行。 */
    private LegacyContentImageDTO imageReference(WorkspaceRequestContext context, Long itemId, int position, String reference) {
        try {
            var image = images.previewLegacyImage(context, itemId, reference);
            return new LegacyContentImageDTO(position, image.assetId(), image.sourceHash(), image.fileName(), "", reference);
        } catch (BusinessException exception) {
            if (Objects.equals(exception.getCodeInt(), Code.WORKSPACE_FORBIDDEN.getCode())) throw exception;
            return new LegacyContentImageDTO(position, null, "", "", "原图无法受控归档，请人工核对", "");
        }
    }

    private record ArticleConversion(String html, List<LegacyContentImageDTO> images) {
    }

    /** 只采用完成稿 payload 的显式图片顺序，不把规划中的图片提示词冒充原图。 */
    private List<LegacyContentImageDTO> galleryImages(WorkspaceRequestContext context, Long itemId, String payload) {
        var parsed = JsonPayloads.parseJson(payload);
        if (parsed == null) throw new BusinessException(Code.CONTENT_REVISION_DATA_INVALID);
        var values = parsed.path("images");
        if (!values.isArray()) return List.of();
        if (values.size() > MAX_IMAGES) throw new BusinessException(Code.CONTENT_REVISION_INVALID, "原图片组超过迁移上限，请拆分审阅");
        var result = new ArrayList<LegacyContentImageDTO>();
        for (int position = 0; position < values.size(); position++) {
            var value = values.get(position);
            String reference = value.isTextual() ? value.asText() : "";
            if (value.isObject()) {
                for (String field : List.of("url", "src", "imageUrl", "image_url")) {
                    if (value.path(field).isTextual() && !value.path(field).asText().isBlank()) {
                        reference = value.path(field).asText();
                        break;
                    }
                }
            }
            result.add(imageReference(context, itemId, position, reference));
        }
        return List.copyOf(result);
    }

    private void requirePermission(WorkspaceRequestContext context) {
        if (context == null) throw new BusinessException(Code.WORKSPACE_FORBIDDEN);
        workspaces.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(), WorkspacePermissionEnum.CONTENT_READ);
    }

    private String text(String value) {
        return value == null ? "" : value;
    }

    /** 原平台载荷只参与摘要，不作为对外转换输入。 */
    private record SourceIdentity(Long workspaceId, Long itemId, String type, Long bodyId, Integer versionNo,
                                  String format, String title, String summary, String markdown, String html,
                                  String caption, String tags, String plan, String payload, String coverReference) {
    }
}
