import type { PlatformId } from "@/features/execution/command";

export interface PublishRecord {
  [key: string]: unknown;
}

export type ContentItemId = PlatformId;
export type OptionValue = string | number | boolean;

export interface PublishRecordItem extends PublishRecord {
  id?: string | number | undefined;
  articleId?: string | number | undefined;
  compositeScore?: unknown | undefined;
  contentKind?: string | undefined;
  detailUrl?: string | undefined;
  lastTaskId?: string | number | null | undefined;
  publishedMediaId?: string | undefined;
  publishUrl?: string | undefined;
  qualityHumanizerLabels?: string[] | undefined;
  qualityHumanizerSummary?: string | undefined;
  qualityLabel?: string | undefined;
  recordKind?: string | undefined;
  recordUrl?: string | undefined;
  sourceType?: string | undefined;
  sourceTypeLabel?: string | undefined;
  status?: string | undefined;
  statusLabel?: string | undefined;
  themeName?: string | undefined;
  title?: string | undefined;
  updatedAt?: string | undefined;
}

export interface PublishRecordsPayload extends PublishRecord {
  ok?: boolean | undefined;
  session?: PublishRecord | undefined;
  account?: PublishRecord | null | undefined;
  message?: string | undefined;
  deleted?: boolean | undefined;
  deletedCount?: number | undefined;
  records?: PublishRecordItem[] | undefined;
  stickerRecords?: PublishRecordItem[] | undefined;
}

export interface PublishDeleteCommandPayload {
  commandId: string | number;
}

export interface SelectOption extends PublishRecord {
  label?: string | undefined;
  value?: OptionValue | undefined;
}

export interface PublishAccount extends PublishRecord {
  name?: string | null | undefined;
  wechatAuthor?: string | null | undefined;
}

export interface PublishRequirements extends PublishRecord {
  accountId?: PlatformId | null | undefined;
  accountName?: string | null | undefined;
  blockers?: unknown[] | undefined;
  message?: string | undefined;
  ready?: boolean | undefined;
}

export interface PublishEditorFormState {
  summary: string;
  title: string;
}

export interface PublishEditorUiState extends PublishRecord {
  generatingCover?: boolean | undefined;
  generatingTitles?: boolean | undefined;
  submitting?: boolean | undefined;
  titleCandidateError?: string | undefined;
}

export interface UploadListItem extends PublishRecord {
  name?: string | undefined;
  originFileObj?: File | undefined;
  status?: string | undefined;
  uid?: string | undefined;
  url?: string | undefined;
}

export type BeforeUploadHandler = (file: File) => unknown;

export interface PublishPackageCreateRequest {
  platformAccountId?: PlatformId | null | undefined;
  commandId?: PlatformId | null | undefined;
  contentItemId?: PlatformId | null | undefined;
  contentType: string;
  idempotencyKey?: string | undefined;
  jobId?: PlatformId | null | undefined;
  metaJson?: string | undefined;
  packageJson?: string | undefined;
  packageType: string;
  platformKey: string;
  policySnapshotJson?: string | undefined;
  title?: string | undefined;
  workspaceId: PlatformId;
}

export interface PublishPackageResponse extends PublishRecord {
  platformAccountId?: PlatformId | null | undefined;
  commandId?: PlatformId | null | undefined;
  contentItemId?: PlatformId | null | undefined;
  contentType?: string | undefined;
  createTime?: string | undefined;
  idempotencyKey?: string | undefined;
  jobId?: PlatformId | null | undefined;
  packageJson?: string | undefined;
  packageType?: string | undefined;
  platformKey?: string | undefined;
  publishPackageId: PlatformId;
  status?: string | undefined;
  title?: string | undefined;
  traceId?: string | undefined;
  updateTime?: string | undefined;
  workspaceId?: PlatformId | undefined;
}

export interface PublishAttemptResponse extends PublishRecord {
  actionType?: string | undefined;
  adapterKey?: string | undefined;
  errorCode?: string | undefined;
  errorMessage?: string | undefined;
  externalRefId?: string | undefined;
  failureCategory?: string | undefined;
  finishedTime?: string | null | undefined;
  publishAttemptId: PlatformId;
  publishPackageId: PlatformId;
  startedTime?: string | null | undefined;
  status?: string | undefined;
}

export interface PublishReceiptResponse extends PublishRecord {
  externalRefId?: string | undefined;
  externalUrl?: string | undefined;
  platformKey?: string | undefined;
  publishAttemptId?: PlatformId | null | undefined;
  publishPackageId: PlatformId;
  publishReceiptId: PlatformId;
  receiptJson?: string | undefined;
  receiptType?: string | undefined;
  receivedTime?: string | undefined;
  status?: string | undefined;
}

export interface PublishDraftResponse extends PublishRecord {
  draftJson?: string | undefined;
  draftType?: string | undefined;
  expireTime?: string | null | undefined;
  externalDraftId?: string | undefined;
  externalMediaId?: string | undefined;
  externalUrl?: string | undefined;
  platformKey?: string | undefined;
  publishAttemptId?: PlatformId | null | undefined;
  publishDraftId: PlatformId;
  publishPackageId: PlatformId;
  status?: string | undefined;
  submittedTime?: string | null | undefined;
  title?: string | undefined;
}

export interface PublishPackageDetailQuery {
  publishPackageId: PlatformId;
  workspaceId: PlatformId;
}

export interface PublishPackageDetailResponse extends PublishRecord {
  attempts?: PublishAttemptResponse[] | undefined;
  drafts?: PublishDraftResponse[] | undefined;
  publishPackage?: PublishPackageResponse | null | undefined;
  receipts?: PublishReceiptResponse[] | undefined;
}

export interface PublishContentPayload {
  title?: string | null | undefined;
  summary?: string | null | undefined;
  coverImagePath?: string | null | undefined;
  [key: string]: unknown;
}

export interface PublishAccountPayload {
  name?: string | null | undefined;
  wechatAuthor?: string | null | undefined;
  [key: string]: unknown;
}

export interface PublishRequirementsPayload {
  accountId?: PlatformId | null | undefined;
  accountName?: string | null | undefined;
  blockers?: unknown[] | undefined;
  message?: string | undefined;
  ready?: boolean | undefined;
  [key: string]: unknown;
}

export interface PublishConfirmationResponse extends PublishRecord {
  article?: PublishContentPayload | null | undefined;
  account?: PublishAccountPayload | null | undefined;
  coverUrl?: string | null | undefined;
  previewDoc?: string | null | undefined;
  publishPackage?: PublishPackageResponse | null | undefined;
  publishRequirements?: PublishRequirementsPayload | null | undefined;
  titleCandidates?: unknown | undefined;
}

export interface PublishSuggestionResponse extends PublishRecord {
  summary?: unknown | undefined;
  titleCandidates?: unknown | undefined;
}

export interface PublishCoverClearResponse extends PublishRecord {
  coverUrl?: string | null | undefined;
  message?: string | null | undefined;
  ok?: boolean | undefined;
}

export interface PublishCoverGenerateRequest extends PublishRecord {
  promptHint?: string | null | undefined;
  title?: string | null | undefined;
}

export interface PublishJobSubmitResponse extends PublishRecord {
  message?: string | null | undefined;
  ok?: boolean | undefined;
  publishPackageId?: PlatformId | null | undefined;
  taskId?: PlatformId | null | undefined;
}

export interface WechatPublishActionResponse extends PublishRecord {
  commandId?: PlatformId | null | undefined;
  commandStatus?: string | undefined;
  contentItemId?: PlatformId | null | undefined;
  imageCount?: number | null | undefined;
  mediaId?: string | undefined;
  message?: string | undefined;
  nextAction?: string | undefined;
  ok?: boolean | undefined;
  publishPackageId?: PlatformId | null | undefined;
  requiresConfirmation?: boolean | undefined;
  riskLevel?: string | undefined;
  taskId?: PlatformId | null | undefined;
}
