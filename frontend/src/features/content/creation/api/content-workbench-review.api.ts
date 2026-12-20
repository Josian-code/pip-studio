import type { ContentDocument } from "./content-revision.api";
import { apiGet, apiPostJson } from "@/shared/api/request";

export interface WorkbenchReviewRequest {
  workspaceId: string;
  contentItemId: string;
  contentBodyId: string;
  expectedItemVersion: string;
  expectedBodyVersion: string;
  expectedBodyHash: string;
  requestId: string;
  confirmedQuote?: string;
  operation: "quality" | "humanize";
  aiTasteMode: "fast" | "deep";
  reduceAiTier?: "light" | "standard" | "deep";
}

export interface WorkbenchReview {
  workspaceId: string;
  commandId: string;
  jobId: string;
  status: "queued" | "running" | "completed" | "failed" | "canceled";
  operation: "quality" | "humanize";
  contentItemId: string;
  contentBodyId: string;
  itemVersion: string;
  bodyVersion: string;
  bodyHash: string;
  aiTasteMode: "fast" | "deep";
  reduceAiTier: "light" | "standard" | "deep";
  quality: Record<string, unknown> | null;
  document: ContentDocument | null;
  candidateBodyId: string | null;
  candidateBodyHash: string | null;
  errorMessage: string | null;
}

export function quoteWorkbenchReview(payload: WorkbenchReviewRequest, signal?: AbortSignal) {
  return apiPostJson<{ hash: string | null; model: string; maximumUnits: string; maximumCalls: number }>(
    "/content/workbench/review/quote", payload, { signal }
  );
}

export function startWorkbenchReview(payload: WorkbenchReviewRequest) {
  return apiPostJson<WorkbenchReview>("/content/workbench/review/start", payload);
}

/** 未观察到原请求明确返回 null；调用方不能用新键自动重发未知的模型调用。 */
export function getWorkbenchReview(params: { workspaceId: string; commandId?: string; requestId?: string }, signal?: AbortSignal) {
  return apiGet<WorkbenchReview | null>("/content/workbench/review/detail", { query: params, signal });
}
