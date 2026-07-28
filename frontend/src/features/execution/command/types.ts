export type PlatformId = string | number;

export interface CommandRecord {
  [key: string]: unknown;
}

export interface WorkspaceShell extends CommandRecord {
  defaultTimezone?: string | undefined;
  id?: PlatformId | null | undefined;
  name?: string | undefined;
  status?: string | undefined;
}

export interface CommandContext {
  activePlatformAccountId?: PlatformId | null | undefined;
  workspaceId: PlatformId;
}

export interface CommandCreateRequest {
  activePlatformAccountId?: PlatformId | null | undefined;
  commandSource?: string | undefined;
  commandType: string;
  idempotencyKey?: string | undefined;
  metaJson?: string | undefined;
  operatingBriefSnapshotId?: PlatformId | null | undefined;
  policySnapshotJson?: string | undefined;
  requestJson?: string | undefined;
  requiresConfirmation?: boolean | undefined;
  riskLevel?: string | undefined;
  workspaceId: PlatformId;
}

export interface CommandResponse extends CommandRecord {
  activePlatformAccountId?: PlatformId | null | undefined;
  commandId: PlatformId;
  commandSource?: string | undefined;
  commandType?: string | undefined;
  confirmedTime?: string | null | undefined;
  createTime?: string | undefined;
  errorCode?: string | undefined;
  errorMessage?: string | undefined;
  idempotencyKey?: string | undefined;
  operatingBriefSnapshotId?: PlatformId | null | undefined;
  operatorUserId?: PlatformId | null | undefined;
  policySnapshotJson?: string | undefined;
  quotaReservationId?: PlatformId | null | undefined;
  requestJson?: string | undefined;
  requiresConfirmation?: boolean | undefined;
  resultJson?: string | undefined;
  riskLevel?: string | undefined;
  status?: string | undefined;
  traceId?: string | undefined;
  updateTime?: string | undefined;
  workspaceId?: PlatformId | undefined;
}

export interface CommandJobResponse extends CommandRecord {
  accountId?: PlatformId | null | undefined;
  articleId?: PlatformId | null | undefined;
  commandId?: PlatformId | null | undefined;
  createTime?: string | undefined;
  inputJson?: string | undefined;
  jobId: PlatformId;
  jobKey?: string | undefined;
  jobType?: string | undefined;
  maxAttempts?: number | string | null | undefined;
  message?: string | undefined;
  outputJson?: string | undefined;
  parentJobId?: PlatformId | null | undefined;
  status?: string | undefined;
  timeoutSeconds?: number | string | null | undefined;
  traceId?: string | undefined;
  updateTime?: string | undefined;
  userId?: PlatformId | null | undefined;
  workspaceId?: PlatformId | null | undefined;
}

export interface CommandConfirmationResponse extends CommandRecord {
  commandId: PlatformId;
  confirmTime?: string | null | undefined;
  confirmUserId?: PlatformId | null | undefined;
  confirmationId: PlatformId;
  confirmationType?: string | undefined;
  decisionJson?: string | undefined;
  promptJson?: string | undefined;
  status?: string | undefined;
}

export interface CommandDetailQuery {
  commandId: PlatformId;
  workspaceId: PlatformId;
}

export interface CommandDetailResponse extends CommandRecord {
  command?: CommandResponse | null | undefined;
  confirmations?: CommandConfirmationResponse[] | undefined;
  jobs?: CommandJobResponse[] | undefined;
}

export interface CommandConfirmRequest extends CommandDetailQuery {
  decision: "confirmed" | "rejected";
  decisionJson?: string | undefined;
}
