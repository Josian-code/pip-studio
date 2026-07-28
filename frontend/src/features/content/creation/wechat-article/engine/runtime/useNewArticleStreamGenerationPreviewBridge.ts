import { useInlineImagesHtmlApplication, useInlineImagesPolling } from "./useInlineImagesRuntime";
import type { InlineImagesHtmlApplicationOptions, InlineImagesPollingOptions } from "./useInlineImagesRuntime";
import { useGeneratedArticlePreviewRefresh, useStreamGenerationEvents } from "./useStreamGenerationRuntime";
import type { StreamGenerationEventsOptions } from "./useStreamGenerationRuntime";
import type { GeneratedArticlePreviewRefreshOptions } from "./useStreamPreviewRefresh";

type SchedulePreviewRefresh = (options?: { delayMs?: number; force?: boolean }) => void;

type NewArticleStreamGenerationPreviewBridgeOptions = {
  form?: StreamGenerationEventsOptions["form"] | undefined;
  freezeCompletedPreviewRefresh?: StreamGenerationEventsOptions["freezeCompletedPreviewRefresh"] | undefined;
  getDisplayTitle?: GeneratedArticlePreviewRefreshOptions["getDisplayTitle"] | undefined;
  getUseComposedTemplatePreview?: GeneratedArticlePreviewRefreshOptions["getUseComposedTemplatePreview"] | undefined;
  incrementStreamEditorRenderVersion?: InlineImagesHtmlApplicationOptions["markEditorRenderDirty"] | undefined;
  normalizeHtmlSource?: InlineImagesHtmlApplicationOptions["normalizeHtmlSource"] &
    StreamGenerationEventsOptions["normalizeHtmlSource"];
  renderStreamingHtmlFragment?: StreamGenerationEventsOptions["renderStreamingHtmlFragment"] | undefined;
  schedulePreviewRefresh?: SchedulePreviewRefresh | undefined;
  setShouldAutoScroll?: StreamGenerationEventsOptions["setShouldAutoScroll"] | undefined;
  shouldSkipInlineImages?: InlineImagesHtmlApplicationOptions["shouldSkip"] | undefined;
  shouldSyncCompletedInlineImages?: InlineImagesPollingOptions["shouldSyncCompleted"] | undefined;
  stream: NonNullable<GeneratedArticlePreviewRefreshOptions["stream"]> &
    InlineImagesHtmlApplicationOptions["stream"] &
    InlineImagesPollingOptions["stream"] &
    NonNullable<StreamGenerationEventsOptions["stream"]>;
  syncArticleRoute?: StreamGenerationEventsOptions["syncArticleRoute"] | undefined;
  syncCompletedInlineImages?: InlineImagesPollingOptions["syncCompleted"] | undefined;
};

export function useNewArticleStreamGenerationPreviewBridge(options: NewArticleStreamGenerationPreviewBridgeOptions) {
  const {
    form,
    incrementStreamEditorRenderVersion,
    normalizeHtmlSource,
    renderStreamingHtmlFragment,
    schedulePreviewRefresh,
    setShouldAutoScroll,
    stream,
    syncArticleRoute,
  } = options;
  const previewForm: GeneratedArticlePreviewRefreshOptions["form"] = {
    get contentFormat() {
      return form?.contentFormat;
    },
    get templateKey() {
      return form?.templateKey;
    },
    get templateKind() {
      return form?.templateKind;
    },
    get themeName() {
      return form?.themeName;
    },
  };

  const previewRefresh = useGeneratedArticlePreviewRefresh({
    stream,
    form: previewForm,
    getDisplayTitle: options.getDisplayTitle,
    getUseComposedTemplatePreview: options.getUseComposedTemplatePreview,
  } as GeneratedArticlePreviewRefreshOptions);

  const inlineImagesHtmlApplication = useInlineImagesHtmlApplication({
    stream,
    normalizeHtmlSource,
    shouldSkip: options.shouldSkipInlineImages,
    markEditorRenderDirty: incrementStreamEditorRenderVersion,
    schedulePreviewRefresh,
  } as InlineImagesHtmlApplicationOptions);
  const inlineImagesPoller = useInlineImagesPolling({
    stream,
    applyHtmlContent: (htmlContent) => inlineImagesHtmlApplication.applyHtmlContent(htmlContent),
    shouldSyncCompleted: options.shouldSyncCompletedInlineImages,
    syncCompleted: options.syncCompletedInlineImages,
  } as InlineImagesPollingOptions);
  const {
    clear: clearInlineImagesPolling,
    start: startInlineImagesPolling,
    updateState: updateInlineImagesState,
  } = inlineImagesPoller;

  const streamGenerationEvents = useStreamGenerationEvents({
    stream,
    form,
    syncArticleRoute,
    normalizeHtmlSource,
    renderStreamingHtmlFragment,
    setShouldAutoScroll,
    schedulePreviewRefresh,
    freezeCompletedPreviewRefresh: options.freezeCompletedPreviewRefresh,
    isPreviewDirty: () => previewRefresh.isDirty(),
    updateInlineImagesState,
    startInlineImagesPolling,
  } as StreamGenerationEventsOptions);

  return {
    ...streamGenerationEvents,
    clearInlineImagesPolling,
    previewRefresh,
    startInlineImagesPolling,
    updateInlineImagesState,
  };
}
