package com.pip.studio.module.publish.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.content.model.dto.ContentDocumentDTO;
import com.pip.studio.module.content.service.ContentDocumentService;
import com.pip.studio.module.content.service.ContentRichTextService;
import org.commonmark.node.AbstractVisitor;
import org.commonmark.node.HtmlBlock;
import org.commonmark.node.HtmlInline;
import org.commonmark.node.Image;
import org.commonmark.node.Link;
import org.commonmark.parser.Parser;
import org.commonmark.renderer.html.HtmlRenderer;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** 从冻结的中立图文生成微信公众号文章字段；不读取客户端提供的正文或媒体 URL。 */
@Service
public class PublishArticleProjectionService {
    /** 已完成安全投影的字段，其他场景/自定义字段必须先实现相应投影策略。 */
    private static final Set<String> ALLOWED_FIELDS = Set.of("digest", "author");
    /** 微信上传正文图片前的内部占位符，不是可访问 URL。 */
    public static final String IMAGE_SOURCE_PREFIX = "pip-image:";
    private final Parser parser = Parser.builder().build();
    private final HtmlRenderer renderer = HtmlRenderer.builder().escapeHtml(true).build();
    private final ContentRichTextService richTextService;

    public PublishArticleProjectionService(ContentRichTextService richTextService) {
        this.richTextService = richTextService;
    }

    /**
     * 服务端投影 title/content/digest，仅 author 可由用户补充；不允许远程图片、HTML 或非 HTTP 链接。
     *
     * @param document 已由内容 Owner 核验的冻结图文文档
     * @param requestedFields 前端补充的平台字段，不信任其中的正文和标题
     * @return 由冻结版本派生的微信公众号文章字段
     */
    public Projection project(ContentDocumentDTO document, JsonNode requestedFields) {
        if (document == null || !Set.of(ContentDocumentService.SCHEMA_VERSION,
                    ContentDocumentService.RICH_SCHEMA_VERSION, ContentDocumentService.MEDIA_SCHEMA_VERSION)
                    .contains(document.schemaVersion())
                || requestedFields == null || !requestedFields.isObject()) {
            throw new BusinessException(Code.PUBLISH_PLAN_INVALID, "该作品尚无可信的文章投影");
        }
        requestedFields.fieldNames().forEachRemaining(field -> {
            if (!ALLOWED_FIELDS.contains(field)) {
                throw new BusinessException(Code.PUBLISH_PLAN_INVALID, "平台字段尚无服务端投影策略");
            }
        });
        List<Long> occurrences = new ArrayList<>();
        String html = switch (document.schemaVersion()) {
            case ContentDocumentService.SCHEMA_VERSION -> renderMarkdown(document.markdown());
            case ContentDocumentService.RICH_SCHEMA_VERSION -> richTextService.renderTextHtml(document.richText());
            case ContentDocumentService.MEDIA_SCHEMA_VERSION -> richTextService.renderImageHtml(document.richText(), assetId -> {
                occurrences.add(assetId);
                return IMAGE_SOURCE_PREFIX + assetId;
            });
            default -> throw new BusinessException(Code.PUBLISH_PLAN_INVALID);
        };
        ObjectNode fields = com.pip.studio.common.util.JsonPayloads.objectNode();
        fields.put("title", document.title());
        fields.put("content", html);
        if (!document.summary().isBlank()) fields.put("digest", document.summary());
        JsonNode digest = requestedFields.get("digest");
        if (digest != null) {
            if (!digest.isTextual()) throw new BusinessException(Code.PUBLISH_PLAN_INVALID, "摘要必须是文本");
            fields.put("digest", digest.textValue());
        }
        JsonNode author = requestedFields.get("author");
        if (author != null) {
            if (!author.isTextual()) throw new BusinessException(Code.PUBLISH_PLAN_INVALID, "作者必须是文本");
            fields.put("author", author.textValue());
        }
        return new Projection(fields, List.copyOf(occurrences));
    }

    private String renderMarkdown(String source) {
        var markdown = parser.parse(source);
        markdown.accept(new AbstractVisitor() {
            @Override
            public void visit(Image image) {
                throw new BusinessException(Code.PUBLISH_PLAN_INVALID, "请先将远程图片登记为不可变素材");
            }

            @Override
            public void visit(HtmlInline html) {
                throw new BusinessException(Code.PUBLISH_PLAN_INVALID, "原始 HTML 不属于当前平台投影范围");
            }

            @Override
            public void visit(HtmlBlock html) {
                throw new BusinessException(Code.PUBLISH_PLAN_INVALID, "原始 HTML 不属于当前平台投影范围");
            }

            @Override
            public void visit(Link link) {
                try {
                    URI uri = URI.create(link.getDestination());
                    if (!Set.of("http", "https").contains(uri.getScheme()) || uri.getHost() == null
                            || uri.getRawUserInfo() != null) {
                        throw new BusinessException(Code.PUBLISH_PLAN_INVALID, "正文链接必须是公开 HTTP(S) 地址");
                    }
                } catch (IllegalArgumentException exception) {
                    throw new BusinessException(Code.PUBLISH_PLAN_INVALID, "正文链接地址无效");
                }
                visitChildren(link);
            }
        });
        return renderer.render(markdown);
    }

    /** 平台正文和按出现顺序记录的图片资产；重复图片保留重复出现。 */
    public record Projection(ObjectNode fields, List<Long> inlineImageIds) { }
}
