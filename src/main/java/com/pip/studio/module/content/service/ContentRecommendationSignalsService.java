package com.pip.studio.module.content.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.pip.studio.common.enums.CreationContentTypeEnum;
import com.pip.studio.common.enums.ContentRevisionStatusEnum;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.content.model.dto.ContentDocumentDTO;
import com.pip.studio.module.content.model.dto.ContentRecommendationSignalsDTO;
import com.pip.studio.module.content.model.dto.CreativeRequirementsDTO;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/** 内容 Owner 从不可变成品和原冻结输入提取推荐信号，不判断平台资格。 */
@Service
@RequiredArgsConstructor
public class ContentRecommendationSignalsService {
    /** 推荐只读取有限正文字符，不向其他模块暴露完整作品。 */
    private static final int MAX_BODY_EXCERPT = 4000;
    /** 原冻结目标最多传递六条，避免画像全文进入账号召回。 */
    private static final int MAX_TARGET_TOPICS = 6;

    private final ContentRevisionService revisionService;
    private final CreativeBriefVersionService versionService;

    /**
     * 读取精确定稿和其原冻结目标；手工稿没有版本时不借用当前可变 Brief。
     *
     * @param context 明确空间及当前操作者
     * @param contentBodyId 精确冻结正文 ID
     * @return 仅用于只读推荐的有界信号，不是发布资格或事实审核
     */
    public ContentRecommendationSignalsDTO frozenSignals(WorkspaceRequestContext context, Long contentBodyId) {
        ContentDocumentDTO document = revisionService.frozenDocument(context, contentBodyId);
        var revision = revisionService.detail(context, contentBodyId);
        if (revision.status() != ContentRevisionStatusEnum.FROZEN) {
            throw new BusinessException(Code.CONTENT_REVISION_INVALID);
        }
        CreativeRequirementsDTO requirements = revision.briefVersionId() == null
                ? CreativeRequirementsDTO.empty()
                : versionService.detail(context, revision.briefVersionId())
                        .preparation().input().requirements().effective();
        List<String> topics = new ArrayList<>();
        if (requirements.domain() != null && !requirements.domain().isBlank()) {
            topics.add(requirements.domain());
        }
        if (requirements.topics() != null) {
            topics.addAll(requirements.topics().stream().limit(MAX_TARGET_TOPICS).toList());
        }
        return new ContentRecommendationSignalsDTO(document.contentType().getValue(),
                document.title(), document.summary(), bodyExcerpt(document),
                requirements.audience(), document.contentType() == CreationContentTypeEnum.ARTICLE
                        ? requirements.writingStyle() : null,
                topics.stream().distinct().limit(MAX_TARGET_TOPICS).toList());
    }

    private String bodyExcerpt(ContentDocumentDTO document) {
        if (document.contentType() != CreationContentTypeEnum.ARTICLE) {
            return "";
        }
        if (document.richText() == null) {
            return limit(document.markdown());
        }
        var result = new StringBuilder(MAX_BODY_EXCERPT);
        appendText(document.richText(), result);
        return result.toString();
    }

    private void appendText(JsonNode node, StringBuilder result) {
        if (node == null || result.length() >= MAX_BODY_EXCERPT) {
            return;
        }
        if ("text".equals(node.path("type").asText()) && node.path("text").isTextual()) {
            if (!result.isEmpty()) result.append(' ');
            result.append(limit(node.path("text").asText(), MAX_BODY_EXCERPT - result.length()));
        }
        for (JsonNode child : node.path("content")) {
            if (result.length() >= MAX_BODY_EXCERPT) break;
            appendText(child, result);
        }
    }

    private String limit(String value) {
        return limit(value, MAX_BODY_EXCERPT);
    }

    private String limit(String value, int maximum) {
        return value == null ? "" : value.substring(0, Math.min(value.length(), Math.max(0, maximum)));
    }
}
