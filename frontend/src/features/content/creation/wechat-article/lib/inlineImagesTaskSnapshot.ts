import { normalizeTaskOutput } from "@/features/execution/task";

export interface InlineImagesInfo {
  failed?: number | string | undefined;
  generated?: number | string | undefined;
  htmlContent?: string | undefined;
  message?: string | undefined;
  planned?: number | string | undefined;
  status?: string | undefined;
  taskId?: string | number | undefined;
  [key: string]: unknown;
}

interface RuntimeRecord {
  [key: string]: unknown;
}

export interface InlineImagesTaskOutput {
  inlineImages: InlineImagesInfo | null;
  partialContent: string;
}

function isRecord(value: unknown): value is RuntimeRecord {
  return Boolean(value && typeof value === "object" && !Array.isArray(value));
}

export function normalizeInlineImagesInfo(info: unknown): InlineImagesInfo | null {
  if (!isRecord(info)) return null;
  const normalizedOutput = normalizeTaskOutput({ inlineImages: info });
  return isRecord(normalizedOutput["inlineImages"]) ? (normalizedOutput["inlineImages"] as InlineImagesInfo) : null;
}

export function normalizeInlineImagesTaskOutput(output: unknown): InlineImagesTaskOutput {
  const normalizedOutput = normalizeTaskOutput(output);
  return {
    inlineImages: normalizeInlineImagesInfo(normalizedOutput["inlineImages"]),
    partialContent: String(normalizedOutput.partialContent || ""),
  };
}

export function inlineImageArticleHtmlContent(article: unknown): string {
  const normalizedOutput = normalizeTaskOutput({ article });
  const normalizedArticle = normalizedOutput["article"];
  return isRecord(normalizedArticle) ? String(normalizedArticle["htmlContent"] || "") : "";
}

export function inlineImagesStillPending(info: InlineImagesInfo | null | undefined) {
  if (!info || typeof info !== "object") return false;
  const status = String(info.status || "").toLowerCase();
  if (["queued", "generating", "running"].includes(status)) return true;
  if (["completed", "partial_failed", "failed", "skipped", "canceled"].includes(status)) return false;
  const planned = Number(info.planned || 0);
  const done = Number(info.generated || 0) + Number(info.failed || 0);
  return planned > 0 && done < planned;
}
