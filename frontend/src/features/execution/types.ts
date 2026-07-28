import type { PlatformId } from "@/features/execution/command";

export interface JobRecord {
  [key: string]: unknown;
}

export interface JobResponse extends JobRecord {
  accountId?: PlatformId | null | undefined;
  articleId?: PlatformId | null | undefined;
  commandId?: PlatformId | null | undefined;
  createTime?: string | undefined;
  inputJson?: string | undefined;
  jobId: PlatformId;
  jobKey?: string | undefined;
  jobType?: string | undefined;
  maxAttempts?: number | string | undefined;
  message?: string | undefined;
  outputJson?: string | undefined;
  parentJobId?: PlatformId | null | undefined;
  status?: string | undefined;
  timeoutSeconds?: number | string | undefined;
  traceId?: string | undefined;
  updateTime?: string | undefined;
  userId?: PlatformId | null | undefined;
  workspaceId?: PlatformId | undefined;
}

export interface JobEventResponse extends JobRecord {
  commandId?: PlatformId | null | undefined;
  createdAt?: string | undefined;
  eventId: PlatformId;
  eventSeq?: number | string | undefined;
  jobId: PlatformId;
  message?: string | undefined;
  payload?: JobRecord | null | undefined;
  stage?: string | undefined;
  status?: string | undefined;
  traceId?: string | undefined;
  type?: string | undefined;
  visibility?: string | undefined;
}

export interface JobArtifactResponse extends JobRecord {
  artifactId: PlatformId;
  artifactName?: string | undefined;
  artifactType?: string | undefined;
  checksum?: string | undefined;
  commandId?: PlatformId | null | undefined;
  contentType?: string | undefined;
  jobId: PlatformId;
  payloadJson?: string | undefined;
  sizeBytes?: number | string | undefined;
  status?: string | undefined;
  storageKey?: string | undefined;
  storageKind?: string | undefined;
  summaryJson?: string | undefined;
}

export interface JobDetailQuery {
  jobId: PlatformId;
  workspaceId: PlatformId;
}

export interface JobDetailResponse extends JobRecord {
  artifacts?: JobArtifactResponse[] | undefined;
  events?: JobEventResponse[] | undefined;
  job?: JobResponse | null | undefined;
}
