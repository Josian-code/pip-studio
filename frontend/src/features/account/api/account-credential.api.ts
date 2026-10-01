import { apiGet, apiPostJson } from "@/shared/api/request";
import type { AccountSnapshotQuery } from "./account-profile.api";

/** 只表达存储可用性，不表示平台授权或发送权限。 */
export type CredentialStorageStatus = "missing" | "legacy" | "encrypted" | "keyUnavailable" | "unavailable";
/** 存储维护不替换第三方平台 Secret、不刷新或撤销 Token。 */
export type CredentialMaintenanceOperation = "migrate" | "rotate";

export interface PlatformAccountCredentialState {
  workspaceId: string;
  accountId: string;
  identityVersion: number;
  authVersion: number;
  credentialVersion: string | null;
  storageStatus: CredentialStorageStatus;
  cipherFormat: string | null;
  /** 非秘密密钥标识，不是密钥值。 */
  keyId: string | null;
  /** 仅表示存储绑定和部署密钥就绪，未实际解密。 */
  canReadEncrypted: boolean;
}

export interface CredentialMaintenancePreparePayload {
  workspaceId: string;
  accountId: string;
  expectedIdentityVersion: number;
  expectedAuthVersion: number;
  expectedCredentialVersion: string;
  operation: CredentialMaintenanceOperation;
  idempotencyKey: string;
}

export interface CredentialMaintenanceConfirmation {
  commandId: string;
  accountId: string;
  status: string;
  operation: CredentialMaintenanceOperation;
  targetKeyId: string;
  /** 沿用现有 Command 的服务端时间口径。 */
  expiresAt: string;
}

export interface CredentialMaintenanceExecutePayload {
  workspaceId: string;
  commandId: string;
}

/** 一次向指定账号配置秘密的意图，准备请求不带 Secret。 */
export interface AccountCredentialPreparePayload {
  workspaceId: string;
  accountId: string;
  expectedIdentityVersion: number;
  expectedAuthVersion: number;
  expectedCredentialVersion: string | null;
  idempotencyKey: string;
  sceneKey?: string;
  ruleBundleId?: string;
  expectedRuleHash?: string;
}

/** 原键查询不会重新准备或延长期限。 */
export function recoverAccountCredential(query: { workspaceId: string; idempotencyKey: string }) {
  return apiGet<{ observed: boolean; credential: AccountCredentialConfirmation | null }>("/account/credential/recovery", { query });
}

export interface AccountCredentialConfirmation {
  commandId: string;
  accountId: string;
  externalIdentity: string;
  status: string;
  expiresAt: string;
  target: AccountConnectionConfirmationTarget | null;
}

/** 服务端原确认目标摘要，不含实际地址、Secret 或完整绑定。 */
export interface AccountConnectionConfirmationTarget {
  sceneKey: string | null;
  ruleBundleId: string | null;
  ruleHash: string | null;
  connectionStrategyKey: string | null;
  protocolKey: string | null;
  protocolContractVersion: number | null;
  endpointProfileKey: string | null;
  bootstrapValidUntil: string | null;
}

export interface AccountCredentialExecutePayload {
  workspaceId: string;
  commandId: string;
  /** 仅在用户确认后的请求内使用，不进入 store、日志或持久化。 */
  secret: string;
}

/**
 * 准备向明确账号保存本次输入的 Secret；不上传、暂存或校验秘密。
 * @param payload 身份和存储版本、幂等键。
 * @returns 无秘密确认摘要；必须显式确认后执行。
 */
export function prepareAccountCredential(payload: AccountCredentialPreparePayload) {
  return apiPostJson<AccountCredentialConfirmation>("/account/credential/prepare", payload);
}

/**
 * 保存用户当次输入的秘密，原子更新存储、身份版本及 Command。
 * @param payload 已明确确认的动作与只写秘密。
 * @returns 当前存储摘要，不代表平台授权，不发起平台请求。
 */
export function executeAccountCredential(payload: AccountCredentialExecutePayload) {
  return apiPostJson<PlatformAccountCredentialState>("/account/credential/execute", payload);
}

/**
 * 查询指定账号的凭据存储状态。
 * @param query 显式空间和账号。
 * @param signal 调用方取消信号。
 * @returns 无秘密状态，不读取密文或明文，不迁移历史数据。
 */
export function getAccountCredentialState(query: AccountSnapshotQuery, signal?: AbortSignal) {
  return apiGet<PlatformAccountCredentialState>("/account/credential/state", { query, signal });
}

/**
 * 冻结存储迁移或轮换请求，创建必须人工确认的 Command。
 * @param payload 账号与已读取版本；目标加密密钥由服务端冻结。
 * @returns 待确认摘要，不变更秘密，不触发第三方请求。
 */
export function prepareCredentialMaintenance(payload: CredentialMaintenancePreparePayload) {
  return apiPostJson<CredentialMaintenanceConfirmation>("/account/credential/maintenance/prepare", payload);
}

/**
 * 执行经用户明确确认的存储维护，不替用户调用 Command 确认。
 * @param payload 当前空间与已确认 Command；账号及版本从后端冻结快照恢复。
 * @returns 维护后的无秘密状态；版本、权限、有效期变化时拒绝。
 */
export function executeCredentialMaintenance(payload: CredentialMaintenanceExecutePayload) {
  return apiPostJson<PlatformAccountCredentialState>("/account/credential/maintenance/execute", payload);
}
