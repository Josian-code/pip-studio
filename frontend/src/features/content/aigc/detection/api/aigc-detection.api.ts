import { apiPostJson } from "@/shared/api/request";
import type { RequestOptions } from "@/shared/api/request";

interface AigcDetectionApiRecord {
  [key: string]: unknown;
}

export interface AigcQualityPayload extends AigcDetectionApiRecord {
  compositeScore?: unknown | undefined;
  detectionSource?: unknown | undefined;
  distribution?: AigcDetectionApiRecord | null | undefined;
  humanizer?: AigcDetectionApiRecord | null | undefined;
  label?: unknown | undefined;
  llmDetection?: AigcLlmDetectionPayload | null | undefined;
  paragraphs?: AigcDetectionApiRecord[] | undefined;
  rewriteReport?: AigcRewriteReportPayload | null | undefined;
  scoreSource?: unknown | undefined;
  sections?: unknown[] | undefined;
}

export interface AigcLlmDetectionPayload extends AigcDetectionApiRecord {
  diagnosisSource?: unknown | undefined;
  mode?: unknown | undefined;
}

export interface AigcRewriteReportPayload extends AigcDetectionApiRecord {
  detectionMode?: unknown | undefined;
  diagnosisPipeline?:
    | ({
        mode?: unknown | undefined;
      } & AigcDetectionApiRecord)
    | undefined;
}

interface RawAigcLlmDetectionPayload extends AigcDetectionApiRecord {
  diagnosis_source?: unknown | undefined;
  mode?: unknown | undefined;
}

interface RawAigcRewriteReportPayload extends AigcDetectionApiRecord {
  detection_mode?: unknown | undefined;
  diagnosis_pipeline?: {
    mode?: unknown | undefined;
  } & AigcDetectionApiRecord;
}

interface RawAigcQualityPayload extends AigcDetectionApiRecord {
  composite_score?: unknown | undefined;
  detection_source?: unknown | undefined;
  distribution?: AigcDetectionApiRecord | null | undefined;
  humanizer?: AigcDetectionApiRecord | null | undefined;
  label?: unknown | undefined;
  llm_detection?: RawAigcLlmDetectionPayload | null | undefined;
  paragraphs?: AigcDetectionApiRecord[] | undefined;
  rewrite_report?: RawAigcRewriteReportPayload | null | undefined;
  score_source?: unknown | undefined;
  sections?: unknown[] | undefined;
}

export interface AigcArticlePayload extends AigcDetectionApiRecord {
  contentPlan?: unknown | undefined;
  id?: string | number | undefined;
  quality?: AigcQualityPayload | null | undefined;
  sourcePayload?: AigcDetectionApiRecord | null | undefined;
  status?: string | undefined;
  title?: string | undefined;
  updatedAt?: string | undefined;
}

export interface AigcQualityCheckPayload extends AigcDetectionApiRecord {
  aiTasteMode?: unknown | undefined;
  commandId?: string | number | undefined;
  detector?: string | undefined;
  forceLlm?: boolean | undefined;
  qualityProvider?: string | undefined;
  source?: string | undefined;
}

export interface AigcQualityCheckResult extends AigcDetectionApiRecord {
  ok?: boolean | undefined;
  article?: AigcArticlePayload | null | undefined;
  message?: string | undefined;
  quality?: AigcQualityPayload | null | undefined;
}

function normalizeLlmDetectionPayload(
  payload: RawAigcLlmDetectionPayload | AigcLlmDetectionPayload | null | undefined
): AigcLlmDetectionPayload | null {
  if (!payload) return null;
  const value = payload as RawAigcLlmDetectionPayload & AigcLlmDetectionPayload;
  const { diagnosis_source: _diagnosisSource, diagnosisSource, ...rest } = value;
  return {
    ...rest,
    diagnosisSource: diagnosisSource ?? value.diagnosis_source,
  };
}

function normalizeRewriteReportPayload(
  payload: RawAigcRewriteReportPayload | AigcRewriteReportPayload | null | undefined
): AigcRewriteReportPayload | null {
  if (!payload) return null;
  const value = payload as RawAigcRewriteReportPayload & AigcRewriteReportPayload;
  const {
    detection_mode: _detectionMode,
    diagnosis_pipeline: _diagnosisPipeline,
    detectionMode,
    diagnosisPipeline,
    ...rest
  } = value;
  return {
    ...rest,
    detectionMode: detectionMode ?? value.detection_mode,
    diagnosisPipeline: diagnosisPipeline ?? value.diagnosis_pipeline,
  };
}

/**
 * 归一化文章质量检测结果字段。
 * @param payload 后端或旧适配层返回的质量检测数据。
 * @returns 前端 lowerCamelCase 质量检测结果，不改变后端业务状态。
 */
export function normalizeQualityPayload(
  payload: RawAigcQualityPayload | AigcQualityPayload | null | undefined
): AigcQualityPayload | null {
  if (!payload) return null;
  const value = payload as RawAigcQualityPayload & AigcQualityPayload;
  const {
    composite_score: _compositeScore,
    detection_source: _detectionSource,
    llm_detection: _llmDetection,
    rewrite_report: _rewriteReport,
    score_source: _scoreSource,
    compositeScore,
    detectionSource,
    llmDetection,
    rewriteReport,
    scoreSource,
    ...rest
  } = value;
  return {
    ...rest,
    compositeScore: compositeScore ?? value.composite_score,
    detectionSource: detectionSource ?? value.detection_source,
    llmDetection: normalizeLlmDetectionPayload(llmDetection ?? value.llm_detection),
    rewriteReport: normalizeRewriteReportPayload(rewriteReport ?? value.rewrite_report),
    scoreSource: scoreSource ?? value.score_source,
  };
}

/**
 * 对指定文章发起 AI 痕迹和质量检测。
 * @param articleId 内容作品标识。
 * @param payload 检测输入和模式。
 * @param options 请求选项，可用于控制超时或静默策略。
 * @returns 检测结果，会触发后端内容质量处理动作。
 */
export function checkArticleQuality(
  articleId: string | number,
  payload: AigcQualityCheckPayload,
  options: RequestOptions = {}
) {
  return apiPostJson<AigcQualityCheckResult>("/content/item/qualityCheck", payload, {
    ...options,
    query: { ...options.query, contentItemId: articleId },
  });
}
