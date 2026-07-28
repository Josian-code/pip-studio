import { qualityPayloadMode, type QualityPayload } from "./qualityPayload";

type ContentItemId = string | number | null;

type StreamGenerationRecord = {
  [key: string]: unknown;
};

type StreamGenerationEvent = StreamGenerationRecord & {
  _typedFinalReady?: boolean | undefined;
  articleId?: ContentItemId | undefined;
  article_id?: ContentItemId | undefined;
  contentItemId?: ContentItemId | undefined;
  content_item_id?: ContentItemId | undefined;
  compositeScore?: unknown | undefined;
  composite_score?: unknown | undefined;
  content?: unknown | undefined;
  contentFormat?: string | undefined;
  content_format?: string | undefined;
  contentPlan?: unknown | undefined;
  content_plan?: unknown | undefined;
  delta?: unknown | undefined;
  inlineImages?: unknown | undefined;
  inline_images?: unknown | undefined;
  message?: string | undefined;
  qualityDistribution?: unknown | undefined;
  quality_distribution?: unknown | undefined;
  qualityHumanizer?: unknown | undefined;
  quality_humanizer?: unknown | undefined;
  qualityLabel?: string | undefined;
  quality_label?: string | undefined;
  qualityParagraphs?: unknown | undefined;
  quality_paragraphs?: unknown | undefined;
  qualitySections?: unknown | undefined;
  quality_sections?: unknown | undefined;
  stage?: string | undefined;
  status?: string | undefined;
  taskId?: unknown | undefined;
  task_id?: unknown | undefined;
  title?: string | undefined;
  type?: string | undefined;
};

export type NormalizedStreamGenerationEvent = StreamGenerationRecord & {
  _typedFinalReady?: boolean | undefined;
  articleId?: ContentItemId | undefined;
  contentItemId?: ContentItemId | undefined;
  compositeScore?: unknown | undefined;
  content?: unknown | undefined;
  contentFormat?: string | undefined;
  contentPlan?: unknown | undefined;
  delta?: unknown | undefined;
  inlineImages?: unknown | undefined;
  message?: string | undefined;
  qualityDistribution?: unknown | undefined;
  qualityHumanizer?: unknown | undefined;
  qualityLabel?: string | undefined;
  qualityParagraphs?: unknown | undefined;
  qualitySections?: unknown | undefined;
  stage?: string | undefined;
  status?: string | undefined;
  taskId?: unknown | undefined;
  title?: string | undefined;
  type?: string | undefined;
};

type StreamTaskSnapshotOutput = StreamGenerationRecord & {
  article_id?: unknown | undefined;
  content_item_id?: unknown | undefined;
  composite_score?: unknown | undefined;
  content_format?: unknown | undefined;
  content_plan?: unknown | undefined;
  inlineImages?: unknown | undefined;
  inline_images?: unknown | undefined;
  partialContent?: unknown | undefined;
  partial_content?: unknown | undefined;
  quality_distribution?: unknown | undefined;
  quality_humanizer?: unknown | undefined;
  quality_label?: unknown | undefined;
  quality_paragraphs?: unknown | undefined;
  quality_sections?: unknown | undefined;
  stage?: unknown | undefined;
};

type StreamTaskSnapshotArticleQuality = StreamGenerationRecord & {
  compositeScore?: unknown | undefined;
  composite_score?: unknown | undefined;
  detectionSource?: unknown | undefined;
  detection_source?: unknown | undefined;
  distribution?: unknown | undefined;
  humanizer?: unknown | undefined;
  label?: unknown | undefined;
  llmDetection?: QualityPayload["llmDetection"] | null | undefined;
  llm_detection?: StreamGenerationRecord | null | undefined;
  paragraphs?: unknown | undefined;
  rewriteReport?: QualityPayload["rewriteReport"] | undefined;
  scoreSource?: unknown | undefined;
  score_source?: unknown | undefined;
  sections?: unknown | undefined;
};

type StreamTaskSnapshotArticle = StreamGenerationRecord & {
  content_plan?: unknown | undefined;
  html_content?: unknown | undefined;
  id?: unknown | undefined;
  markdown_content?: unknown | undefined;
  quality?: StreamTaskSnapshotArticleQuality | null | undefined;
  source_payload?: StreamGenerationRecord | null | undefined;
  title?: unknown | undefined;
};

type StreamTaskSnapshotTask = StreamGenerationRecord & {
  article_id?: unknown | undefined;
  content_item_id?: unknown | undefined;
  id?: unknown | undefined;
  message?: unknown | undefined;
  output?: StreamTaskSnapshotOutput | null | undefined;
  status?: unknown | undefined;
};

export type StreamTaskSnapshotPayload = StreamGenerationRecord & {
  article?: StreamTaskSnapshotArticle | null | undefined;
  output?: StreamTaskSnapshotOutput | null | undefined;
  task?: StreamTaskSnapshotTask | null | undefined;
};

type NormalizedStreamTaskSnapshotSourcePayload = {
  contentFormat?: string | undefined;
  contentPlan?: unknown | undefined;
};

type NormalizedStreamTaskSnapshotLlmDetection = {
  diagnosisSource?: string | undefined;
};

type NormalizedStreamTaskSnapshotQuality = {
  compositeScore?: unknown | undefined;
  detectionSource?: string | undefined;
  distribution?: unknown | undefined;
  humanizer?: unknown | undefined;
  label?: string | undefined;
  llmDetection?: NormalizedStreamTaskSnapshotLlmDetection | null | undefined;
  mode?: string | undefined;
  paragraphs?: unknown | undefined;
  scoreSource?: string | undefined;
  sections?: unknown | undefined;
};

export type NormalizedStreamTaskSnapshotOutput = {
  articleId?: ContentItemId | undefined;
  contentItemId?: ContentItemId | undefined;
  compositeScore?: unknown | undefined;
  contentFormat?: string | undefined;
  contentPlan?: unknown | undefined;
  inlineImages?: unknown | undefined;
  partialContent?: unknown | undefined;
  qualityDistribution?: unknown | undefined;
  qualityHumanizer?: unknown | undefined;
  qualityLabel?: string | undefined;
  qualityParagraphs?: unknown | undefined;
  qualitySections?: unknown | undefined;
  stage?: string | undefined;
};

export type NormalizedStreamTaskSnapshotArticle = {
  contentPlan?: unknown | undefined;
  htmlContent?: unknown | undefined;
  id?: unknown | undefined;
  markdownContent?: unknown | undefined;
  quality?: NormalizedStreamTaskSnapshotQuality | null | undefined;
  sourcePayload?: NormalizedStreamTaskSnapshotSourcePayload | null | undefined;
  title?: unknown | undefined;
};

export type NormalizedStreamTaskSnapshotTask = {
  articleId?: ContentItemId | undefined;
  contentItemId?: ContentItemId | undefined;
  id?: unknown | undefined;
  message?: unknown | undefined;
  output?: NormalizedStreamTaskSnapshotOutput | null | undefined;
  status?: unknown | undefined;
};

export type NormalizedStreamTaskSnapshot = {
  article: NormalizedStreamTaskSnapshotArticle | null;
  output: NormalizedStreamTaskSnapshotOutput;
  task: NormalizedStreamTaskSnapshotTask;
};

function streamContentItemId(value: unknown): ContentItemId {
  return typeof value === "string" || typeof value === "number" ? value : null;
}

function optionalString(value: unknown): string | undefined {
  if (value === undefined || value === null) return undefined;
  return String(value);
}

function normalizeStreamTaskSnapshotSourcePayload(
  payload: StreamGenerationRecord | null | undefined
): NormalizedStreamTaskSnapshotSourcePayload {
  const source = payload || {};
  return {
    contentFormat: optionalString(source["contentFormat"] ?? source["content_format"]),
    contentPlan: source["contentPlan"] ?? source["content_plan"],
  };
}

function normalizeStreamTaskSnapshotLlmDetection(
  payload: StreamGenerationRecord | null | undefined
): NormalizedStreamTaskSnapshotLlmDetection {
  const detection = payload || {};
  return {
    diagnosisSource: optionalString(detection["diagnosisSource"] ?? detection["diagnosis_source"]),
  };
}

function normalizeStreamTaskSnapshotQuality(
  payload: StreamTaskSnapshotArticleQuality | null | undefined
): NormalizedStreamTaskSnapshotQuality {
  const quality = payload || {};
  const qualityModePayload: QualityPayload = {
    llmDetection: (quality.llmDetection || quality.llm_detection || undefined) as QualityPayload["llmDetection"],
    rewriteReport: quality.rewriteReport,
  };
  return {
    compositeScore: quality.compositeScore ?? quality.composite_score,
    detectionSource: optionalString(quality.detectionSource ?? quality.detection_source),
    distribution: quality.distribution,
    humanizer: quality.humanizer,
    label: optionalString(quality.label),
    llmDetection: normalizeStreamTaskSnapshotLlmDetection(quality.llm_detection || null),
    mode: qualityPayloadMode(qualityModePayload),
    paragraphs: quality.paragraphs,
    scoreSource: optionalString(quality.scoreSource ?? quality.score_source),
    sections: quality.sections,
  };
}

function normalizeStreamTaskSnapshotOutput(
  payload: StreamTaskSnapshotOutput | null | undefined
): NormalizedStreamTaskSnapshotOutput {
  const output = payload || {};
  const contentItemId = streamContentItemId(
    output["contentItemId"] ?? output.content_item_id ?? output["articleId"] ?? output.article_id ?? null
  );
  return {
    articleId: contentItemId,
    contentItemId,
    compositeScore: output["compositeScore"] ?? output.composite_score,
    contentFormat: optionalString(output["contentFormat"] ?? output.content_format),
    contentPlan: output["contentPlan"] ?? output.content_plan,
    inlineImages: output.inlineImages ?? output.inline_images,
    partialContent: output.partialContent ?? output.partial_content,
    qualityDistribution: output["qualityDistribution"] ?? output.quality_distribution,
    qualityHumanizer: output["qualityHumanizer"] ?? output.quality_humanizer,
    qualityLabel: optionalString(output["qualityLabel"] ?? output.quality_label),
    qualityParagraphs: output["qualityParagraphs"] ?? output.quality_paragraphs,
    qualitySections: output["qualitySections"] ?? output.quality_sections,
    stage: optionalString(output.stage),
  };
}

function normalizeStreamTaskSnapshotArticle(
  payload: StreamTaskSnapshotArticle | null | undefined
): NormalizedStreamTaskSnapshotArticle {
  const article = payload || {};
  return {
    contentPlan: article["contentPlan"] ?? article.content_plan,
    htmlContent: article["htmlContent"] ?? article.html_content,
    id: article.id,
    markdownContent: article["markdownContent"] ?? article.markdown_content,
    quality: normalizeStreamTaskSnapshotQuality((article.quality || null) as StreamTaskSnapshotArticleQuality | null),
    sourcePayload: normalizeStreamTaskSnapshotSourcePayload(
      (article.source_payload || null) as StreamGenerationRecord | null
    ),
    title: article.title,
  };
}

function normalizeStreamTaskSnapshotTask(
  payload: StreamTaskSnapshotTask | null | undefined
): NormalizedStreamTaskSnapshotTask {
  const task = payload || {};
  const contentItemId = streamContentItemId(
    task["contentItemId"] ?? task.content_item_id ?? task["articleId"] ?? task.article_id ?? null
  );
  return {
    articleId: contentItemId,
    contentItemId,
    id: task.id,
    message: task.message,
    output: normalizeStreamTaskSnapshotOutput((task.output || null) as StreamTaskSnapshotOutput | null),
    status: task.status,
  };
}

export function normalizeStreamTaskSnapshot(payload: StreamTaskSnapshotPayload): NormalizedStreamTaskSnapshot {
  const task = normalizeStreamTaskSnapshotTask((payload.task || payload || {}) as StreamTaskSnapshotTask);
  return {
    article: payload.article ? normalizeStreamTaskSnapshotArticle(payload.article) : null,
    output: task.output || normalizeStreamTaskSnapshotOutput(payload.output || null),
    task,
  };
}

export function normalizeStreamGenerationEvent(rawEvent: unknown): NormalizedStreamGenerationEvent | null {
  if (!rawEvent || typeof rawEvent !== "object") return null;
  const event = rawEvent as StreamGenerationEvent;
  const {
    article_id: _articleId,
    content_item_id: _contentItemId,
    composite_score: _compositeScore,
    content_format: _contentFormat,
    content_plan: _contentPlan,
    inline_images: _inlineImages,
    quality_distribution: _qualityDistribution,
    quality_humanizer: _qualityHumanizer,
    quality_label: _qualityLabel,
    quality_paragraphs: _qualityParagraphs,
    quality_sections: _qualitySections,
    task_id: _taskId,
    articleId,
    contentItemId,
    compositeScore,
    content,
    contentFormat,
    contentPlan,
    delta,
    inlineImages,
    message,
    qualityDistribution,
    qualityHumanizer,
    qualityLabel,
    qualityParagraphs,
    qualitySections,
    stage,
    status,
    taskId,
    title,
    type,
    _typedFinalReady,
    ...rest
  } = event;
  const normalizedContentItemId = streamContentItemId(
    contentItemId ?? event.content_item_id ?? articleId ?? event.article_id ?? null
  );
  return {
    ...rest,
    _typedFinalReady,
    articleId: normalizedContentItemId,
    contentItemId: normalizedContentItemId,
    compositeScore: compositeScore ?? event.composite_score,
    content,
    contentFormat: optionalString(contentFormat ?? event.content_format),
    contentPlan: contentPlan ?? event.content_plan,
    delta,
    inlineImages: inlineImages ?? event.inline_images,
    message: optionalString(message),
    qualityDistribution: qualityDistribution ?? event.quality_distribution,
    qualityHumanizer: qualityHumanizer ?? event.quality_humanizer,
    qualityLabel: optionalString(qualityLabel ?? event.quality_label),
    qualityParagraphs: qualityParagraphs ?? event.quality_paragraphs,
    qualitySections: qualitySections ?? event.quality_sections,
    stage: optionalString(stage),
    status: optionalString(status),
    taskId: taskId ?? event.task_id,
    title: optionalString(title),
    type: optionalString(type),
  };
}
