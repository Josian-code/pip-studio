package com.pip.studio.module.publish.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.enums.PublishJobTypeEnum;
import com.pip.studio.common.enums.PlatformDeliveryActionEnum;
import com.pip.studio.common.enums.PublishProviderStatusEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.execution.model.dto.PublishTargetJobSummaryDTO;
import com.pip.studio.module.execution.service.JobService;
import com.pip.studio.module.publish.mapper.TbPublishPlanTargetMapper;
import com.pip.studio.module.publish.model.dto.PublishTargetResultRowDTO;
import com.pip.studio.module.publish.model.vo.PublishPlanResultVO;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

/** 发布结果中心查询 Owner；结果查询不触发恢复、重试或平台调用。 */
@Service
@RequiredArgsConstructor
public class PublishPlanResultService {
    private final WorkspaceService workspaceService;
    private final PublishPlanService planService;
    private final TbPublishPlanTargetMapper targetMapper;
    private final JobService jobService;

    /**
     * 查询计划下每个目标的受控执行结果。
     *
     * @param context 当前空间读取上下文
     * @param planId 发布计划 ID
     * @return 目标级结果投影，不包含发布包载荷和供应商响应正文
     */
    @Transactional(readOnly = true)
    public PublishPlanResultVO result(WorkspaceRequestContext context, Long planId) {
        requireRead(context);
        var plan = planService.detail(context, planId);
        List<PublishTargetResultRowDTO> rows = targetMapper.selectResultRows(
                context.getWorkspaceId(), planId, plan.targets().size() + 1);
        if (rows.size() != plan.targets().size()) {
            throw new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID);
        }
        List<String> jobKeys = rows.stream().filter(row -> row.getPackageVersionId() != null)
                .map(row -> PublishJobTypeEnum.targetJobKey(planId, row.getTargetId(), row.getPackageVersionId()))
                .toList();
        Map<String, PublishTargetJobSummaryDTO> jobs = jobService.publishTargetResults(context, jobKeys)
                .stream().collect(java.util.stream.Collectors.toMap(PublishTargetJobSummaryDTO::jobKey,
                        value -> value, (left, right) -> left));
        List<PublishPlanResultVO.TargetResultVO> resultRows = rows.stream()
                .map(row -> row(row, jobs, planId)).toList();
        return new PublishPlanResultVO(String.valueOf(plan.planId()), plan.status().getValue(),
                resultRows.size(), resultRows);
    }

    private PublishPlanResultVO.TargetResultVO row(PublishTargetResultRowDTO row,
            Map<String, PublishTargetJobSummaryDTO> jobs, Long planId) {
        String jobKey = row.getPackageVersionId() == null ? null
                : PublishJobTypeEnum.targetJobKey(planId, row.getTargetId(), row.getPackageVersionId());
        String status = switch (row.getClaimStatus() == null ? "" : row.getClaimStatus()) {
            case "effectRecorded" -> deliveryStatus(row);
            case "released" -> "failed";
            case "unknown" -> "unknown";
            default -> {
                if (PlatformDeliveryActionEnum.HANDOFF.getValue().equals(row.getDeliveryAction())
                        && "reserved".equals(row.getClaimStatus())
                        && "handoffReady".equals(row.getReceiptType())
                        && "succeeded".equals(row.getReceiptStatus())) {
                    yield "handoffReady";
                }
                if ("manualReconciliation".equals(row.getReceiptType())) {
                    yield "effectConfirmed".equals(row.getReceiptStatus()) ? "succeeded"
                            : "noEffectConfirmed".equals(row.getReceiptStatus()) ? "failed" : "unknown";
                }
                yield row.getAttemptStatus() == null ? "pending" : row.getAttemptStatus();
            }
        };
        var job = jobKey == null ? null : jobs.get(jobKey);
        String successMeaning = java.util.Arrays.stream(PlatformDeliveryActionEnum.values())
                .filter(action -> action.getValue().equals(row.getDeliveryAction()))
                .map(PlatformDeliveryActionEnum::getSuccessMeaning)
                .findFirst().orElse("unknown");
        return new PublishPlanResultVO.TargetResultVO(
                id(row.getTargetId()), row.getPlatformKey(),
                blankDefault(row.getPlatformName(), row.getPlatformKey()),
                id(row.getAccountId()), blankDefault(row.getAccountName(), "未命名账号"), row.getSceneKey(),
                row.getDeliveryAction(), successMeaning, status,
                "unknown".equals(status) ? id(row.getClaimVersion()) : null,
                id(job == null ? null : job.jobId()),
                job == null ? null : job.status(), id(row.getAttemptId()), row.getAttemptStep(),
                id(row.getReceiptId()), row.getReceiptType(), id(row.getProviderReceiptId()),
                row.getExternalRefId(),
                row.getStartedTime(), row.getFinishedTime());
    }

    private String deliveryStatus(PublishTargetResultRowDTO row) {
        if ("manualReconciliation".equals(row.getReceiptType())) {
            return "effectConfirmed";
        }
        for (var action : PlatformDeliveryActionEnum.values()) {
            if (action.getValue().equals(row.getDeliveryAction())
                    && action.getSuccessMeaning().equals(row.getReceiptType())
                    && "succeeded".equals(row.getReceiptStatus())) {
                if (action == PlatformDeliveryActionEnum.SUBMIT && row.getProviderReceiptId() != null) {
                    for (var status : PublishProviderStatusEnum.values()) {
                        if (status.getValue().equals(row.getProviderStatus())) {
                            return status.getValue();
                        }
                    }
                    return "needsAttention";
                }
                return action.getSuccessMeaning();
            }
        }
        // 占用已记效果但回执不一致时需人工排查，不能走 unknown Claim 的核对入口。
        return "needsAttention";
    }

    private void requireRead(WorkspaceRequestContext context) {
        if (context == null || context.getWorkspaceId() == null || context.getOperatorUserId() == null) {
            throw new BusinessException(Code.WORKSPACE_FORBIDDEN);
        }
        workspaceService.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(),
                WorkspacePermissionEnum.PUBLISH_READ);
    }

    private String id(Long value) { return value == null ? null : value.toString(); }

    private String blankDefault(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value;
    }
}
