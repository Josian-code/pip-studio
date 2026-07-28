import type {
  ArticleComposerActionsOptions,
  ArticleCreationFlowOptions,
  ArticleDraftLoaderOptions,
} from "./articleCreationRuntimeTypes";
import { useArticleComposerActions, useArticleCreationFlow, useArticleDraftLoader } from "./useArticleCreationRuntime";
import { type StreamEditorLabelsOptions, useStreamEditorLabels } from "./useStreamUiRuntime";
import { type StreamQualityActionsOptions, useStreamQualityActions } from "./useStreamQualityRuntime";

type NewArticleCreationFlowBridgeState = {
  setSkipNextRouteLoad: (value: boolean) => void;
};

type NewArticleCreationFlowQualityOptions = Omit<StreamQualityActionsOptions, "hydrateExistingDraft">;

type NewArticleCreationFlowBridgeOptions = ArticleDraftLoaderOptions &
  ArticleComposerActionsOptions &
  ArticleCreationFlowOptions &
  NewArticleCreationFlowQualityOptions &
  StreamEditorLabelsOptions &
  NewArticleCreationFlowBridgeState;

export function useNewArticleCreationFlowBridge(options: NewArticleCreationFlowBridgeOptions) {
  const {
    accountSwitching,
    aiReduceTier,
    aiTasteMode,
    applyHotspotPagination,
    applyHotspotSelection,
    applyPreviewQualityMarks,
    applyQualityPayload,
    applyTailChoicesFromAccount,
    clearPreviewSelectionState,
    creatingBlankDraft,
    editingArticleId,
    ensureTemplateAssetPack,
    ensureTemplateSelection,
    fileList,
    form,
    handleStreamEvent,
    humanizingDraft,
    incrementStreamEditorRenderVersion,
    loading,
    normalizeHtmlSource,
    notify,
    payload,
    postReduceQualityRefreshing,
    previewOnlyWorkbench,
    qualityChecking,
    qualityOverlayEnabled,
    reconcileStreamState,
    refreshShellSession,
    resetPreviewHistory,
    resetStream,
    route,
    router,
    saveStreamDraft,
    selectedAccountId,
    selectedHotspot,
    selectedTemplateOption,
    shellSession,
    setSkipNextRouteLoad,
    stream,
    streamEditorReady,
    streamHasScore,
    streamNeedsSync,
    streamQualityModeMatches,
    streamQualityParagraphs,
    streamQualityStale,
    streamQualityUsesLlm,
    submitting,
    updateInlineImagesState,
    useComposedTemplatePreview,
    waitForStreamTypingToFinish,
    workbenchViewMode,
    startInlineImagesPolling,
    getBlankPreviewDoc,
  } = options;

  const { hydrateExistingDraft, load, syncCompletedStreamFromServer } = useArticleDraftLoader({
    route,
    router,
    payload,
    form,
    stream,
    loading,
    selectedAccountId,
    editingArticleId,
    resetStream,
    normalizeHtmlSource,
    applyQualityPayload,
    resetPreviewHistory,
    clearPreviewSelectionState,
    incrementStreamEditorRenderVersion,
    applyHotspotPagination,
    applyHotspotSelection,
    applyTailChoicesFromAccount,
    ensureTemplateSelection,
    updateInlineImagesState,
    startInlineImagesPolling,
    refreshShellSession,
    notify,
  } as ArticleDraftLoaderOptions);
  const articleComposerActions = useArticleComposerActions({
    route,
    router,
    form,
    fileList,
    selectedHotspot,
    payload,
    accountSwitching,
    refreshShellSession,
    load,
    notify,
  } as ArticleComposerActionsOptions);
  const streamQualityActions = useStreamQualityActions({
    stream,
    aiTasteMode,
    aiReduceTier,
    qualityChecking,
    postReduceQualityRefreshing,
    humanizingDraft,
    qualityOverlayEnabled,
    streamNeedsSync,
    streamHasScore,
    streamQualityModeMatches,
    streamQualityParagraphs,
    streamQualityStale,
    streamQualityUsesLlm,
    saveStreamDraft,
    shellSession,
    hydrateExistingDraft,
    applyQualityPayload,
    applyPreviewQualityMarks,
    notify,
  } as StreamQualityActionsOptions);
  const articleCreationFlow = useArticleCreationFlow({
    form,
    stream,
    fileList,
    selectedHotspot,
    selectedTemplateOption,
    submitting,
    creatingBlankDraft,
    getBlankPreviewDoc,
    resetStream,
    ensureTemplateAssetPack,
    replaceRouteForBlankDraft: async () => {
      const blankRoute = "/articles/new?sourceType=manual";
      if (route && router && route.fullPath !== blankRoute) {
        setSkipNextRouteLoad(true);
        await router.replace(blankRoute);
      }
    },
    scrollToTop: () => window.scrollTo({ top: 0 }),
    handleStreamEvent,
    waitForStreamTypingToFinish,
    reconcileStreamState,
    syncCompletedStreamFromServer,
    saveStreamDraft,
    route,
    shellSession,
    notify,
  } as ArticleCreationFlowOptions);
  const streamEditorLabels = useStreamEditorLabels({
    stream,
    streamEditorReady,
    useComposedTemplatePreview,
    workbenchViewMode,
    previewOnlyWorkbench,
  } as StreamEditorLabelsOptions);

  return {
    articleComposerActions,
    articleCreationFlow,
    load,
    streamEditorLabels,
    streamQualityActions,
    syncCompletedStreamFromServer,
  };
}
