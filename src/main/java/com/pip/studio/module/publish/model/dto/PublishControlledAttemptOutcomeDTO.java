package com.pip.studio.module.publish.model.dto;

import java.time.LocalDateTime;

/**
 * 受控联调 Attempt 的失败或未知结果事实；不证明平台最终结果或验证通过。
 *
 * @param workspaceId 原测试空间
 * @param operatorUserId 最终确认并触发任务的操作者
 * @param platformAccountId 冻结的目标账号
 * @param platformKey 真实平台键
 * @param sceneKey 冻结的场景键
 * @param ruleBundleId 冻结规则版本
 * @param ruleHash 冻结规则摘要
 * @param packageVersionId 最终确认的包版本
 * @param payloadHash 最终确认的载荷摘要
 * @param commandId 已确认的执行意图
 * @param jobId 原交付任务
 * @param attemptId 原尝试
 * @param observationReceiptId 同次 Attempt 的内部异常观察回执，不是供应商最终结果
 * @param claimId 原平台占用
 * @param claimVersion Attempt 记录的占用代次，不代表现在仍占用
 * @param testGrantId 原受控资格
 * @param adapterKey 原执行器键
 * @param adapterVersion 原 Worker 记录的执行器版本，失败发生在绑定前可为空
 * @param deliveryAction 真实动作；投稿异常仍不证明供应商最终结果
 * @param attemptStatus 内部 failed/unknown，不能等同供应商最终结果
 * @param step 最后记录步骤
 * @param testGrantEffectCheckedAtUtc 副作用前资格复核时间；不证明已发生外部副作用
 * @param startedTime Attempt 开始时间
 * @param finishedTime Attempt 终态时间
 */
public record PublishControlledAttemptOutcomeDTO(
        Long workspaceId, Long operatorUserId, Long platformAccountId,
        String platformKey, String sceneKey, Long ruleBundleId, String ruleHash,
        Long packageVersionId, String payloadHash, Long commandId, Long jobId,
        Long attemptId, Long observationReceiptId, Long claimId, Long claimVersion, Long testGrantId,
        String adapterKey, Integer adapterVersion, String deliveryAction,
        String attemptStatus, String step, LocalDateTime testGrantEffectCheckedAtUtc,
        LocalDateTime startedTime, LocalDateTime finishedTime
) {}
