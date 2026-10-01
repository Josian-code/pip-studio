import type { CreativeInspirationAdoptPayload } from "@/features/content/creation";

export interface PendingInspirationAdoption {
  key: string;
  sourceId: string;
  payload: CreativeInspirationAdoptPayload;
}

/** 仅保存当前标签页未确认的原请求，不缓存 Brief 或发散候选正文。 */
const STORAGE_PREFIX = "pip-studio:inspiration:pending-adoption";
const REQUEST_ID = /^[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}$/;

function storageKey(source: "hotspot" | "subscription", workspaceId: string, operatorId: string) {
  return `${STORAGE_PREFIX}:${source}:${workspaceId}:${operatorId}`;
}

/** 只读取当前身份原请求；浏览器存储不能作为服务端采用成功的证据。 */
export function readPendingAdoption(source: "hotspot" | "subscription", workspaceId: string,
  operatorId: string): PendingInspirationAdoption | null {
  if (!workspaceId || !operatorId) return null;
  const key = storageKey(source, workspaceId, operatorId);
  try {
    const raw = sessionStorage.getItem(key);
    if (!raw) return null;
    const value: unknown = JSON.parse(raw);
    if (!value || typeof value !== "object") return null;
    const pending = value as PendingInspirationAdoption;
    if (typeof pending.key !== "string" || typeof pending.sourceId !== "string" ||
        pending.payload?.workspaceId !== workspaceId || !REQUEST_ID.test(pending.payload.requestId)) return null;
    return pending;
  } catch {
    return null;
  }
}

/** 发送前持久化原幂等键和载荷；存储失败时拒绝提交以免响应丢失后无法重试原请求。 */
export function savePendingAdoption(source: "hotspot" | "subscription", workspaceId: string,
  operatorId: string, pending: PendingInspirationAdoption): void {
  if (!workspaceId || !operatorId || pending.payload.workspaceId !== workspaceId ||
      !REQUEST_ID.test(pending.payload.requestId)) throw new Error("无法保存原采用请求，请刷新登录状态");
  try {
    sessionStorage.setItem(storageKey(source, workspaceId, operatorId), JSON.stringify(pending));
  } catch {
    throw new Error("浏览器无法保留原采用请求，请检查当前标签页存储设置");
  }
}

/** 仅在服务端观察到原结果且完成导航后清理本标签页请求。 */
export function clearPendingAdoption(source: "hotspot" | "subscription", workspaceId: string,
  operatorId: string, requestId: string): void {
  const key = storageKey(source, workspaceId, operatorId);
  try {
    const pending = readPendingAdoption(source, workspaceId, operatorId);
    if (pending?.payload.requestId === requestId) sessionStorage.removeItem(key);
  } catch {
    // 本地清理失败不改变服务端采用事实；下次进入仍会只读恢复原 Brief。
  }
}
