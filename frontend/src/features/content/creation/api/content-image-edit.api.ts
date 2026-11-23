import { apiGet, apiPostJson } from "@/shared/api/request";
import type { ContentDocument, ContentRevisionWorkspace } from "./content-revision.api";
import type { CreativeGenerationQuota } from "./creative-generation.api";

/** A target is one position, never every reference to the same asset. */
export type ImageEditTarget =
  | { operation: "appendGallery"; role: "gallery" }
  | { operation: "replaceGallery"; role: "gallery"; mediaIndex: number; sourceAssetId: string }
  | { operation: "setCover"; role: "cover"; sourceAssetId?: string }
  | { operation: "insertInline"; role: "inline"; afterBlockIndex: number }
  | { operation: "replaceInline"; role: "inline"; nodePath: number[]; sourceAssetId: string }
  | { operation: "crop"; role: "gallery"; mediaIndex: number; sourceAssetId: string }
  | { operation: "crop"; role: "cover"; sourceAssetId: string }
  | { operation: "crop"; role: "inline"; nodePath: number[]; sourceAssetId: string };

export interface ImageEditPreparation {
  workspaceId: string;
  contentItemId: string;
  inputId: string;
  baseBodyId: string;
  baseItemVersion: string;
  baseBodyVersion: string;
  baseBodyHash: string;
  target: ImageEditTarget;
  commandId: string;
  commandStatus: string;
  confirmedTime: string | null;
  scopeHash: string;
  modelSource?: "managed" | "workspace";
  maximumQuotaUnits: string | null;
  job: { jobId: string; status: string; cancelRequested: boolean; attempts: number; maxAttempts: number; message: string } | null;
  quota: CreativeGenerationQuota | null;
  candidate: {
    candidateId: string;
    generatedAssetId: string;
    documentHash: string;
    document: ContentDocument;
    adoptedBodyId: string | null;
  } | null;
  generatedAssetId: string | null;
  errorCode: string;
  errorMessage: string;
}

export interface ImageEditIntent {
  workspaceId: string;
  contentItemId: string;
  contentBodyId: string;
  expectedItemVersion: string;
  expectedBodyVersion: string;
  expectedBodyHash: string;
  target: ImageEditTarget;
  prompt: string;
  widthPx: number;
  heightPx: number;
  useSourceAsReference: boolean;
  requestId: string;
}

/** Freeze one saved location and the configured image model; no model call. */
export function prepareContentImageEdit(payload: ImageEditIntent) {
  return apiPostJson<ImageEditPreparation>("/content/image-edit/prepare", payload);
}

/** Confirm the original quote and create at most one controlled job. */
export function startContentImageEdit(payload: { workspaceId: string; commandId: string; expectedScopeHash: string }) {
  return apiPostJson<ImageEditPreparation>("/content/image-edit/start", payload);
}

/** Inspect the original job and candidate without creating another intention. */
export function getContentImageEdit(query: { workspaceId: string; commandId: string }, signal?: AbortSignal) {
  return apiGet<ImageEditPreparation>("/content/image-edit/detail", { query, signal });
}

/** A missing observation is not proof that the original request failed. */
export function recoverContentImageEdit(query: { workspaceId: string; requestId: string }, signal?: AbortSignal) {
  return apiGet<{ observed: boolean; edit: ImageEditPreparation | null }>("/content/image-edit/recovery", { query, signal });
}

/** Apply only the reviewed candidate using the frozen base, never a refreshed CAS. */
export function adoptContentImageEdit(payload: {
  workspaceId: string;
  candidateId: string;
  expectedDocumentHash: string;
  expectedItemVersion: string;
}) {
  return apiPostJson<ContentRevisionWorkspace>("/content/image-edit/adopt", payload);
}
