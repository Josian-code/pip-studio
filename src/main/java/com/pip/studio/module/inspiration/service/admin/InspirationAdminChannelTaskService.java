package com.pip.studio.module.inspiration.service.admin;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.constant.BasicConstant;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.inspiration.entity.TbInspirationChannel;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelMapper;
import com.pip.studio.module.inspiration.model.form.admin.InspirationAdminChannelCollectJobForm;
import com.pip.studio.module.inspiration.model.vo.HotspotRefreshVO;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminChannelCollectJobVO;
import com.pip.studio.module.inspiration.service.hotspot.HotspotRefreshOrchestrationService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;

/**
 * 灵感资讯后台单渠道任务受理服务。
 */
@Service
@RequiredArgsConstructor
public class InspirationAdminChannelTaskService {

    private static final String RESOURCE_TYPE = "inspiration_channel";

    private final TbInspirationChannelMapper channelMapper;
    private final HotspotRefreshOrchestrationService orchestrationService;
    private final AuditLogService auditLogService;

    /**
     * 受理一个管理员单渠道异步任务。
     *
     * @param form           任务请求
     * @param operatorUserId 真实管理员用户 ID
     * @return 任务受理结果
     */
    @Transactional(rollbackFor = Exception.class)
    public InspirationAdminChannelCollectJobVO submit(
            InspirationAdminChannelCollectJobForm form,
            Long operatorUserId
    ) {
        if (operatorUserId == null || operatorUserId <= 0L) {
            throw new BusinessException(Code.INSP_ADMIN_FORBIDDEN);
        }
        if (form == null || form.getChannelId() == null) {
            throw new BusinessException(Code.INSP_INVALID_ARGUMENT);
        }
        String action = normalizeAction(form.getAction());
        if (!isSupportedAction(action)) {
            recordFailure(operatorUserId, form.getChannelId(), action, "invalid_action", Code.INSP_INVALID_ARGUMENT);
            throw new BusinessException(Code.INSP_INVALID_ARGUMENT, "不支持的渠道任务动作");
        }
        if ("verify_recovery".equals(action) && clean(form.getReason()).isBlank()) {
            recordFailure(operatorUserId, form.getChannelId(), action, "reason_required", Code.INSP_INVALID_ARGUMENT);
            throw new BusinessException(Code.INSP_INVALID_ARGUMENT, "验证恢复必须填写 IT 检查与处理记录");
        }
        if ("recover".equals(action) && clean(form.getReason()).isBlank()) {
            form.setReason("运营一键修复：重新请求当前来源并验证有效采集，不修改来源配置");
        }
        if ("validate_enable".equals(action) && clean(form.getReason()).isBlank()) {
            form.setReason("管理员检测并启用：完整采集通过后解除启停、合规与人工限制，保留渠道归属和订阅设置");
        }
        TbInspirationChannel channel = channelMapper.selectOne(new LambdaQueryWrapper<TbInspirationChannel>()
                .eq(TbInspirationChannel::getId, form.getChannelId())
                .last("limit 1"));
        if (channel == null) {
            recordFailure(operatorUserId, form.getChannelId(), action, "resource_not_found", Code.INSP_RESOURCE_NOT_FOUND);
            throw new BusinessException(Code.INSP_RESOURCE_NOT_FOUND);
        }

        WorkspaceRequestContext context = WorkspaceRequestContext.builder()
                .workspaceId(BasicConstant.SYSTEM_WORKSPACE_ID)
                .operatorUserId(operatorUserId)
                .memberRole(WorkspaceService.ROLE_OWNER)
                .requestSource("admin.inspiration.news.channel." + action)
                .traceId("admin-channel-task:" + form.getChannelId() + ":" + form.getIdempotencyKey())
                .build();
        try {
            HotspotRefreshVO result = switch (action) {
                case "collect", "check" -> orchestrationService.submitAdminSourceCollectJob(
                        context,
                        channel.getId(),
                        form.getIdempotencyKey()
                );
                case "validate" -> orchestrationService.submitAdminSourceValidationJob(
                        context,
                        channel.getId(),
                        form.getIdempotencyKey()
                );
                case "validate_enable" -> orchestrationService.submitAdminSourceEnableJob(
                        context, channel.getId(), form.getIdempotencyKey()
                );
                case "recover" -> orchestrationService.submitAdminSourceRecoveryJob(
                        context,
                        channel.getId(),
                        form.getIdempotencyKey()
                );
                case "verify_recovery" -> orchestrationService.submitAdminSourceRecoveryJob(
                        context, channel.getId(), form.getIdempotencyKey(), true
                );
                default -> throw new BusinessException(Code.INSP_INVALID_ARGUMENT);
            };
            InspirationAdminChannelCollectJobVO response = toResponse(channel, action, result);
            if (!Boolean.TRUE.equals(response.getAccepted()) || response.getJobId() == null) {
                throw new BusinessException(Code.INSP_JOB_NOT_ACCEPTED, response.getMessage());
            }
            auditLogService.recordSystemExecutionAction(
                    operatorUserId,
                    RESOURCE_TYPE,
                    channel.getId(),
                    "channel." + action,
                    clean(channel.getLifecycleStatus()),
                    clean(channel.getLifecycleStatus()),
                    response.getAlreadyActive() ? "accepted_existing" : "accepted",
                    String.valueOf(Code.SUCCESS.getCode()),
                    summary(form, response),
                    response.getCommandId(),
                    response.getJobId()
            );
            return response;
        } catch (BusinessException ex) {
            recordFailure(operatorUserId, channel.getId(), action, clean(ex.getMessage()), ex);
            throw ex;
        }
    }

    private InspirationAdminChannelCollectJobVO toResponse(
            TbInspirationChannel channel,
            String action,
            HotspotRefreshVO result
    ) {
        boolean alreadyActive = result != null
                && result.getRateLimitedChannels() != null
                && result.getRateLimitedChannels().stream()
                .map(JsonPayloads::toJsonNode)
                .map(node -> node.path("reasonCode").asText(""))
                .anyMatch("queued"::equals);
        return InspirationAdminChannelCollectJobVO.builder()
                .channelId(channel.getId())
                .channelKey(channel.getChannelKey())
                .action(action)
                .accepted(result != null && Boolean.TRUE.equals(result.getOk()))
                .alreadyActive(alreadyActive)
                .commandId(result == null ? null : result.getCommandId())
                .commandStatus(result == null ? "" : result.getCommandStatus())
                .jobId(result == null ? null : result.getJobId())
                .jobStatus(result == null ? "" : result.getJobStatus())
                .traceId(result == null ? "" : result.getTraceId())
                .message(result == null ? "任务未受理" : result.getMessage())
                .build();
    }

    private JsonNode summary(
            InspirationAdminChannelCollectJobForm form,
            InspirationAdminChannelCollectJobVO response
    ) {
        var summary = JsonPayloads.objectNode();
        summary.put("action", response.getAction());
        summary.put("idempotencyKey", form.getIdempotencyKey());
        summary.put("accepted", Boolean.TRUE.equals(response.getAccepted()));
        summary.put("alreadyActive", Boolean.TRUE.equals(response.getAlreadyActive()));
        summary.put("traceId", JsonPayloads.valueOrEmpty(response.getTraceId()));
        summary.put("reason", clean(form.getReason()));
        return summary;
    }

    private void recordFailure(
            Long operatorUserId,
            Long channelId,
            String action,
            String summary,
            Code code
    ) {
        if (operatorUserId == null || operatorUserId <= 0L) {
            return;
        }
        var detail = JsonPayloads.objectNode();
        detail.put("action", clean(action));
        detail.put("summary", clean(summary));
        try {
            auditLogService.recordSystemFailureAction(
                    operatorUserId,
                    RESOURCE_TYPE,
                    channelId,
                    "channel." + defaultAction(action),
                    "unknown",
                    String.valueOf(code.getCode()),
                    detail
            );
        } catch (RuntimeException ignored) {
            // 主业务错误不能被审计写入异常覆盖；审计服务自身会记录数据库失败。
        }
    }

    private void recordFailure(
            Long operatorUserId,
            Long channelId,
            String action,
            String summary,
            BusinessException exception
    ) {
        Code code = Code.INSP_JOB_NOT_ACCEPTED;
        for (Code candidate : Code.values()) {
            if (candidate.getCode() == (exception.getCodeInt() == null ? -1 : exception.getCodeInt())) {
                code = candidate;
                break;
            }
        }
        recordFailure(operatorUserId, channelId, action, summary, code);
    }

    private boolean isSupportedAction(String action) {
        return "collect".equals(action) || "check".equals(action) || "validate".equals(action) || "recover".equals(action)
                || "verify_recovery".equals(action) || "validate_enable".equals(action);
    }

    private String normalizeAction(String value) {
        return clean(value).toLowerCase(Locale.ROOT);
    }

    private String defaultAction(String value) {
        String action = normalizeAction(value);
        return action.isBlank() ? "unknown" : action;
    }

    private String clean(String value) {
        return JsonPayloads.valueOrEmpty(value).trim();
    }
}
