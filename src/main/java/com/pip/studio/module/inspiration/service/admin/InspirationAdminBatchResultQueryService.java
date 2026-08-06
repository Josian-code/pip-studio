package com.pip.studio.module.inspiration.service.admin;

import com.fasterxml.jackson.databind.JsonNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.constant.BasicConstant;
import com.pip.studio.common.enums.HotspotJobTypeEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.execution.model.dto.JobArtifactBatchResultPageDTO;
import com.pip.studio.module.execution.model.dto.JobArtifactBatchResultQuery;
import com.pip.studio.module.execution.service.JobArtifactQueryService;
import com.pip.studio.module.inspiration.model.form.admin.InspirationAdminBatchResultListForm;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminBatchResultItemVO;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminBatchResultPageVO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 灵感资讯后台批量治理结果查询。
 *
 * <p>结果只允许从系统 Workspace 的治理 Job Artifact 读取，不执行采集、不重新计算目标范围，
 * 也不暴露原始输入和敏感配置。新任务使用对象级 Artifact 进行数据库物理分页；旧任务保留兼容读取。</p>
 */
@Service
@RequiredArgsConstructor
public class InspirationAdminBatchResultQueryService {

    private static final String SUMMARY_ARTIFACT_TYPE = "inspiration_admin_batch_result";
    private static final String ITEM_ARTIFACT_TYPE = "inspiration_admin_batch_result_item";
    private static final Set<String> TERMINAL_JOB_STATUSES = Set.of("completed", "failed", "canceled", "cancelled", "timeout");

    private final JobArtifactQueryService artifactQueryService;

    public InspirationAdminBatchResultPageVO list(InspirationAdminBatchResultListForm form) {
        if (form == null || form.getJobId() == null || form.getJobId() <= 0) {
            throw new BusinessException(Code.INSP_INVALID_ARGUMENT);
        }
        int offset = Math.max(0, form.getOffset() == null ? 0 : form.getOffset());
        int limit = Math.min(100, Math.max(1, form.getLimit() == null ? 30 : form.getLimit()));
        JobArtifactBatchResultQuery request = JobArtifactBatchResultQuery.builder()
                .workspaceId(BasicConstant.SYSTEM_WORKSPACE_ID)
                .jobId(form.getJobId())
                .jobType(HotspotJobTypeEnum.ADMIN_BATCH_GOVERNANCE.getValue())
                .summaryArtifactType(SUMMARY_ARTIFACT_TYPE)
                .itemArtifactType(ITEM_ARTIFACT_TYPE)
                .status(form.getStatus())
                .reasonCode(form.getReasonCode())
                .channelId(form.getChannelId())
                .channelKey(form.getChannelKey())
                .offset(offset)
                .limit(limit)
                .build();
        JobArtifactBatchResultPageDTO page = artifactQueryService.queryBatchResult(request);
        JsonNode summaryPayload = JsonPayloads.parseJson(
                page.getSummaryPayloadJson().isBlank() ? page.getJobOutputJson() : page.getSummaryPayloadJson()
        );
        boolean artifactMode = page.getItemArtifactCount() > 0;
        List<InspirationAdminBatchResultItemVO> records = artifactMode
                ? page.getRows().stream()
                        .map(row -> readRow(JsonPayloads.parseJson(row.getPayloadJson())))
                        .toList()
                : filterLegacyRows(readRows(summaryPayload == null ? null : summaryPayload.get("results")), form)
                        .stream().skip(offset).limit(limit).toList();
        long filteredTotal = artifactMode
                ? page.getFilteredTotal()
                : filterLegacyRows(readRows(summaryPayload == null ? null : summaryPayload.get("results")), form).size();
        String paginationMode = artifactMode
                ? "artifact_rows"
                : (records.isEmpty() ? "pending" : "legacy_embedded");

        return InspirationAdminBatchResultPageVO.builder()
                .jobId(page.getJobId())
                .commandId(page.getCommandId())
                .commandStatus(clean(page.getCommandStatus()))
                .jobStatus(clean(page.getJobStatus()))
                .jobMessage(clean(page.getJobMessage()))
                .traceId(clean(page.getTraceId()))
                .action(text(summaryPayload, "action"))
                .artifactStatus(artifactStatus(page, summaryPayload))
                .paginationMode(paginationMode)
                .total(intValue(summaryPayload, "total", Math.toIntExact(Math.min(Integer.MAX_VALUE, page.getItemArtifactCount()))))
                .succeeded(intValue(summaryPayload, "succeeded", 0))
                .failed(intValue(summaryPayload, "failed", 0))
                .skipped(intValue(summaryPayload, "skipped", 0))
                .conflicted(intValue(summaryPayload, "conflicted", 0))
                .cancelled(intValue(summaryPayload, "cancelled", 0))
                .records(records)
                .totalCount(filteredTotal)
                .artifactTime(page.getSummaryCreateTime())
                .build();
    }

    private String artifactStatus(JobArtifactBatchResultPageDTO page, JsonNode summaryPayload) {
        if (summaryPayload != null && summaryPayload.isObject() && !summaryPayload.isEmpty()) {
            return "ready";
        }
        if (page.getItemArtifactCount() > 0) {
            return "partial";
        }
        return TERMINAL_JOB_STATUSES.contains(clean(page.getJobStatus()).toLowerCase(Locale.ROOT)) ? "missing" : "pending";
    }

    private List<InspirationAdminBatchResultItemVO> readRows(JsonNode node) {
        if (node == null || !node.isArray()) {
            return List.of();
        }
        List<InspirationAdminBatchResultItemVO> rows = new ArrayList<>();
        node.forEach(item -> rows.add(readRow(item)));
        return List.copyOf(rows);
    }

    private InspirationAdminBatchResultItemVO readRow(JsonNode item) {
        if (item == null || item.isMissingNode() || item.isNull()) {
            return InspirationAdminBatchResultItemVO.builder().build();
        }
        long channelId = item.path("channelId").isNumber() ? item.path("channelId").asLong() : 0L;
        return InspirationAdminBatchResultItemVO.builder()
                .channelId(channelId > 0 ? channelId : null)
                .channelKey(text(item, "channelKey"))
                .status(text(item, "status"))
                .reasonCode(text(item, "reasonCode"))
                .message(text(item, "message"))
                .build();
    }

    private List<InspirationAdminBatchResultItemVO> filterLegacyRows(
            List<InspirationAdminBatchResultItemVO> rows,
            InspirationAdminBatchResultListForm form
    ) {
        if (form == null) {
            return rows;
        }
        String status = clean(form.getStatus()).toLowerCase(Locale.ROOT);
        String reasonCode = clean(form.getReasonCode());
        String channelKey = clean(form.getChannelKey()).toLowerCase(Locale.ROOT);
        return rows.stream()
                .filter(row -> status.isBlank() || clean(row.getStatus()).equalsIgnoreCase(status))
                .filter(row -> reasonCode.isBlank() || clean(row.getReasonCode()).equals(reasonCode))
                .filter(row -> form.getChannelId() == null || form.getChannelId().equals(row.getChannelId()))
                .filter(row -> channelKey.isBlank() || clean(row.getChannelKey()).toLowerCase(Locale.ROOT).contains(channelKey))
                .toList();
    }

    private int intValue(JsonNode node, String field, int fallback) {
        JsonNode value = node == null ? null : node.get(field);
        return value != null && value.isNumber() ? value.asInt() : fallback;
    }

    private String text(JsonNode node, String field) {
        JsonNode value = node == null ? null : node.get(field);
        return value == null || value.isNull() ? "" : value.asText("").trim();
    }

    private String clean(String value) {
        return value == null ? "" : value.trim();
    }
}
