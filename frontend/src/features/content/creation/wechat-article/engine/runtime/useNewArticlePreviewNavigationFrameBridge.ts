import { isTemplateAssetSourceElement } from "../../lib/htmlSourceEditing";
import { ensureInlineImageRetryButtons } from "../../lib/previewInlineImageRetry";
import { type PreviewBlockActionsOptions, usePreviewBlockActions } from "./usePreviewBlockRuntime";
import { type PreviewFrameRendererOptions, usePreviewFrameRenderer } from "./usePreviewFrameRenderer";
import {
  type PreviewPlanNavigationOptions,
  type PreviewScrollSyncRuntimeOptions,
  type StreamEditorMetrics,
  usePreviewPlanNavigationActions,
  usePreviewScrollSync,
} from "./usePreviewScrollRuntime";

type RefLike<T = unknown> = { value: T };

interface PreviewActiveBlockUpdateOptions {
  [key: string]: unknown;
  apply?: boolean | undefined;
}

type PreviewActiveHoverStateBridge = {
  clearActivePreviewBlock: ((options?: PreviewActiveBlockUpdateOptions) => unknown) | undefined;
  getActiveBlockIndex: () => unknown;
  getActiveNodeKey: () => unknown;
  getSelectedImageOnlyIndex: () => unknown;
  setActivePreviewBlock: ((index: unknown, options?: PreviewActiveBlockUpdateOptions) => unknown) | undefined;
  setSelectedImageOnlyIndex: (index: unknown) => unknown;
};
type PreviewNavigationTypographyRuntime = {
  normalizePreviewDocumentHeadingTypography: (html: string) => string;
};
type PreviewFrameRuntimeBridge = {
  previewTypography?: PreviewNavigationTypographyRuntime | null | undefined;
};
type StreamEditorRefValue = {
  getScrollMetrics?: (() => StreamEditorMetrics | null) | undefined;
};
export type PreviewNavigationFrameBridgeOptions = {
  applyActivePreviewBlock: NonNullable<PreviewBlockActionsOptions["applyActivePreviewBlock"]>;
  applyPendingPreviewScrollRestore: PreviewFrameRendererOptions["applyPendingPreviewScrollRestore"];
  applyPreviewQualityMarks: NonNullable<PreviewFrameRendererOptions["applyPreviewQualityMarks"]>;
  bindPreviewInteractions: NonNullable<PreviewFrameRendererOptions["bindPreviewInteractions"]>;
  clearPreviewContextMenu: NonNullable<PreviewBlockActionsOptions["clearPreviewContextMenu"]>;
  clearPreviewDropIndicator: NonNullable<PreviewBlockActionsOptions["clearPreviewDropIndicator"]>;
  clearPreviewImageResizeControls: NonNullable<PreviewBlockActionsOptions["clearPreviewImageResizeControls"]>;
  clearPreviewToolbar: NonNullable<PreviewFrameRendererOptions["clearPreviewToolbar"]>;
  closestTemplateAssetPreviewNode: NonNullable<PreviewBlockActionsOptions["closestTemplateAssetPreviewNode"]>;
  commitInlinePreviewEdit: NonNullable<PreviewBlockActionsOptions["commitInlinePreviewEdit"]>;
  ensurePreviewMovableImageBlocks: NonNullable<PreviewFrameRendererOptions["ensurePreviewMovableImageBlocks"]>;
  fallbackHtmlDocument: NonNullable<PreviewFrameRendererOptions["fallbackHtmlDocument"]>;
  getBlankPreviewDoc: NonNullable<PreviewFrameRendererOptions["getBlankPreviewDoc"]>;
  getCurrentSrcdoc: NonNullable<PreviewFrameRendererOptions["getCurrentSrcdoc"]>;
  getHeadingTags: NonNullable<PreviewScrollSyncRuntimeOptions["getHeadingTags"]>;
  getInlineBlockTags: NonNullable<PreviewScrollSyncRuntimeOptions["getInlineBlockTags"]>;
  getPlanSections: NonNullable<PreviewPlanNavigationOptions["getPlanSections"]>;
  getPreviewDocument: NonNullable<PreviewScrollSyncRuntimeOptions["getPreviewDocument"]>;
  getPreviewNodeBlockCount: NonNullable<PreviewBlockActionsOptions["getPreviewNodeBlockCount"]>;
  getPreviewNodeIndex: NonNullable<PreviewBlockActionsOptions["getPreviewNodeIndex"]>;
  getUseComposedTemplatePreview: NonNullable<PreviewScrollSyncRuntimeOptions["getUseComposedTemplatePreview"]>;
  isGeneratedTemplateCoverPreviewNode: NonNullable<PreviewBlockActionsOptions["isGeneratedTemplateCoverPreviewNode"]>;
  isStreamEditorReady: NonNullable<PreviewBlockActionsOptions["isEditorReady"]>;
  isStreamingHtml: NonNullable<PreviewFrameRendererOptions["isStreamingHtml"]>;
  lateBoundRuntime: PreviewFrameRuntimeBridge;
  notify: PreviewBlockActionsOptions["notify"];
  previewActiveHoverState: PreviewActiveHoverStateBridge;
  previewBridge: { inlineEditNode?: unknown } | undefined;
  previewFrame: RefLike<HTMLIFrameElement | null | undefined>;
  previewInteractiveSelector: string;
  previewNodeKey: (node: Element) => string;
  rememberPreviewHistoryBaseline: NonNullable<PreviewBlockActionsOptions["rememberPreviewHistoryBaseline"]>;
  schedulePreviewRefresh: NonNullable<PreviewBlockActionsOptions["schedulePreviewRefresh"]>;
  setActivePreviewNode: NonNullable<PreviewPlanNavigationOptions["setActivePreviewNode"]>;
  setShouldAutoScroll: NonNullable<PreviewBlockActionsOptions["setShouldAutoScroll"]>;
  stream: NonNullable<PreviewBlockActionsOptions["stream"]>;
  streamEditorRef: RefLike<StreamEditorRefValue | null | undefined>;
};

function normalizedPreviewNodeIndex(getPreviewNodeIndex: PreviewNavigationFrameBridgeOptions["getPreviewNodeIndex"]) {
  return (node: Element) => {
    const index = getPreviewNodeIndex(node);
    return Number.isFinite(Number(index)) ? Number(index) : null;
  };
}

function isRuntimeRecord(value: unknown): value is Record<string, unknown> {
  return Boolean(value && typeof value === "object" && !Array.isArray(value));
}

function isStreamEditorMetrics(value: unknown): value is StreamEditorMetrics {
  return (
    isRuntimeRecord(value) && Number.isFinite(Number(value["top"])) && Number.isFinite(Number(value["maxScrollTop"]))
  );
}

export function useNewArticlePreviewNavigationFrameBridge(options: PreviewNavigationFrameBridgeOptions) {
  const {
    applyActivePreviewBlock,
    applyPendingPreviewScrollRestore,
    applyPreviewQualityMarks,
    bindPreviewInteractions,
    clearPreviewContextMenu,
    clearPreviewDropIndicator,
    clearPreviewImageResizeControls,
    clearPreviewToolbar,
    closestTemplateAssetPreviewNode,
    commitInlinePreviewEdit,
    ensurePreviewMovableImageBlocks,
    fallbackHtmlDocument,
    getBlankPreviewDoc,
    getHeadingTags,
    getInlineBlockTags,
    getPreviewDocument,
    getPreviewNodeBlockCount,
    getPreviewNodeIndex,
    getUseComposedTemplatePreview,
    isGeneratedTemplateCoverPreviewNode,
    isStreamingHtml,
    lateBoundRuntime,
    notify,
    previewActiveHoverState,
    previewBridge = {},
    previewFrame,
    previewInteractiveSelector,
    previewNodeKey,
    rememberPreviewHistoryBaseline,
    schedulePreviewRefresh,
    setActivePreviewNode,
    setShouldAutoScroll,
    stream,
    streamEditorRef,
  } = options;
  const previewActiveHoverStateBridge = previewActiveHoverState as PreviewActiveHoverStateBridge;
  const getScrollPreviewNodeIndex = normalizedPreviewNodeIndex(getPreviewNodeIndex);

  const {
    bindStreamEditorScrollBridge,
    cancelPreviewSmoothScroll,
    dispose: disposePreviewScrollSync,
    findPreviewNodeForBlock,
    getPreviewScrollElement,
    getPreviewScrollRatio,
    getStreamEditorScrollMetrics,
    handleStreamEditorScroll,
    previewIndexedNodes,
    previewSourceNodes,
    resetScrollSyncState,
    scrollPreviewElementIntoView,
    scrollStreamingOutputToBottom,
    setPreviewScrollLockUntil,
    setPreviewScrollRatio,
    startStreamEditorScrollPolling,
    syncEditorScrollToPreview,
    syncPreviewScrollToBlock,
    syncPreviewScrollToRatio,
    syncPreviewToEditorPosition,
  } = usePreviewScrollSync({
    streamEditorRef,
    getPreviewDocument,
    getUseComposedTemplatePreview,
    getPreviewNodeIndex: getScrollPreviewNodeIndex,
    isTemplateAssetSourceElement,
    getHeadingTags,
    getInlineBlockTags,
  });

  function syncPreviewToEditorPositionBridge(metrics: unknown, syncOptions = {}) {
    return syncPreviewToEditorPosition(isStreamEditorMetrics(metrics) ? metrics : null, syncOptions);
  }

  const { scrollPreviewToPlanComponent, scrollPreviewToPlanImage, scrollPreviewToPlanSection } =
    usePreviewPlanNavigationActions({
      getPreviewDocument,
      getPreviewSourceNodes: () => previewSourceNodes(),
      getPreviewNodeKey: (node) => previewNodeKey(node),
      isGeneratedCover: (node) => Boolean(isGeneratedTemplateCoverPreviewNode(node)),
      setActivePreviewNode,
      scrollPreviewElementIntoView,
      syncPreviewScrollToBlock,
      getPlanSections: options.getPlanSections,
    });

  const {
    activePreviewDeleteBlockCount,
    clearPreviewMoveBlockState,
    deleteActivePreviewBlock,
    deleteCurrentPreviewSourceBlock,
    deleteGeneratedTemplateCoverBlock,
    deletePreviewBlockAtIndex,
    deletePreviewImageOnlyAtIndex,
    movePreviewImageBlock,
    previewMoveBlockPayload,
    startPreviewMoveBlockDrag,
  } = usePreviewBlockActions({
    stream,
    isEditorReady: options.isStreamEditorReady,
    getPreviewDocument,
    getPreviewNodeIndex,
    getPreviewNodeKey: (node) => previewNodeKey(node),
    getPreviewNodeBlockCount,
    getActiveBlockIndex: () => previewActiveHoverStateBridge.getActiveBlockIndex(),
    getActiveNodeKey: () => String(previewActiveHoverStateBridge.getActiveNodeKey() || ""),
    getSelectedImageOnlyIndex: () => previewActiveHoverStateBridge.getSelectedImageOnlyIndex(),
    getInlineEditNode: () => previewBridge.inlineEditNode,
    getPreviewInteractiveSelector: () => previewInteractiveSelector,
    closestTemplateAssetPreviewNode,
    findPreviewNodeForBlock,
    isGeneratedTemplateCoverPreviewNode,
    commitInlinePreviewEdit,
    rememberPreviewHistoryBaseline,
    clearPreviewImageResizeControls,
    setActivePreviewBlock: (index: unknown, actionOptions = {}) => {
      previewActiveHoverStateBridge.setActivePreviewBlock?.(index, { ...actionOptions, apply: false });
    },
    clearActivePreviewBlock: () => {
      previewActiveHoverStateBridge.clearActivePreviewBlock?.({ apply: false });
    },
    clearSelectedImageOnlyIndex: () => {
      previewActiveHoverStateBridge.setSelectedImageOnlyIndex(null);
    },
    clearPreviewDropIndicator,
    clearPreviewContextMenu,
    setShouldAutoScroll,
    schedulePreviewRefresh,
    syncPreviewToEditorPosition: syncPreviewToEditorPositionBridge,
    getStreamEditorScrollMetrics,
    applyActivePreviewBlock,
    notify,
  });

  const {
    bindPreviewSrcdocSync,
    disposePreviewFrameRenderer,
    handlePreviewFrameLoad,
    previewFrameBootDoc,
    renderStreamingHtmlFragmentIntoFrame,
    resetPreviewFrameState,
  } = usePreviewFrameRenderer({
    getPreviewDocument,
    getPreviewFrame: () => previewFrame.value,
    getCurrentSrcdoc: options.getCurrentSrcdoc,
    getBlankPreviewDoc,
    isStreamingHtml,
    fallbackHtmlDocument,
    normalizePreviewDocument: (html) =>
      lateBoundRuntime.previewTypography!.normalizePreviewDocumentHeadingTypography(String(html)),
    clearPreviewToolbar,
    cancelPreviewSmoothScroll,
    setPreviewScrollLockUntil,
    syncEditorScrollToPreview,
    applyPendingPreviewScrollRestore,
    syncPreviewToEditorPosition: syncPreviewToEditorPositionBridge,
    getStreamEditorScrollMetrics: () =>
      getStreamEditorScrollMetrics(streamEditorRef.value?.getScrollMetrics?.() ?? null),
    syncPreviewScrollToRatio,
    getPreviewScrollRatio,
    bindStreamEditorScrollBridge,
    bindPreviewInteractions,
    applyPreviewQualityMarks,
    ensureInlineImageRetryButtons,
    ensurePreviewMovableImageBlocks,
  });

  return {
    activePreviewDeleteBlockCount,
    bindPreviewSrcdocSync,
    bindStreamEditorScrollBridge,
    cancelPreviewSmoothScroll,
    clearPreviewMoveBlockState,
    deleteActivePreviewBlock,
    deleteCurrentPreviewSourceBlock,
    deleteGeneratedTemplateCoverBlock,
    deletePreviewBlockAtIndex,
    deletePreviewImageOnlyAtIndex,
    disposePreviewFrameRenderer,
    disposePreviewScrollSync,
    findPreviewNodeForBlock,
    getPreviewScrollElement,
    getPreviewScrollRatio,
    getStreamEditorScrollMetrics,
    handlePreviewFrameLoad,
    handleStreamEditorScroll,
    movePreviewImageBlock,
    previewFrameBootDoc,
    previewIndexedNodes,
    previewMoveBlockPayload,
    previewSourceNodes,
    renderStreamingHtmlFragmentIntoFrame,
    resetPreviewFrameState,
    resetScrollSyncState,
    scrollPreviewElementIntoView,
    scrollPreviewToPlanComponent,
    scrollPreviewToPlanImage,
    scrollPreviewToPlanSection,
    scrollStreamingOutputToBottom,
    setPreviewScrollLockUntil,
    setPreviewScrollRatio,
    startPreviewMoveBlockDrag,
    startStreamEditorScrollPolling,
    syncEditorScrollToPreview,
    syncPreviewScrollToBlock,
    syncPreviewScrollToRatio,
    syncPreviewToEditorPosition,
  };
}
