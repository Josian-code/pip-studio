import { apiGet, apiPostJson } from "@/shared/api/request";
import type { CreationContentType, CreationMode, CreativeBriefInput } from "@/features/content/creation";
import type { SubscriptionExpansionSnapshot } from "./subscription-expansion.api";

/** 热点准备请求不接受客户端原文、账号画像或报价。 */
export interface HotspotManagedExpansionPreparePayload {
  workspaceId: string;
  requestId: string;
  hotspotItemId: string;
  creationMode: CreationMode;
  accountId?: string;
  expectedIdentityVersion?: number;
  expectedProfileVersion?: number;
  contentType: CreationContentType;
  userRequirements: string;
  /** 创作页原始输入，服务端按账号版本生成有效条件。 */
  creationInput?: CreativeBriefInput;
}

/** 冻结可读热点原文与预算上限，不调用模型。 */
export function prepareHotspotManagedExpansion(payload: HotspotManagedExpansionPreparePayload, signal?: AbortSignal) {
  return apiPostJson<SubscriptionExpansionSnapshot>("/inspiration/hotspot/expansion/prepare", payload, { signal });
}

/** 按原摘要人工确认后创建唯一托管任务。 */
export function startHotspotManagedExpansion(
  payload: { workspaceId: string; commandId: string; expectedScopeHash: string },
  signal?: AbortSignal,
) {
  return apiPostJson<SubscriptionExpansionSnapshot>("/inspiration/hotspot/expansion/start", payload, { signal });
}

/** 原 UUID 只读恢复，不在刷新或轮询时重新提交任务。 */
export function recoverHotspotManagedExpansion(query: { workspaceId: string; requestId: string }, signal?: AbortSignal) {
  return apiGet<SubscriptionExpansionSnapshot | null>("/inspiration/hotspot/expansion/recovery", { query, signal });
}
