import { useWriterWorkbenchHost } from "./writerWorkbenchHost";
import { generateArticleImage } from "@/features/content/editor";
import { getTask as fetchTask, type TaskDetailPayload } from "@/features/execution/task";

import { isDomElement } from "../../lib/dom";
import {
  inlineImageArticleHtmlContent,
  inlineImagesStillPending,
  normalizeInlineImagesInfo,
  normalizeInlineImagesTaskOutput,
  type InlineImagesInfo,
} from "../../lib/inlineImagesTaskSnapshot";
import { friendlyInlineImageErrorMessage, inlineImageRetryPrompt } from "../../lib/previewInlineImageRetry";

export { inlineImagesStillPending } from "../../lib/inlineImagesTaskSnapshot";

type ArticleId = string | number | null | undefined;

interface InlineImageStreamState {
  articleId?: ArticleId | undefined;
  articleTitle?: string | undefined;
  contentFormat?: string | undefined;
  firstTextReceived?: boolean | undefined;
  inlineImages?: InlineImagesInfo | null | undefined;
  inlineImagesTaskId?: string | number | null | undefined;
  markdown: string;
  message?: string | undefined;
  persistedContentFormat?: string | undefined;
  persistedMarkdown?: string | undefined;
  persistedTitle?: string | undefined;
  rawContent?: string | undefined;
}

interface InlineImagesTaskRecord {
  [key: string]: unknown;
}

export interface InlineImagesHtmlApplicationOptions {
  markEditorRenderDirty?: (() => void) | undefined;
  normalizeHtmlSource?: ((htmlContent: string, title: string) => string) | undefined;
  schedulePreviewRefresh?: (options: { delayMs: number; force: boolean }) => void | undefined;
  shouldSkip?: (() => boolean) | undefined;
  stream: InlineImageStreamState;
}

export interface InlineImagesPollingOptions {
  applyHtmlContent?: ((htmlContent: string) => boolean) | undefined;
  getTask?: ((taskId: string | number) => Promise<TaskDetailPayload>) | undefined;
  shouldSyncCompleted?: (() => boolean) | undefined;
  stream: InlineImageStreamState;
  syncCompleted?: (options: { articleId: ArticleId; message: string }) => Promise<unknown> | unknown | undefined;
}

interface InlineImagesPollingStartOptions {
  articleId?: ArticleId | undefined;
  taskId?: string | number | undefined;
}

export interface InlineImageRetryActionsOptions {
  notify: {
    error: (message: string) => void;
    success: (message: string) => void;
    warning: (message: string) => void;
  };
  replaceInlineImageSlotWithGeneratedImage: (slot: Element, url: string, name: string) => boolean;
  retryingIds: Record<string, boolean>;
  saveStreamDraft: (options: { silent: boolean; syncRoute: boolean }) => Promise<unknown>;
  stream: InlineImageStreamState;
}

interface GeneratedImageResult {
  name?: string | undefined;
  url?: string | undefined;
}

function errorMessage(error: unknown): string {
  return error instanceof Error ? error.message : String(error || "");
}

function recordOf(value: unknown): InlineImagesTaskRecord | null {
  return value && typeof value === "object" ? (value as InlineImagesTaskRecord) : null;
}

function stringField(value: unknown, field: string): string {
  const record = recordOf(value);
  return String(record?.[field] || "");
}

export function useInlineImagesHtmlApplication(options: InlineImagesHtmlApplicationOptions) {
  const stream = options.stream;
  const normalizeHtmlSource = options.normalizeHtmlSource || (() => "");
  const shouldSkip = options.shouldSkip || (() => false);
  const markEditorRenderDirty = options.markEditorRenderDirty || (() => {});
  const schedulePreviewRefresh = options.schedulePreviewRefresh || (() => {});

  function applyHtmlContent(htmlContent: string) {
    if (stream.contentFormat !== "html" || !String(htmlContent || "").trim()) return false;
    if (shouldSkip()) return false;
    const nextBody = normalizeHtmlSource(htmlContent || "", stream.articleTitle || stream.persistedTitle || "");
    if (!nextBody.trim() || nextBody === stream.markdown) return false;
    stream.markdown = nextBody;
    stream.rawContent = htmlContent || nextBody;
    stream.persistedMarkdown = nextBody;
    stream.persistedContentFormat = "html";
    stream.firstTextReceived = true;
    markEditorRenderDirty();
    schedulePreviewRefresh({ force: true, delayMs: 120 });
    return true;
  }

  return {
    applyHtmlContent,
  };
}

export function useInlineImagesPolling(options: InlineImagesPollingOptions) {
  const host = useWriterWorkbenchHost();
  const stream = options.stream;
  const getTask = options.getTask || fetchTask;
  const applyHtmlContent = options.applyHtmlContent || (() => false);
  const shouldSyncCompleted = options.shouldSyncCompleted || (() => true);
  const syncCompleted = options.syncCompleted || (async () => {});

  let pollTimer = 0;
  let polling = false;

  function clear() {
    if (pollTimer) {
      window.clearTimeout(pollTimer);
      pollTimer = 0;
    }
    polling = false;
  }

  function updateState(info: unknown) {
    const normalizedInfo = normalizeInlineImagesInfo(info);
    if (!normalizedInfo) return null;
    stream.inlineImages = { ...(normalizeInlineImagesInfo(stream.inlineImages) || {}), ...normalizedInfo };
    if (normalizedInfo.taskId) {
      stream.inlineImagesTaskId = normalizedInfo.taskId;
    }
    return stream.inlineImages;
  }

  function start(info: unknown = null, startOptions: InlineImagesPollingStartOptions = {}) {
    if (host) return;
    const nextInfo = updateState(info) || stream.inlineImages;
    const taskId = startOptions.taskId || stream.inlineImagesTaskId || nextInfo?.taskId;
    const articleId = startOptions.articleId || stream.articleId;
    if (!taskId || !articleId || !inlineImagesStillPending(nextInfo)) return;
    if (pollTimer || polling) return;

    const poll = async () => {
      pollTimer = 0;
      polling = true;
      try {
        const payload = await getTask(taskId);
        const task = recordOf(payload?.task) || recordOf(payload) || {};
        const output = normalizeInlineImagesTaskOutput(task["output"] || recordOf(payload)?.["output"]);
        const inlineImages = updateState(output.inlineImages || {});
        const nextHtml =
          output.partialContent || inlineImages?.htmlContent || inlineImageArticleHtmlContent(payload?.article);
        const applied = applyHtmlContent(nextHtml);
        if (applied) {
          stream.message = inlineImages?.message || "正文配图已更新。";
        }
        const taskStatus = stringField(task, "status");
        if (
          taskStatus === "completed" ||
          taskStatus === "failed" ||
          taskStatus === "canceled" ||
          !inlineImagesStillPending(inlineImages)
        ) {
          clear();
          if (shouldSyncCompleted()) {
            await syncCompleted({ articleId, message: stream.message || "草稿已生成" });
          }
          return;
        }
      } catch {
        // Keep polling so transient task snapshot failures can recover.
      } finally {
        polling = false;
      }
      pollTimer = window.setTimeout(poll, 2200);
    };

    pollTimer = window.setTimeout(poll, 1200);
  }

  return {
    clear,
    start,
    updateState,
  };
}

export function useInlineImageRetryActions(options: InlineImageRetryActionsOptions) {
  const host = useWriterWorkbenchHost();
  const { stream, retryingIds, replaceInlineImageSlotWithGeneratedImage, saveStreamDraft, notify } = options;

  async function retryInlineImageGeneration(slot: unknown) {
    if (host && (host.readOnly.value || host.saving.value)) return;
    if (!isDomElement(slot)) return;
    if (!stream.articleId) {
      notify.warning("请先保存为草稿，再重新生成配图。");
      return;
    }
    const imageId = String(slot.getAttribute("data-image-id") || `slot_${Date.now()}`).trim();
    if (retryingIds[imageId]) return;
    const prompt = inlineImageRetryPrompt(slot);
    if (!prompt.trim()) {
      notify.warning("没有拿到这张图的生成提示词。");
      return;
    }
    retryingIds[imageId] = true;
    const button = slot.querySelector?.("[data-inline-image-retry]");
    const originalText = button?.textContent || "重新生成配图";
    if (button) {
      button.textContent = "生成中...";
      button.setAttribute("disabled", "disabled");
    }
    try {
      const generated = host ? await host.generateImage({ prompt, purpose: "replace", sourceUrl: slot.querySelector("img")?.getAttribute("src") || "", blockIndex: Number(slot.getAttribute("data-preview-source-index")) }) : null;
      if (host && !generated) return;
      const result = generated ? { url: generated.url, name: generated.fileName } : (await generateArticleImage(stream.articleId, { promptHint: prompt })) as GeneratedImageResult;
      if (!result?.url) {
        throw new Error("图片服务没有返回图片地址。");
      }
      if (!replaceInlineImageSlotWithGeneratedImage(slot, result.url, result.name || "正文配图")) {
        throw new Error("图片已生成，但没有找到可替换的配图占位。");
      }
      await saveStreamDraft({ silent: true, syncRoute: false });
      notify.success("配图已重新生成");
    } catch (error) {
      notify.error(friendlyInlineImageErrorMessage(errorMessage(error)) || "重新生成配图失败");
      if (button) {
        button.textContent = originalText;
        button.removeAttribute("disabled");
      }
    } finally {
      delete retryingIds[imageId];
    }
  }

  return {
    retryInlineImageGeneration,
  };
}
