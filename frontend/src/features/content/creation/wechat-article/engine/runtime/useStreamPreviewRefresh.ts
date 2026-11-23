import { renderHostedWorkbenchPreview, useWriterWorkbenchHost } from "./writerWorkbenchHost";
import { watch } from "vue";

import { previewGeneratedArticle } from "../../api";
import { hasMeaningfulEditorContent } from "../../lib/htmlSourceBlocks";
import { isAssetTemplateKind } from "../../lib/templateAssetKind";

type StreamPreviewRefreshResult = {
  previewDoc?: unknown | undefined;
};
type StreamPreviewRefreshState = {
  active?: boolean | undefined;
  articleTitle?: string | undefined;
  completed?: boolean | undefined;
  contentFormat?: string | undefined;
  failed?: boolean | undefined;
  markdown?: string | undefined;
  previewDoc: string;
  previewLoading: boolean;
};
type StreamPreviewRefreshDelays = {
  completedHtmlDelay?: number | undefined;
  settledDelay?: number | undefined;
  streamingInterval?: number | undefined;
};
type StreamPreviewRefreshOptions = {
  getDelays?: (() => StreamPreviewRefreshDelays) | undefined;
  hasMeaningfulContent?: (() => boolean) | undefined;
  isStreaming?: (() => boolean) | undefined;
  requestPreview?: (() => Promise<unknown> | unknown) | undefined;
  stream?: StreamPreviewRefreshState | undefined;
};
type SchedulePreviewRefreshOptions = {
  delayMs?: number | undefined;
  force?: boolean | undefined;
};
type PreviewRefreshFormState = {
  contentFormat?: string | undefined;
  templateKey?: string | undefined;
  templateKind?: string | undefined;
  themeName?: string | undefined;
};
export type GeneratedArticlePreviewRefreshOptions = {
  form?: Partial<PreviewRefreshFormState> | undefined;
  getDisplayTitle?: (() => string) | undefined;
  getUseComposedTemplatePreview?: (() => boolean) | undefined;
  stream?: StreamPreviewRefreshState | undefined;
};
type AutoScheduleOptions = {
  hasBody?: (() => unknown) | undefined;
  immediateTemplate?: boolean | undefined;
  onMarkdownChanged?: (() => Promise<unknown> | unknown) | undefined;
  shouldSkip?: (() => boolean) | undefined;
};

export function useStreamPreviewRefresh(options: StreamPreviewRefreshOptions = {}) {
  const stream = options.stream || ({ previewDoc: "", previewLoading: false } as StreamPreviewRefreshState);
  const hasMeaningfulContent = options.hasMeaningfulContent || (() => false);
  const isStreaming = options.isStreaming || (() => false);
  const requestPreview = options.requestPreview || (async () => ({}));
  const getDelays = options.getDelays || ((): StreamPreviewRefreshDelays => ({}));

  let timer: number | null = null;
  let sequence = 0;
  let appliedSequence = 0;
  let lastRefreshAt = 0;
  let completionFreezeUntil = 0;
  let dirtyWhileStreaming = false;

  function clearTimer() {
    if (timer) {
      window.clearTimeout(timer);
      timer = null;
    }
  }

  function reset() {
    clearTimer();
    lastRefreshAt = 0;
    completionFreezeUntil = 0;
    dirtyWhileStreaming = false;
    sequence = 0;
    appliedSequence = 0;
  }

  function freezeCompleted(durationMs = 1400) {
    completionFreezeUntil = Date.now() + Math.max(0, Number(durationMs) || 0);
    sequence += 1;
    appliedSequence = Math.max(appliedSequence, sequence);
    clearTimer();
  }

  function markUserEdited() {
    completionFreezeUntil = 0;
    dirtyWhileStreaming = false;
  }

  async function refresh() {
    if (!hasMeaningfulContent()) {
      stream.previewDoc = "";
      stream.previewLoading = false;
      return;
    }
    const currentSequence = ++sequence;
    lastRefreshAt = Date.now();
    dirtyWhileStreaming = false;
    stream.previewLoading = true;
    try {
      const result = (await requestPreview()) as StreamPreviewRefreshResult;
      if (currentSequence < appliedSequence) return;
      appliedSequence = currentSequence;
      stream.previewDoc = String(result?.previewDoc || "");
    } catch {
      // Keep the current preview and let later stream changes schedule another refresh.
    } finally {
      if (currentSequence >= appliedSequence) {
        stream.previewLoading = false;
      }
      if (isStreaming() && dirtyWhileStreaming) {
        schedule();
      }
    }
  }

  function schedule(scheduleOptions: SchedulePreviewRefreshOptions = {}) {
    const force = Boolean(scheduleOptions.force);
    const delayOverride = Number.isFinite(scheduleOptions.delayMs)
      ? Math.max(0, Number(scheduleOptions.delayMs))
      : null;
    if (!force && stream.completed && stream.previewDoc && Date.now() < completionFreezeUntil) {
      return;
    }
    const activeStreaming = isStreaming();
    const { completedHtmlDelay = 80, settledDelay = 120, streamingInterval = 1200 } = getDelays();
    const elapsed = Date.now() - lastRefreshAt;
    const nextStreamingDelay = Math.max(0, streamingInterval - elapsed);

    if (activeStreaming) {
      dirtyWhileStreaming = true;
      if (stream.previewLoading) return;
      if (timer) return;
      timer = window.setTimeout(
        () => {
          timer = null;
          refresh();
        },
        force ? 0 : nextStreamingDelay
      );
      return;
    }

    clearTimer();
    timer = window.setTimeout(
      () => {
        timer = null;
        refresh();
      },
      delayOverride ?? (stream.completed ? completedHtmlDelay : settledDelay)
    );
  }

  return {
    dispose: clearTimer,
    freezeCompleted,
    isDirty: () => dirtyWhileStreaming,
    markUserEdited,
    refresh,
    reset,
    schedule,
  };
}

export function useGeneratedArticlePreviewRefresh(options: GeneratedArticlePreviewRefreshOptions = {}) {
  const host = useWriterWorkbenchHost();
  const stream = options.stream || ({ previewDoc: "", previewLoading: false } as StreamPreviewRefreshState);
  const form = options.form || {};
  const getDisplayTitle = options.getDisplayTitle || (() => "");
  const getUseComposedTemplatePreview = options.getUseComposedTemplatePreview || (() => false);

  const previewRefresh = useStreamPreviewRefresh({
    stream,
    hasMeaningfulContent: () => hasMeaningfulEditorContent(stream?.markdown, stream?.contentFormat),
    isStreaming: () => Boolean(stream?.active && !stream?.completed && !stream?.failed),
    requestPreview: () => host
      ? { previewDoc: renderHostedWorkbenchPreview(stream.markdown || "", getDisplayTitle()) }
      : previewGeneratedArticle({
        markdownContent: stream?.contentFormat === "html" ? "" : stream?.markdown || "",
        htmlContent: stream?.contentFormat === "html" ? stream?.markdown || "" : "",
        contentFormat: stream?.contentFormat,
        title: getDisplayTitle(),
        themeName: form?.themeName,
        templateKind: form?.templateKind,
        templateKey: form?.templateKey,
      }),
    getDelays: () => ({
      completedHtmlDelay: getUseComposedTemplatePreview() ? 700 : 80,
      settledDelay: isAssetTemplateKind(form?.templateKind) ? 260 : 120,
      streamingInterval: isAssetTemplateKind(form?.templateKind) ? 1600 : 1200,
    }),
  });

  function bindAutoSchedule(scheduleOptions: AutoScheduleOptions = {}) {
    const shouldSkip = scheduleOptions.shouldSkip || (() => false);
    const hasBody = scheduleOptions.hasBody || (() => String(stream?.markdown || "").trim());
    const onMarkdownChanged = scheduleOptions.onMarkdownChanged || (async () => {});
    const stopMarkdown = watch(
      () => stream?.markdown,
      async () => {
        if (!shouldSkip()) {
          previewRefresh.schedule();
        }
        await onMarkdownChanged();
      }
    );
    const stopTitle = watch(
      () => stream?.articleTitle,
      () => {
        if (hasBody() && !shouldSkip()) {
          previewRefresh.schedule();
        }
      }
    );
    const stopTemplate = watch(
      () => [form?.templateKind, form?.templateKey],
      () => {
        if (hasBody() && !shouldSkip()) {
          previewRefresh.schedule();
        }
      },
      { immediate: scheduleOptions.immediateTemplate !== false }
    );
    return () => {
      stopMarkdown();
      stopTitle();
      stopTemplate();
    };
  }

  return {
    ...previewRefresh,
    bindAutoSchedule,
  };
}
