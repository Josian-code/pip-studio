import type { PublishPlan, PublishPlanTarget, PublishPackageVersion } from "../api/publish-plan.api";

/** 只把后端在事务内拒绝的校验错误当作确定失败。请求键冲突、超时、响应损坏都需按原键核对。 */
export function refusedPreparation(reason: unknown) {
  return reason instanceof Error && "code" in reason && [17007, 17012].includes(Number(reason.code));
}

export function sameTarget(a: PublishPlanTarget, b: PublishPlanTarget) {
  return a.targetId === b.targetId && a.accountId === b.accountId && a.platformKey === b.platformKey
    && (a.testGrantId ?? null) === (b.testGrantId ?? null)
    && a.identityVersion === b.identityVersion && a.sceneKey === b.sceneKey && a.sceneVersion === b.sceneVersion
    && a.deliveryMode === b.deliveryMode && a.deliveryAction === b.deliveryAction;
}

export function requirePreparedTarget(original: PublishPlan, current: PublishPlan, target: PublishPlanTarget,
  value: PublishPackageVersion, requestId: string, requestHash: string, expectedVersion = target.version) {
  const updated = current.targets.find((item) => item.targetId === target.targetId);
  if (!updated || !sameTarget(updated, target) || !value.publishPackageId || !value.packageVersionId
    || updated.publishPackageId !== value.publishPackageId || current.planId !== original.planId
    || current.version !== original.version || current.workspaceId !== original.workspaceId
    || current.contentBodyId !== original.contentBodyId || current.bodyHash !== original.bodyHash
    || current.status !== "preparing" || current.targets.length !== original.targets.length
    || !original.targets.every((prior) => current.targets.some((item) => sameTarget(prior, item)))
    || value.planTargetId !== target.targetId || value.platformKey !== target.platformKey
    || value.sceneKey !== target.sceneKey || value.packageRequestId !== requestId || value.requestHash !== requestHash
    || (value.testGrantId ?? null) !== (target.testGrantId ?? null)
    || !/^\d+$/.test(expectedVersion) || updated.version !== String(BigInt(expectedVersion) + 1n)) {
    throw new Error("目标发布包与原计划不一致，请重新读取。");
  }
  return updated;
}
