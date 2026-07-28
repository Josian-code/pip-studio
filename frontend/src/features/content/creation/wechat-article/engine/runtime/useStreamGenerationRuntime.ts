import { getTask, type TaskId } from "@/features/execution/task";
import { delay } from "@/shared/lib/timing";

import { STREAM_GENERATION_STAGE } from "../../config";
import { extractContentTitle, separateLeadingTitleFromContent } from "../../lib/contentTitle";
import { containsStreamPlaceholderMarker } from "../../lib/streamContent";
import {
  normalizeStreamGenerationEvent,
  normalizeStreamTaskSnapshot,
  type StreamTaskSnapshotPayload,
} from "../../lib/streamGenerationProtocol";
import { useStreamContentApplication } from "./useStreamContentApplication";
import type { StreamTypingCompleteEvent } from "./useStreamTypingQueue";
import type { StreamContentApplicationForm } from "./useStreamContentApplication";

type ArticleId = string | number | null;
type StreamInlineImagesPollingOptions = Record<string, unknown> & {
  articleId?: ArticleId | undefined;
};
type StreamGenerationState = {
  [key: string]: unknown;
  active?: boolean | undefined;
  articleId?: ArticleId | undefined;
  articleTitle?: string | undefined;
  completed?: boolean | undefined;
  compositeScore?: unknown | undefined;
  contentFormat?: string | undefined;
  contentPlan?: unknown | undefined;
  failed?: boolean | undefined;
  firstTextReceived?: boolean | undefined;
  inlineImages?: unknown | undefined;
  markdown: string;
  message?: string | undefined;
  persistedContentFormat?: string | undefined;
  persistedMarkdown?: string | undefined;
  persistedTitle?: string | undefined;
  previewLoading?: boolean | undefined;
  qualityDistribution?: unknown | undefined;
  qualityHumanizer?: unknown | undefined;
  qualityLabel?: string | undefined;
  qualityMode?: string | undefined;
  qualityParagraphs?: unknown | undefined;
  qualitySections?: unknown | undefined;
  qualitySource?: string | undefined;
  rawContent?: string | undefined;
  stage?: string | undefined;
  status?: string | undefined;
  taskId?: unknown | undefined;
};
const FORCE_BACKEND_REPLACE_STAGES: Set<string> = new Set([
  STREAM_GENERATION_STAGE.generateDraft,
  STREAM_GENERATION_STAGE.postDraftReduceAi,
  STREAM_GENERATION_STAGE.saveArticle,
  STREAM_GENERATION_STAGE.inlineImages,
]);

export type StreamGenerationEventsOptions = {
  form?: StreamContentApplicationForm | undefined;
  freezeCompletedPreviewRefresh?: (() => void) | undefined;
  isPreviewDirty?: (() => boolean) | undefined;
  normalizeHtmlSource?: ((html: string, title: string) => string) | undefined;
  renderStreamingHtmlFragment?: ((html: string) => void) | undefined;
  schedulePreviewRefresh?: (options?: { delayMs?: number; force?: boolean }) => void | undefined;
  setShouldAutoScroll?: ((value: boolean) => void) | undefined;
  startInlineImagesPolling?: ((inlineImages: unknown, options?: StreamInlineImagesPollingOptions) => void) | undefined;
  stream?: StreamGenerationState | undefined;
  syncArticleRoute?: ((articleId: number) => Promise<unknown> | unknown) | undefined;
  updateInlineImagesState?: ((inlineImages: unknown) => void) | undefined;
};
type ReconcileStreamOptions = {
  attempts?: number | undefined;
  intervalMs?: number | undefined;
};

function normalizeTaskId(value: unknown): TaskId | null {
  if (!value) return null;
  return typeof value === "string" || typeof value === "number" ? value : String(value);
}

function normalizeArticleId(value: unknown): ArticleId {
  return typeof value === "string" || typeof value === "number" ? value : null;
}

export { useGeneratedArticlePreviewRefresh, useStreamPreviewRefresh } from "./useStreamPreviewRefresh";
export { useStreamTypingQueue } from "./useStreamTypingQueue";
export { useStreamContentApplication } from "./useStreamContentApplication";

export function useStreamGenerationEvents(options: StreamGenerationEventsOptions = {}) {
  const {
    stream = { markdown: "" },
    form,
    normalizeHtmlSource = (html: string) => html,
    renderStreamingHtmlFragment = () => {},
    setShouldAutoScroll = () => {},
    schedulePreviewRefresh = () => {},
    freezeCompletedPreviewRefresh = () => {},
    isPreviewDirty = () => false,
    updateInlineImagesState = () => {},
    startInlineImagesPolling = () => {},
    syncArticleRoute,
  } = options;

  const {
    applyFinalStreamContent,
    applyStreamArticleId,
    normalizedIncomingStreamBody,
    shouldApplyFinalStreamContent,
    streamTyping,
  } = useStreamContentApplication({
    stream,
    form,
    normalizeHtmlSource,
    renderStreamingHtmlFragment,
    setShouldAutoScroll,
    syncArticleRoute,
    handleStreamEvent: (event: StreamTypingCompleteEvent) => handleStreamEvent(event),
  });

  function applyTaskSnapshot(payload: StreamTaskSnapshotPayload) {
    const { task, output, article } = normalizeStreamTaskSnapshot(payload);
    const articleSourcePayload = article?.sourcePayload || {};
    const articleQuality = article?.quality || {};
    const articleLlmDetection = articleQuality.llmDetection || {};
    const nextFormat = String(
      articleSourcePayload.contentFormat || output.contentFormat || stream.contentFormat || "markdown"
    );
    const articleSource =
      article && nextFormat === "html"
        ? normalizeHtmlSource(String(article.htmlContent || ""), String(article.title || ""))
        : article && nextFormat !== "html"
          ? String(article.markdownContent || "")
          : "";
    const nextMarkdown = String(articleSource || output.partialContent || "");
    const hasSnapshotTextChanged = nextMarkdown && nextMarkdown !== stream.markdown;
    const snapshotAllowsFullReplace =
      task.status === "completed" || task.status === "failed" || task.status === "canceled";
    const canApplySnapshotText =
      !nextMarkdown ||
      !stream.markdown.trim() ||
      (hasSnapshotTextChanged &&
        !snapshotAllowsFullReplace &&
        stream.active &&
        nextMarkdown.length >= stream.markdown.length);
    const nextArticleId = normalizeArticleId(article?.id || output.articleId || task.articleId || null);
    const nextTitle =
      String(article?.title || "") ||
      extractContentTitle(nextMarkdown, nextFormat, stream.articleTitle || stream.persistedTitle || "");

    if (task.id) stream.taskId = task.id;
    if (task.status) stream.status = String(task.status);
    if (task.message) stream.message = String(task.message);
    if (output.stage) stream.stage = String(output.stage);
    stream.contentFormat = nextFormat;
    if (nextArticleId) applyStreamArticleId(nextArticleId);
    if (nextTitle) stream.articleTitle = nextTitle;
    if (nextMarkdown && hasSnapshotTextChanged && canApplySnapshotText) {
      streamTyping.queueContent(nextMarkdown, nextFormat);
      if (!containsStreamPlaceholderMarker(nextMarkdown)) {
        stream.firstTextReceived = true;
      }
    }

    const nextContentPlan = output.contentPlan || article?.contentPlan || articleSourcePayload.contentPlan || null;
    if (nextContentPlan) {
      stream.contentPlan = nextContentPlan;
    }
    updateInlineImagesState(output.inlineImages || null);
    stream.qualityLabel = String(output.qualityLabel || articleQuality.label || "");
    stream.qualitySource = String(
      articleQuality.scoreSource || articleQuality.detectionSource || articleLlmDetection.diagnosisSource || ""
    );
    stream.qualityMode = articleQuality.mode || "";
    stream.compositeScore =
      output.compositeScore !== undefined && output.compositeScore !== null
        ? output.compositeScore
        : (articleQuality.compositeScore ?? null);
    stream.qualitySections = output.qualitySections || articleQuality.sections || [];
    stream.qualityParagraphs = output.qualityParagraphs || articleQuality.paragraphs || [];
    stream.qualityDistribution = output.qualityDistribution || articleQuality.distribution || null;
    stream.qualityHumanizer = output.qualityHumanizer || articleQuality.humanizer || null;

    if (article) {
      const normalizedDraft =
        nextFormat === "html"
          ? {
              title: String(article.title || nextTitle || ""),
              body: normalizeHtmlSource(articleSource || nextMarkdown, String(article.title || nextTitle || "")),
            }
          : separateLeadingTitleFromContent(
              articleSource || nextMarkdown,
              nextFormat,
              String(article.title || nextTitle || "")
            );
      stream.persistedMarkdown = normalizedDraft.body || stream.persistedMarkdown;
      stream.persistedTitle = String(article.title || nextTitle || stream.persistedTitle || "");
      stream.persistedContentFormat = nextFormat;
    }

    if (task.status === "completed") {
      if (streamTyping.hasBuffered()) {
        streamTyping.setPendingComplete({
          type: "complete",
          status: "completed",
          message: String(task.message || "草稿已生成"),
          articleId: nextArticleId,
          title: String(nextTitle || ""),
          contentFormat: nextFormat,
          content: nextMarkdown,
          qualityLabel: String(output.qualityLabel || articleQuality.label || ""),
          compositeScore:
            output.compositeScore !== undefined && output.compositeScore !== null
              ? output.compositeScore
              : (articleQuality.compositeScore ?? null),
          qualitySections: output.qualitySections || articleQuality.sections || [],
          qualityParagraphs: output.qualityParagraphs || articleQuality.paragraphs || [],
          qualityDistribution: output.qualityDistribution || articleQuality.distribution || {},
          qualityHumanizer: output.qualityHumanizer || articleQuality.humanizer || {},
          contentPlan: nextContentPlan || {},
        });
        if (streamTyping.resolvePendingCompleteWhenIdle()) {
          return stream.status || "completed";
        }
        stream.message = "正在输出最终正文。";
        stream.stage = stream.stage || STREAM_GENERATION_STAGE.postDraftReduceAi;
        return "running";
      }
      stream.active = false;
      let appliedSnapshotBody = "";
      if (nextMarkdown && hasSnapshotTextChanged) {
        appliedSnapshotBody = applyFinalStreamContent(nextMarkdown, nextFormat, { force: true });
        if (!containsStreamPlaceholderMarker(nextMarkdown)) {
          stream.firstTextReceived = true;
        }
      }
      freezeCompletedPreviewRefresh();
      stream.previewLoading = false;
      stream.completed = true;
      stream.failed = false;
      stream.stage = "completed";
      stream.status = "completed";
      stream.message = String(task.message || "草稿已生成");
      if (!stream.persistedMarkdown && (appliedSnapshotBody || stream.markdown.trim())) {
        stream.persistedMarkdown = appliedSnapshotBody || stream.markdown;
      }
      if (!stream.persistedTitle) {
        stream.persistedTitle =
          nextTitle || stream.articleTitle || extractContentTitle(stream.markdown, stream.contentFormat, "未命名标题");
      }
      if (stream.markdown.trim()) {
        stream.firstTextReceived = true;
      }
      if (stream.markdown.trim()) {
        schedulePreviewRefresh({ force: true, delayMs: isPreviewDirty() ? 120 : 260 });
      }
      return "completed";
    }

    if (task.status === "failed" || task.status === "canceled") {
      stream.active = false;
      stream.completed = false;
      stream.failed = true;
      stream.stage = String(task.status);
      stream.status = String(task.status);
      stream.message = String(task.message || "生成已停止");
      if (stream.markdown.trim()) {
        schedulePreviewRefresh();
      }
      return String(task.status);
    }

    return String(task.status || "running");
  }

  async function reconcileStreamState(options: ReconcileStreamOptions = {}) {
    const { attempts = 10, intervalMs = 400 } = options;
    const taskId = normalizeTaskId(stream.taskId);
    if (!taskId) return false;

    let lastState = "";
    for (let attempt = 0; attempt < attempts; attempt += 1) {
      try {
        const payload = (await getTask(taskId)) as StreamTaskSnapshotPayload;
        lastState = applyTaskSnapshot(payload);
        if (lastState === "completed" || lastState === "failed" || lastState === "canceled") {
          return true;
        }
      } catch {
        break;
      }
      if (attempt < attempts - 1) {
        await delay(intervalMs);
      }
    }

    if (lastState === "running" || lastState === "queued") {
      stream.active = false;
      stream.completed = false;
      stream.failed = true;
      stream.status = "failed";
      stream.stage = "failed";
      stream.message = "前台接收状态中断了，后台任务可能还在继续。可以打开“看后台任务”确认。";
      return false;
    }

    return false;
  }

  function handleStreamEvent(rawEvent: StreamTypingCompleteEvent | Record<string, unknown> | null | undefined) {
    const event = normalizeStreamGenerationEvent(rawEvent);
    if (!event) return;
    if (event.taskId) stream.taskId = event.taskId;
    if (event.contentFormat) {
      stream.contentFormat = event.contentFormat;
    }
    if (event.type === "accepted" || event.type === "status") {
      if (event.articleId) {
        applyStreamArticleId(event.articleId);
      }
      updateInlineImagesState(event.inlineImages || null);
      if (event.contentPlan) {
        stream.contentPlan = event.contentPlan;
      }
      if (event.status === "completed") {
        stream.stage = event.stage || stream.stage;
        stream.message = event.message || stream.message;
        return;
      }
      stream.status = event.status || stream.status;
      stream.message = event.message || stream.message;
      if (event.status === "failed" || event.status === "canceled") {
        stream.active = false;
        stream.completed = false;
        stream.failed = true;
        stream.stage = event.status;
        if (stream.markdown.trim()) {
          schedulePreviewRefresh();
        }
        return;
      }
      stream.stage = event.stage || stream.stage;
      return;
    }
    if (event.type === "delta") {
      const nextFormat = event.contentFormat || stream.contentFormat || "markdown";
      if (event.content && stream.rawContent && !String(event.content).startsWith(stream.rawContent)) {
        streamTyping.queueContent(event.content || "", nextFormat, { restart: true });
      } else if (event.content && containsStreamPlaceholderMarker(stream.rawContent)) {
        streamTyping.flushContent("", nextFormat);
        streamTyping.queueDelta(event.delta || "", nextFormat);
      } else {
        streamTyping.queueDelta(event.delta || "", nextFormat);
      }
      if (String(event.delta || "").trim()) {
        stream.firstTextReceived = true;
      }
      return;
    }
    if (event.type === "replace") {
      const nextContent = String(event.content || "");
      const nextFormat = event.contentFormat || stream.contentFormat || "markdown";
      if (!nextContent.trim() && stream.markdown.trim()) {
        return;
      }
      if (nextContent === String(stream.rawContent || "")) {
        return;
      }
      if (event.stage === STREAM_GENERATION_STAGE.inlineImages) {
        streamTyping.clearPendingComplete();
        streamTyping.flushContent(nextContent, nextFormat);
        stream.firstTextReceived = true;
        return;
      }
      const replacingPlaceholder = containsStreamPlaceholderMarker(stream.rawContent || stream.markdown);
      const forceBackendReplace = stream.active || FORCE_BACKEND_REPLACE_STAGES.has(String(event.stage || ""));
      if (
        !replacingPlaceholder &&
        stream.firstTextReceived &&
        !forceBackendReplace &&
        !shouldApplyFinalStreamContent(nextContent, nextFormat)
      ) {
        return;
      }
      streamTyping.queueContent(nextContent, nextFormat, {
        restart: !String(nextContent).startsWith(stream.rawContent || ""),
      });
      if (nextContent.trim() && !containsStreamPlaceholderMarker(nextContent)) {
        stream.firstTextReceived = true;
      }
      return;
    }
    if (event.type === "complete") {
      if (streamTyping.hasBuffered()) {
        streamTyping.setPendingComplete(event);
        stream.message = "正在输出最终正文。";
        stream.stage = stream.stage || STREAM_GENERATION_STAGE.postDraftReduceAi;
        return;
      }
      const finalContent = String(event.content || "");
      const nextFormat = event.contentFormat || stream.contentFormat || "markdown";
      const finalBody = finalContent.trim() ? normalizedIncomingStreamBody(finalContent, nextFormat).trim() : "";
      const currentBody = String(stream.markdown || "").trim();
      const hasVisibleStreamBody = Boolean(currentBody || String(stream.rawContent || "").trim());
      if (!event._typedFinalReady && finalBody && !hasVisibleStreamBody) {
        streamTyping.setPendingComplete({ ...event, content: "", _typedFinalReady: true });
        stream.message = "正在输出最终正文。";
        stream.stage = stream.stage || STREAM_GENERATION_STAGE.postDraftReduceAi;
        streamTyping.queueContent(finalBody, nextFormat, { restart: true });
        streamTyping.resolvePendingCompleteWhenIdle();
        return;
      }
      if (finalBody && finalBody !== currentBody) {
        streamTyping.flushContent(finalBody, nextFormat);
      }
      stream.active = false;
      streamTyping.flushPending();
      const appliedFinalBody = finalBody || stream.markdown || "";
      freezeCompletedPreviewRefresh();
      stream.previewLoading = false;
      stream.completed = true;
      stream.failed = false;
      stream.status = event.status || "completed";
      stream.stage = "completed";
      stream.message = event.message || "草稿已生成";
      const completedArticleId = event.articleId || stream.articleId || null;
      if (completedArticleId) {
        applyStreamArticleId(completedArticleId);
      } else {
        stream.articleId = null;
      }
      stream.articleTitle = event.title || "";
      stream.contentFormat = nextFormat;
      stream.qualityLabel = event.qualityLabel || "";
      stream.qualitySource = "";
      stream.qualityMode = "";
      stream.compositeScore = event.compositeScore ?? null;
      stream.qualitySections = event.qualitySections || [];
      stream.qualityParagraphs = event.qualityParagraphs || [];
      stream.qualityDistribution = event.qualityDistribution || null;
      stream.qualityHumanizer = event.qualityHumanizer || null;
      stream.contentPlan = event.contentPlan || stream.contentPlan;
      updateInlineImagesState(event.inlineImages || null);
      startInlineImagesPolling(stream.inlineImages, { articleId: event.articleId || stream.articleId });
      stream.persistedMarkdown = appliedFinalBody || stream.markdown || "";
      stream.persistedTitle =
        event.title || stream.articleTitle || extractContentTitle(stream.markdown, stream.contentFormat, "未命名标题");
      stream.persistedContentFormat = stream.contentFormat;
      if (stream.markdown.trim()) {
        stream.firstTextReceived = true;
      }
      if (stream.markdown.trim()) {
        schedulePreviewRefresh({
          force: true,
          delayMs: streamTyping.hasQueuedText() ? 900 : isPreviewDirty() ? 120 : 260,
        });
      }
      return;
    }
    if (event.type === "error") {
      stream.active = false;
      stream.completed = false;
      stream.failed = true;
      stream.status = event.status || "failed";
      stream.stage = event.status || "failed";
      stream.message = event.message || "生成失败";
      if (stream.markdown.trim()) {
        schedulePreviewRefresh();
      }
    }
  }

  return {
    handleStreamEvent,
    reconcileStreamState,
    resetStreamTyping: (format: unknown) => streamTyping.reset(typeof format === "string" ? format : undefined),
    waitForStreamTypingToFinish: (timeoutMs: unknown) =>
      streamTyping.waitForFinish(typeof timeoutMs === "number" ? timeoutMs : undefined),
  };
}
