import { qualityPayloadMode } from "./qualityPayload";

type StreamQualityState = {
  qualityLabel?: unknown | undefined;
  qualitySource?: unknown | undefined;
  qualityMode?: unknown | undefined;
  compositeScore?: unknown | undefined;
  qualitySections?: unknown | undefined;
  qualityParagraphs?: unknown | undefined;
  qualityDistribution?: unknown | undefined;
  qualityHumanizer?: unknown | undefined;
  status?: unknown | undefined;
};

type QualityPayload = {
  label?: unknown | undefined;
  scoreSource?: unknown | undefined;
  detectionSource?: unknown | undefined;
  compositeScore?: unknown | undefined;
  sections?: unknown | undefined;
  paragraphs?: unknown | undefined;
  distribution?: unknown | undefined;
  humanizer?: unknown | undefined;
  llmDetection?:
    | {
        diagnosisSource?: unknown | undefined;
        mode?: unknown | undefined;
      }
    | null
    | undefined;
};

type ArticlePayload = {
  status?: unknown | undefined;
};

type StreamQualityCaptionOptions = {
  source?: unknown;
  postReduceRefreshing?: boolean | undefined;
  stale?: boolean | undefined;
  hasScore?: boolean | undefined;
  score?: unknown | undefined;
  markdown?: unknown | undefined;
  failed?: boolean | undefined;
  usesLlm?: boolean | undefined;
  humanizer?: {
    summary?: string | undefined;
  } | null;
};

interface StreamQualityDistributionLike {
  [key: string]: unknown;
}

export function applyQualityPayloadToStream(
  stream: StreamQualityState,
  quality: QualityPayload = {},
  article: ArticlePayload = {}
): void {
  stream.qualityLabel = quality.label || "";
  stream.qualitySource = quality.scoreSource || quality.detectionSource || quality.llmDetection?.diagnosisSource || "";
  stream.qualityMode = qualityPayloadMode(quality);
  stream.compositeScore = quality.compositeScore ?? null;
  stream.qualitySections = quality.sections || [];
  stream.qualityParagraphs = quality.paragraphs || [];
  stream.qualityDistribution = quality.distribution || null;
  stream.qualityHumanizer = quality.humanizer || null;
  stream.status = article.status || stream.status;
}

export function hasStoredQualityScore(value: unknown): boolean {
  if (value === null || value === undefined) return false;
  if (typeof value === "string" && !value.trim()) return false;
  return Number.isFinite(Number(value));
}

export function streamScoreTone(hasScore: boolean, scoreValue: unknown): string {
  if (!hasScore) return "default";
  const score = Number(scoreValue);
  if (score <= 24) return "excellent";
  if (score <= 32) return "good";
  return "warning";
}

export function streamQualityPercent(hasScore: boolean, scoreValue: unknown): number {
  if (!hasScore) return 0;
  const score = Number(scoreValue);
  return Math.min(100, Math.max(0, score));
}

export function streamQualityHasDistribution(
  hasScore: boolean,
  distribution: StreamQualityDistributionLike = {}
): boolean {
  if (!hasScore) return false;
  return ["human", "suspect", "ai"].some((key) => Number(distribution?.[key] || 0) > 0);
}

export function streamContentWordCount(markdown = ""): number {
  return String(markdown || "")
    .replace(/```[\s\S]*?```/g, " ")
    .replace(/`([^`]+)`/g, "$1")
    .replace(/\[([^\]]+)\]\([^)]+\)/g, "$1")
    .replace(/<[^>]+>/g, " ")
    .replace(/^#{1,6}\s*/gm, "")
    .replace(/^\s*[-*+]\s*/gm, "")
    .replace(/\s+/g, "").length;
}

export function streamQualityCaption(options: StreamQualityCaptionOptions = {}): string {
  if (options.postReduceRefreshing) {
    return "降低后的 AI 味评分正在后台刷新，改写结果已经先返回。";
  }
  if (options.stale) {
    return "正文已经改动，旧评分不再代表当前内容。点一下检测，系统会先保存当前版本，再刷新这一轮 AI 味诊断。";
  }
  const hasScore = Boolean(options.hasScore);
  const score = Number(options.score);
  const hasMarkdown = Boolean(String(options.markdown || "").trim());
  if (!hasScore) {
    if (options.failed && !hasMarkdown) return "这轮写作已经停止，所以还没有可检测的正文。";
    if (!hasMarkdown) return "先把正文准备出来。";
    return "";
  }
  if (options.source === "tencent_zhuque") return "";
  if (options.usesLlm) {
    return options.humanizer?.summary || "大模型已完成主观 AI 味识别，并生成修改指导书。";
  }
  if (score <= 24) return "这版已经比较像真人编辑写法，可以直接去微调标题和关键段落。";
  if (score <= 32) return "整体可用，但还有一点模型直出的痕迹，建议再润一轮开头和转折。";
  return "这一版 AI 味偏重，建议补更多真实判断、案例和个性表达。";
}

export function streamScoreKicker(hasScore: boolean, usesLlm: boolean, source?: unknown): string {
  if (!hasScore) return "";
  if (source === "tencent_zhuque") return "腾讯朱雀 · AI 生成置信度";
  if (usesLlm) return "大模型主观识别结果";
  return "这份评分主要帮你快速定位“哪里像模型直出”";
}
