package com.pip.studio.module.content.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.CreationContentTypeEnum;
import com.pip.studio.common.enums.ContentRevisionStatusEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.content.model.dto.ContentQualityReportDTO;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** 仅对精确已保存图文做本地规则体检，不写入作品或触发付费模型。 */
@Service
@RequiredArgsConstructor
public class ContentQualityReportService {
    /** 有界分析避免超长工作稿在同步只读请求中反复耗费 CPU。 */
    private static final int MAX_ANALYZED_CHARS = 50_000;
    /** 前台展示的风险提示上限；原案例库可有更多命中。 */
    private static final int MAX_FINDINGS = 8;

    private final ContentRevisionService revisions;
    private final ContentRichTextService richText;
    private final ArticleQualityService localQuality;

    /**
     * 先读取同一快照中的当前工作稿，再比对客户端已查看的双版本与摘要；任何变化均拒绝。
     *
     * @param context 明确空间与操作者，读取权限由作品 Owner 校验
     * @param contentItemId 当前作品
     * @param contentBodyId 当前工作稿正文
     * @param itemVersion 作品头 CAS
     * @param bodyVersion 正文 CAS
     * @param bodyHash 原样正文摘要
     * @return 有界的本地提示，重新请求可从相同版本确定性计算
     */
    public ContentQualityReportDTO report(WorkspaceRequestContext context, Long contentItemId, Long contentBodyId,
            Long itemVersion, Long bodyVersion, String bodyHash) {
        if (context == null || contentItemId == null || contentItemId <= 0 || contentBodyId == null
                || contentBodyId <= 0 || itemVersion == null || bodyVersion == null
                || bodyHash == null || !bodyHash.matches("[a-f0-9]{64}")) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        var workspace = revisions.workspace(context, contentItemId);
        var body = workspace.working();
        if (workspace.contentType() != CreationContentTypeEnum.ARTICLE || body == null
                || body.status() != ContentRevisionStatusEnum.WORKING
                || !Objects.equals(workspace.workspaceId(), context.getWorkspaceId())
                || !Objects.equals(body.contentBodyId(), contentBodyId)
                || !Objects.equals(workspace.version(), itemVersion)
                || !Objects.equals(body.bodyVersion(), bodyVersion)
                || !Objects.equals(body.bodyHash(), bodyHash)) {
            throw new BusinessException(Code.CONTENT_REVISION_CONFLICT);
        }
        var document = body.document();
        String text = document.richText() == null ? document.markdown()
                : richText.visibleText(document.richText(),
                        document.schemaVersion() == ContentDocumentService.MEDIA_SCHEMA_VERSION);
        boolean truncated = text.length() > MAX_ANALYZED_CHARS;
        String excerpt = truncated ? text.substring(0, MAX_ANALYZED_CHARS) : text;
        var quality = localQuality.evaluateQuality(excerpt, "markdown");
        var actions = quality.path("casebook_actions");
        var findings = new ArrayList<ContentQualityReportDTO.Finding>();
        for (var action : actions) {
            if (findings.size() >= MAX_FINDINGS) break;
            String issue = action.path("issue").asText("").strip();
            String suggestion = action.path("action").asText("").strip();
            if (!issue.isBlank() && !suggestion.isBlank()) {
                findings.add(new ContentQualityReportDTO.Finding(issue, suggestion));
            }
        }
        return new ContentQualityReportDTO(workspace.workspaceId(), contentItemId, contentBodyId,
                workspace.version(), body.bodyVersion(), body.bodyHash(), excerpt.length(), truncated,
                List.copyOf(findings));
    }
}
