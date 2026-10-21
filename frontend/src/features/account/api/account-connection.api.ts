import { apiGet, apiPostJson } from "@/shared/api/request";
import type { PlatformAccountCredentialState, AccountConnectionConfirmationTarget } from "./account-credential.api";
import type { AccountSnapshotQuery, PlatformAccountIdentity } from "./account-profile.api";
import type { AccountDirectoryPage } from "./account-directory.api";

/** disconnect 只在 Pip Studio 断开，不表示平台侧撤权。 */
export type AccountConnectionOperation = "verify" | "refresh" | "disconnect";

/** 已部署连接策略的有限展示描述，不包含秘密，也不代表已授权或可发送。 */
export interface AccountConnectionProductDescription {
  displayName: string;
  description: string;
  identityLabel: string;
  secretLabel: string;
  supportedOperations: AccountConnectionOperation[];
  verificationMeaning: string;
  disconnectMeaning: string;
}

/** 连接证据查询不会隐式刷新或获得发送权限。 */
export interface AccountConnectionState {
  account: PlatformAccountIdentity;
  credential: PlatformAccountCredentialState;
  /** 最近实际检查时间，UTC。 */
  verifiedAt: string | null;
  /** 接口凭据证据有效截止时间，UTC，不是外部授权期限。 */
  credentialValidUntil: string | null;
  connectionSupported: boolean;
  manualSecretSupported: boolean;
  credentialCurrentlyValid: boolean;
  providerRevocationSupported: boolean;
  bindingSelectionRequired: boolean;
  /** 未接入或原连接绑定无法核实时为空。 */
  productDescription: AccountConnectionProductDescription | null;
}

export interface AccountConnectionPreparePayload {
  workspaceId: string;
  accountId: string;
  expectedIdentityVersion: number;
  expectedAuthVersion: number;
  expectedCredentialVersion: string | null;
  operation: AccountConnectionOperation;
  idempotencyKey: string;
  sceneKey?: string;
  ruleBundleId?: string;
  expectedRuleHash?: string;
}

export interface AccountConnectionOption {
  sceneKey: string;
  sceneName: string;
  ruleBundleId: string | null;
  ruleHash: string | null;
  connectionStrategyKey: string | null;
  protocolKey: string | null;
  protocolContractVersion: number | null;
  endpointProfileKey: string | null;
  bindingHash: string | null;
  manualSecretSupported: boolean;
  available: boolean;
  blockers: string[];
  /** 不可用方案不声明可执行的产品描述。 */
  productDescription: AccountConnectionProductDescription | null;
}

/** 总数为场景证据数，前台可在已加载页归并相同绑定。 */
export function getAccountConnectionOptions(query: AccountSnapshotQuery & { page?: number; size?: number }, signal?: AbortSignal) {
  return apiGet<AccountDirectoryPage<AccountConnectionOption>>("/account/connection/options", { query, signal });
}

/** 原键查询没有连接、确认或 Job 创建副作用。 */
export function recoverAccountConnection(query: { workspaceId: string; idempotencyKey: string }) {
  return apiGet<{ observed: boolean; connection: AccountConnectionAction | null }>("/account/connection/recovery", { query });
}

export interface AccountConnectionAction {
  commandId: string;
  accountId: string;
  operation: AccountConnectionOperation;
  /** 准备/同步完成为 Command 状态，异步提交为 Job 状态。 */
  status: "awaitingConfirmation" | "approved" | "succeeded" | "queued" | "running" | "completed" | "failed" | "canceled";
  /** 未提交或同步断开时为空；任务结果通过 execution 的查询接口读取。 */
  jobId: string | null;
  /** 沿用 Command 的服务端时间口径，仅约束首次执行，不用于前端推导权限。 */
  confirmationExpiresAt: string;
  target: AccountConnectionConfirmationTarget | null;
}

export interface AccountConnectionExecutePayload {
  workspaceId: string;
  commandId: string;
}

/**
 * 查询明确账号的已记录连接证据和存储状态。
 * @param query 当前空间与账号，不从激活账号补全。
 * @param signal 调用方取消信号。
 * @returns 无秘密状态，不发起外部请求或自动连接。
 */
export function getAccountConnectionState(query: AccountSnapshotQuery, signal?: AbortSignal) {
  return apiGet<AccountConnectionState>("/account/connection/state", { query, signal });
}

/**
 * 准备已保存凭据的检查、刷新或本地断开，创建必须人工确认的 Command。
 * @param payload 明确账号、操作、已读版本和本次幂等键。
 * @returns 待确认摘要，不修改账号或请求平台。
 */
export function prepareAccountConnection(payload: AccountConnectionPreparePayload) {
  return apiPostJson<AccountConnectionAction>("/account/connection/prepare", payload);
}

/**
 * 提交已由用户明确确认的连接动作，不代替用户调用 Command 确认。
 * @param payload 空间与已确认 Command；操作和账号从后端冻结快照恢复。
 * @returns 验证/刷新返回 Job，断开同步完成；平台侧撤权不在本接口的承诺内。
 */
export function executeAccountConnection(payload: AccountConnectionExecutePayload) {
  return apiPostJson<AccountConnectionAction>("/account/connection/execute", payload);
}
