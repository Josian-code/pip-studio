import { requestClient } from '#/api/request';

/** 后台连接仍操作本人有权 Workspace，不使用管理员职责代替空间权限。 */
export interface BootstrapAccount {
  id: string;
  name: null | string;
  platformKey: string;
}

export interface BootstrapConnectionState {
  account: {
    id: string;
    platformKey: string;
    externalAccountId: string;
    identityVersion: number;
    authVersion: number;
  };
  credential: { credentialVersion: null | string; canReadEncrypted: boolean };
  credentialCurrentlyValid: boolean;
}

export interface BootstrapPrepare {
  workspaceId: string;
  accountId: string;
  expectedIdentityVersion: number;
  expectedAuthVersion: number;
  expectedCredentialVersion: null | string;
  idempotencyKey: string;
  sceneKey: string;
  ruleBundleId: string;
  expectedRuleHash: string;
}

export interface BootstrapAction {
  commandId: string;
  accountId: string;
  status: string;
  expiresAt?: string;
  confirmationExpiresAt?: string;
  jobId?: null | string;
  target?: null | {
    sceneKey: null | string;
    ruleBundleId: null | string;
    bootstrapValidUntil: null | string;
  };
}

export interface BootstrapCredentialState {
  workspaceId: string;
  accountId: string;
  identityVersion: number;
  authVersion: number;
  credentialVersion: null | string;
  storageStatus: string;
  cipherFormat: null | string;
  keyId: null | string;
  canReadEncrypted: boolean;
}

/** 原连接 Job 的无秘密事实；这里只投影本流程需要的字段。 */
export interface BootstrapJob {
  jobId: string;
  commandId: string;
  workspaceId: string;
  accountId: string;
  status: string;
}

export interface BootstrapCommandDetail {
  command: { commandId: string; status: string };
  jobs?: BootstrapJob[];
}

export function pageBootstrapAccounts(
  workspaceId: string,
  platformKey: string,
  query: string,
  page: number,
) {
  return requestClient.get<{ records: BootstrapAccount[]; totalCount: number }>(
    '/account/page',
    {
      params: { workspaceId, platformKey, query, page, size: 20 },
    },
  );
}

export function getBootstrapConnection(workspaceId: string, accountId: string) {
  return requestClient.get<BootstrapConnectionState>(
    '/account/connection/state',
    { params: { workspaceId, accountId } },
  );
}

export function prepareBootstrapAction(
  kind: 'credential' | 'connection',
  payload: BootstrapPrepare,
) {
  return requestClient.post<BootstrapAction>(`/account/${kind}/prepare`, {
    ...payload,
    ...(kind === 'connection' ? { operation: 'verify' } : {}),
  });
}

export function recoverBootstrapAction(
  kind: 'credential' | 'connection',
  workspaceId: string,
  idempotencyKey: string,
) {
  return requestClient.get<{
    credential?: null | BootstrapAction;
    connection?: null | BootstrapAction;
  }>(`/account/${kind}/recovery`, {
    params: { workspaceId, idempotencyKey },
  });
}

export function getBootstrapCommand(workspaceId: string, commandId: string) {
  return requestClient.get<BootstrapCommandDetail>(
    '/execution/command/detail',
    { params: { workspaceId, commandId } },
  );
}

export function getBootstrapJob(workspaceId: string, jobId: string) {
  return requestClient.get<{ job: BootstrapJob }>(
    '/execution/job/fact/detail',
    {
      params: { workspaceId, jobId },
    },
  );
}

/** 只拒绝待确认命令；批准或执行中不在该接口的取消承诺内。 */
export function cancelBootstrapCommand(workspaceId: string, commandId: string) {
  return requestClient.post<BootstrapCommandDetail>(
    '/execution/command/cancel',
    {
      workspaceId,
      commandId,
      decision: 'rejected',
      decisionJson: '{}',
    },
  );
}

export function confirmBootstrapCommand(
  workspaceId: string,
  commandId: string,
) {
  return requestClient.post('/execution/command/confirm', {
    workspaceId,
    commandId,
    decision: 'confirmed',
    decisionJson: '{}',
  });
}

/** Secret 只在本次写请求中使用，不进入 Command、日志、恢复定位或业务状态。 */
export function executeBootstrapCredential(
  workspaceId: string,
  commandId: string,
  secret: string,
) {
  return requestClient.post<BootstrapCredentialState>(
    '/account/credential/execute',
    { workspaceId, commandId, secret },
  );
}

export function executeBootstrapConnection(
  workspaceId: string,
  commandId: string,
) {
  return requestClient.post<BootstrapAction>('/account/connection/execute', {
    workspaceId,
    commandId,
  });
}
