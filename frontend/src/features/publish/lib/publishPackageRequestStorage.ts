import {
  getStudioStorageJson,
  isStudioStorageAvailable,
  removeStudioStorageItem,
  scopedStudioStorageKey,
  setStudioStorageJson,
} from "@/shared/lib/storage";

export type PublishPackageRequestSnapshot = {
  workspaceId: string;
  planId: string;
  planTargetId: string;
  packageRequestId: string;
  requestType: "prepare" | "reprepare";
  expectedTargetVersion: string;
  expectedCurrentVersionId: string | null;
  requestHash: string;
  payloadJson: string;
};

function storageKey(value: Pick<PublishPackageRequestSnapshot, "workspaceId" | "planTargetId" | "packageRequestId">) {
  return scopedStudioStorageKey(
    `publish-package-request:${value.planTargetId}:${value.packageRequestId}`,
    { workspaceId: value.workspaceId },
  );
}

function valid(value: unknown): value is PublishPackageRequestSnapshot {
  if (!value || typeof value !== "object") return false;
  const item = value as Partial<PublishPackageRequestSnapshot>;
  return typeof item.workspaceId === "string"
    && typeof item.planId === "string"
    && typeof item.planTargetId === "string"
    && typeof item.packageRequestId === "string"
    && (item.requestType === "prepare" || item.requestType === "reprepare")
    && typeof item.expectedTargetVersion === "string"
    && (item.expectedCurrentVersionId === null || typeof item.expectedCurrentVersionId === "string")
    && typeof item.requestHash === "string"
    && typeof item.payloadJson === "string";
}

/** 保存发布包原始请求的最小非秘密快照，仅用于网络异常和刷新后的原键恢复。 */
export function savePublishPackageRequest(snapshot: PublishPackageRequestSnapshot): void {
  if (!isStudioStorageAvailable()) return;
  try {
    setStudioStorageJson(storageKey(snapshot), snapshot);
  } catch {
    // 浏览器存储被禁用时仍允许服务端请求继续执行；此时未知结果只能只读核对。
  }
}

/** 读取指定目标的原发布包请求快照，不把当前表单值当作历史请求输入。 */
export function readPublishPackageRequest(
  value: Pick<PublishPackageRequestSnapshot, "workspaceId" | "planTargetId" | "packageRequestId">,
): PublishPackageRequestSnapshot | null {
  if (!isStudioStorageAvailable()) return null;
  try {
    const item = getStudioStorageJson<unknown>(storageKey(value));
    return valid(item) ? item : null;
  } catch {
    return null;
  }
}

/** 原请求已经从服务端读回后清理本地快照，服务器事实不受影响。 */
export function clearPublishPackageRequest(
  value: Pick<PublishPackageRequestSnapshot, "workspaceId" | "planTargetId" | "packageRequestId">,
): void {
  if (!isStudioStorageAvailable()) return;
  try {
    removeStudioStorageItem(storageKey(value));
  } catch {
    // 清理失败不影响已经读回的服务端版本。
  }
}
