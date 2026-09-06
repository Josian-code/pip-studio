package com.pip.studio.module.inspiration.service.admin;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.constant.BasicConstant;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.result.PageResponseVO;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.audit.model.dto.AuditLogQueryDTO;
import com.pip.studio.module.audit.model.dto.AuditLogSummaryDTO;
import com.pip.studio.module.audit.service.AuditLogQueryService;
import com.pip.studio.module.execution.model.dto.JobRefDTO;
import com.pip.studio.module.execution.service.JobService;
import com.pip.studio.module.inspiration.model.form.admin.InspirationAdminChannelRepairListForm;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminChannelRepairVO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

/** 用既有审计与执行事实查询检查修复历史，不另建状态表。 */
@Service
@RequiredArgsConstructor
public class InspirationAdminChannelRepairQueryService {
    /** 只统计检查修复，不混入日常采集或配置修改。 */
    private static final List<String> ACTIONS = List.of("channel.check", "channel.validate",
            "channel.recover", "channel.verify_recovery", "channel.validate_enable");
    /** 完成时追加的审计不重复计为另一次检查。 */
    private static final List<String> RESULTS = List.of("accepted", "accepted_existing", "failed");
    /** 审计资源类型，必须精确对应当前渠道。 */
    private static final String RESOURCE = "inspiration_channel";

    private final AuditLogQueryService auditQueryService;
    private final JobService jobService;
    private final InspirationAdminCatalogQueryService catalogQueryService;

    /** 按渠道物理分页读取检查历史，并批量加载实际结果；无写入或外网请求。 */
    public PageResponseVO<InspirationAdminChannelRepairVO> list(InspirationAdminChannelRepairListForm form) {
        catalogQueryService.requireChannelExists(form.getChannelId());
        var page = auditQueryService.listSystemAuditLogs(AuditLogQueryDTO.builder()
                .resourceType(RESOURCE).resourceId(form.getChannelId()).actions(ACTIONS).results(RESULTS)
                .jobId(form.getJobId()).limit(form.getLimit()).offset(form.getOffset()).build());
        var ids = page.getRecords().stream().map(AuditLogSummaryDTO::getJobId)
                .filter(id -> id != null && id > 0L).distinct().toList();
        var jobs = jobService.findJobRefs(ids).stream()
                .collect(Collectors.toMap(JobRefDTO::jobId, Function.identity()));
        return new PageResponseVO<>(page.getRecords().stream()
                .map(row -> toRecord(row, jobs.get(row.getJobId()))).toList(), page.getTotalCount());
    }

    /** 读取某渠道的一次检查详情；拒绝其他渠道、其他审计类型和非系统执行记录。 */
    public InspirationAdminChannelRepairVO detail(Long channelId, Long repairId) {
        catalogQueryService.requireChannelExists(channelId);
        var row = auditQueryService.getSystemAuditLog(repairId);
        if (row == null || !Objects.equals(channelId, row.getResourceId())
                || !RESOURCE.equals(row.getResourceType()) || !ACTIONS.contains(row.getAction())
                || !RESULTS.contains(row.getResult())) {
            throw new BusinessException(Code.INSP_RESOURCE_NOT_FOUND);
        }
        return toRecord(row, row.getJobId() == null || row.getJobId() <= 0L
                ? null : jobService.findJobRef(row.getJobId()));
    }

    private InspirationAdminChannelRepairVO toRecord(AuditLogSummaryDTO row, JobRefDTO job) {
        var summary = JsonPayloads.parseJson(row.getSummaryJson());
        if (job != null && (!Objects.equals(job.workspaceId(), BasicConstant.SYSTEM_WORKSPACE_ID)
                || !Objects.equals(JsonPayloads.parseJson(job.inputJson()).path("channel_id").asLong(), row.getResourceId()))) {
            job = null;
        }
        boolean rejected = "failed".equals(row.getResult()) && (row.getJobId() == null || row.getJobId() <= 0L);
        var output = JsonPayloads.parseJson(job == null ? "{}" : job.outputJson());
        var input = JsonPayloads.parseJson(job == null ? "{}" : job.inputJson());
        String requestedAction = row.getAction().substring("channel.".length());
        // 活跃检查可能被其他入口复用，展示实际执行方式；原始点击意图仍保留在审计中。
        String action = switch (output.path("taskAction").asText(input.path("action").asText())) {
            case "validateHotspotChannel", "validate" -> "validate";
            case "validateAndEnableHotspotChannel", "validate_enable" -> "validate_enable";
            case "recoverHotspotChannel", "recover" ->
                    "verify_recovery".equals(requestedAction) ? "verify_recovery" : "recover";
            case "refreshHotspotChannel", "adminCollectHotspotChannel", "collect" -> "check";
            default -> requestedAction;
        };
        int statusCode = output.path("statusCode").asInt(0);
        return InspirationAdminChannelRepairVO.builder()
                .repairId(row.getAuditId()).channelId(row.getResourceId())
                .jobId(job == null ? null : job.jobId()).action(action)
                .status(rejected ? "failed" : job == null ? "unavailable" : job.status())
                .message(rejected ? summary.path("summary").asText("本次检查未能开始")
                        : job == null ? "历史处理结果已不可用，保留操作记录" : job.message())
                .errorCode(rejected ? row.getCode() : output.path("errorCode").asText(""))
                .statusCode(statusCode >= 100 && statusCode <= 599 ? statusCode : null)
                .reason(summary.path("reason").asText("")).operatorUserId(row.getOperatorUserId())
                .submittedTime(row.getCreateTime()).startedTime(job == null ? null : job.startedAt())
                .finishedTime(job == null ? null : job.finishedAt())
                .reused("accepted_existing".equals(row.getResult()))
                .enabled(output.path("enabled").isBoolean() ? output.path("enabled").asBoolean() : null)
                .validationItemCount("validate".equals(output.path("taskAction").asText())
                        && output.path("itemCount").canConvertToInt()
                        ? Math.max(0, output.path("itemCount").asInt()) : null)
                .cancelRequested(job != null && Boolean.TRUE.equals(job.cancelRequested())).build();
    }
}
