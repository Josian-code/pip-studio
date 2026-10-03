import { requestClient } from '#/api/request';

export interface PublishHandoffQuery {
  workspaceId: string;
  planId: string;
  planTargetId: string;
  attemptId: string;
}

export interface PublishHandoffArtifact {
  artifactId: string;
  artifactHash: string;
  workspaceId: string;
  planId: string;
  planTargetId: string;
  attemptId: string;
  jobId: string;
  packageVersionId: string;
  accountId: string;
  platformKey: string;
  sceneKey: string;
  fields: Array<{ key: string; value: string }>;
  media: Array<Record<string, unknown>>;
  providerVerified: false;
}

export function getPublishHandoffArtifact(query: PublishHandoffQuery) {
  return requestClient.get<PublishHandoffArtifact>('/publish/plan/handoff/detail', {
    params: query,
  });
}

export function downloadPublishHandoffArtifact(query: PublishHandoffQuery) {
  return requestClient.get<Blob>('/publish/plan/handoff/download', {
    params: query,
    responseType: 'blob',
  });
}

export interface PublishProviderQueryResult {
  attemptId: string;
  status: string;
  providerStatus: string | null;
  externalRefId: string | null;
  message: string | null;
}

export function queryPublishProvider(workspaceId: string, attemptId: string) {
  return requestClient.post<PublishProviderQueryResult>('/publish/plan/provider/query', {
    workspaceId,
    attemptId,
  });
}

