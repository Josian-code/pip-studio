import { useWriterWorkbenchHost } from "./writerWorkbenchHost";
import { inject, watch } from "vue";
import { useRoute, useRouter } from "vue-router";
import { appMessage as message } from "@/shared/lib/notification";

import {
  PREVIEW_INLINE_BLOCK_TAGS,
  PREVIEW_INLINE_EDITABLE_SELECTOR,
  PREVIEW_INTERACTIVE_SELECTOR,
  PREVIEW_OUTSIDE_SELECTION_KEEP_SELECTORS,
  STREAM_STAGE_ORDER as stageOrder,
  TABLE_HEADER_THEME_VALUE,
} from "../../config";
import { isDomElement } from "../../lib/dom";
import { PREVIEW_AI_PRESETS } from "../../config";
import { getPreviewInlineRange } from "../../lib/previewSelectionRange";
import { hasMeaningfulEditorContent } from "../../lib/htmlSourceBlocks";
import { useStreamQualityState } from "./useStreamQualityRuntime";
import { useNewArticleRuntimeState } from "./useNewArticleRuntimeState";
import { useNewArticlePreviewBridgeState } from "./useNewArticlePreviewBridgeState";
import { useNewArticlePreviewActionBridge } from "./useNewArticlePreviewActionBridge";
import { useNewArticlePreviewNodeBridge } from "./useNewArticlePreviewNodeBridge";
import { useNewArticlePreviewFrameBridge } from "./useNewArticlePreviewFrameBridge";
import { useNewArticlePageCommandDelegates } from "./useNewArticlePageCommandDelegates";
import { useNewArticlePreviewEditingSetupBridge } from "./useNewArticlePreviewEditingSetupBridge";
import { useNewArticlePreviewInteractionBinderSetupBridge } from "./useNewArticlePreviewInteractionBinderSetupBridge";
import { useNewArticlePreviewInteractionStateBridge } from "./useNewArticlePreviewInteractionStateBridge";
import { useNewArticleStreamPersistenceActions } from "./useNewArticleStreamPersistenceActions";
import { useNewArticleWriterPreviewStateRefs } from "./useNewArticleWriterPreviewStateRefs";
import { useNewArticleWriterViewBindingBridge } from "./useNewArticleWriterViewBindingBridge";
import { useNewArticlePlanningTemplateBridge } from "./useNewArticlePlanningTemplateBridge";
import { useNewArticleCreationStateBridge } from "./useNewArticleCreationStateBridge";
import { useNewArticlePreviewDisplayBridge } from "./useNewArticlePreviewDisplayBridge";
import { useNewArticlePreviewCommandSetupBridge } from "./useNewArticlePreviewCommandSetupBridge";
import { useNewArticleCreationFlowBridge } from "./useNewArticleCreationFlowBridge";
import { useNewArticleTemplateAssetPreviewActionsBridge } from "./useNewArticleTemplateAssetPreviewActionsBridge";
import { useNewArticlePreviewNavigationFrameBridge } from "./useNewArticlePreviewNavigationFrameBridge";
import { useNewArticlePreviewToolbarWorkbenchBridge } from "./useNewArticlePreviewToolbarWorkbenchBridge";
import { useNewArticleStreamGenerationPreviewBridge } from "./useNewArticleStreamGenerationPreviewBridge";
import { useNewArticlePreviewAutoRefreshBridge } from "./useNewArticlePreviewAutoRefreshBridge";
import { useNewArticlePreviewHistoryBridge } from "./useNewArticlePreviewHistoryBridge";
import { usePreviewLinkRuntime } from "./usePreviewLinkRuntime";
import type { PreviewToolbarLinkRequest } from "./usePreviewToolbarRuntime";
import {
  useNewArticlePageLifecycleBridge,
  type NewArticlePageLifecycleCommands,
} from "./useNewArticlePageLifecycleBridge";
import type { StreamQualityParagraph } from "./streamQualityTypes";
import type { PreviewScrollSyncOptions, StreamEditorMetrics } from "./usePreviewScrollRuntime";

interface PreviewPlanSectionLike {
  [key: string]: unknown;
}

interface InlinePreviewEditingOptions {
  [key: string]: unknown;
}

interface PreviewRefreshScheduleOptions {
  [key: string]: unknown;
  delayMs?: number | undefined;
  force?: boolean | undefined;
}

type PreviewTypographyRuntime = {
  normalizePreviewDocumentHeadingTypography: (html: string) => string;
  normalizePreviewHeadingTypography: (root: unknown) => unknown;
};

function isRuntimeRecord(value: unknown): value is Record<string, unknown> {
  return Boolean(value && typeof value === "object" && !Array.isArray(value));
}

function isStreamEditorMetrics(value: unknown): value is StreamEditorMetrics {
  if (!isRuntimeRecord(value)) return false;
  return Number.isFinite(Number(value["top"])) && Number.isFinite(Number(value["maxScrollTop"]));
}

function isPreviewToolbarLinkRequest(value: unknown): value is PreviewToolbarLinkRequest {
  return isRuntimeRecord(value) && typeof value["initialHref"] === "string" && typeof value["submit"] === "function";
}

export function useNewArticlePageRuntime() {
  const host = useWriterWorkbenchHost();
  const route = useRoute();
  const router = useRouter();
  const refreshShellSession = inject("refreshShellSession", async () => {});
  const shellSession = host ? null : inject("shellSession", null);
  const {
    loading,
    submitting,
    creatingBlankDraft,
    accountSwitching,
    streamSaving,
    qualityChecking,
    postReduceQualityRefreshing,
    humanizingDraft,
    aiTasteMode,
    aiReduceTier,
    publishingFromStream,
    fileList,
    streamEditorRef,
    streamEditorRenderVersion,
    previewFrame,
    qualityOverlayEnabled,
    writerPreviewUiState,
  } = useNewArticleRuntimeState();
  const writerPreviewStateRefs = useNewArticleWriterPreviewStateRefs(writerPreviewUiState);
  const {
    inlineImageRetryingIds,
    planImageEditMode,
    planImageEditParagraphIndex,
    planImageEditPrompt,
    planImageEditSectionIndex,
    planImageEditWidthPercent,
    planImageFileInput,
    planImageRegenerateLoading,
    planImageRegenerateOpen,
    planImageRegenerateTarget,
    planImageReplacementFile,
    planImageReplacementName,
    planImageReplacementPreviewUrl,
    planImageUploadLoading,
    previewAiInstruction,
    previewAiLoading,
    previewAiMode,
    previewAiOpen,
    previewAiSelectedText,
    previewCustomHighlightColor,
    previewCustomQuoteAccentColor,
    previewCustomQuoteBgColor,
    previewCustomTableHeaderColor,
    previewCustomTextColor,
    previewImageAlt,
    previewImageFileInput,
    previewImageLoading,
    previewImageOpen,
    previewImagePreviewName,
    previewImagePreviewUrl,
    previewImagePrompt,
    previewImageUploading,
    previewLargeImageAlt,
    previewLargeImageOpen,
    previewLargeImageSrc,
    previewLinkHref,
    previewLinkOpen,
    previewQuoteAccentEnabled,
    previewTableCols,
    previewTableHeaderColor,
    previewTableOpen,
    previewTableRows,
    previewToolbarBlockValue,
    previewToolbarFontSizeValue,
    previewToolbarPalette,
    workbenchViewMode,
  } = writerPreviewStateRefs;
  const previewOnlyWorkbench = true;
  let shouldAutoScrollStream = false;
  let skipNextRouteLoad = false;
  let streamQualityParagraphsRef = { value: [] as StreamQualityParagraph[] };
  const previewActions = useNewArticlePreviewActionBridge();
  const previewBridge = useNewArticlePreviewBridgeState();
  const {
    closestTemplateAssetPreviewNode,
    getPreviewNodeBlockCount,
    getPreviewNodeIndex,
    isGeneratedTemplateCoverPreviewNode,
    previewNodeKey,
  } = useNewArticlePreviewNodeBridge();
  const lateBoundRuntime = {
    pageCommands: null as NewArticlePageLifecycleCommands | null,
    previewTypography: null as PreviewTypographyRuntime | null,
  };
  const {
    backToComposer,
    bindPreviewInteractions,
    clearInlinePreviewEditing,
    clearPreviewInteractions,
    clearPreviewSelectionFromOutside,
    commitInlinePreviewEdit,
    focusEditorBlockFromPreview,
    freezeCompletedPreviewRefresh,
    handleShellAccountSwitched,
    handleWorkbenchShortcut,
    openTaskDetail,
    resetStream,
    schedulePreviewInlineAutoSave,
    schedulePreviewRefresh,
    schedulePreviewRefreshAfterInlineCommit,
    startInlinePreviewEditing,
    stepClass,
    syncNewArticleRoute,
  } = useNewArticlePageCommandDelegates(() => lateBoundRuntime.pageCommands);
  function syncPreviewToEditorPositionBridge(metrics?: unknown, options: PreviewScrollSyncOptions = {}) {
    return syncPreviewToEditorPosition(isStreamEditorMetrics(metrics) ? metrics : null, options);
  }
  const previewInlineEditingState = previewBridge.inlineEditingState;
  const previewInteractionBindingState = previewBridge.interactionBindingState;

  const previewInlineBlockTags = PREVIEW_INLINE_BLOCK_TAGS;
  const previewInteractiveSelector = PREVIEW_INTERACTIVE_SELECTOR;
  const previewInlineEditableSelector = PREVIEW_INLINE_EDITABLE_SELECTOR;
  const previewOutsideSelectionKeepSelectors = PREVIEW_OUTSIDE_SELECTION_KEEP_SELECTORS;
  const previewLinkRuntime = usePreviewLinkRuntime({
    href: previewLinkHref,
    open: previewLinkOpen,
  });

  const {
    ensurePreviewInteractionStyle,
    ensurePreviewMovableImageBlocks,
    getPreviewDocument,
    normalizeHtmlSourceForEditor,
    previewDropTargetInfo,
    setPreviewFrame,
  } = useNewArticlePreviewFrameBridge({
    previewFrame,
    previewInteractiveSelector,
    getPreviewNodeIndex,
    getPreviewNodeBlockCount,
    isPreviewInlineEditEnabled: () => previewInlineEditEnabled.value,
    normalizePreviewHeadingTypography: (root) =>
      (lateBoundRuntime.previewTypography as PreviewTypographyRuntime).normalizePreviewHeadingTypography(root),
    previewIndexedNodes: () => previewIndexedNodes(),
    getActiveBlockIndex: () => previewActiveHoverState.getActiveBlockIndex(),
    closestTemplateAssetPreviewNode,
    findPreviewNodeForBlock: (index) => findPreviewNodeForBlock(index),
  });
  const {
    applyActivePreviewBlock,
    applyHoverPreviewBlock,
    applyPreviewDropIndicator,
    clearHoverPreviewNode,
    clearIdlePreviewInteractionFrames,
    clearPreviewContextMenu,
    clearPreviewDropIndicator,
    clearPreviewSelectionState,
    clearPreviewToolbar,
    ensurePreviewToolbar,
    openPreviewContextMenu,
    previewActiveHoverState,
    previewSourceTargetNode,
    setActivePreviewNode,
    setHoverPreviewNode,
  } = useNewArticlePreviewInteractionStateBridge({
    getPreviewDocument: () => getPreviewDocument(),
    previewBridge,
    previewInteractiveSelector,
    closestTemplateAssetPreviewNode: (node) => closestTemplateAssetPreviewNode(node),
    getPreviewNodeIndex: (node) => getPreviewNodeIndex(node),
    getPreviewNodeBlockCount: (node) => getPreviewNodeBlockCount(node),
    previewNodeKey: (node) => previewNodeKey(node),
    isGeneratedTemplateCoverPreviewNode: (node) => isGeneratedTemplateCoverPreviewNode(node),
    deleteGeneratedTemplateCoverBlock: (node) => deleteGeneratedTemplateCoverBlock(node),
    deletePreviewBlockAtIndex: (sourceIndex, options) => deletePreviewBlockAtIndex(sourceIndex, options),
    runPreviewToolbarCommand: (command, value) => runPreviewToolbarCommand(command, value),
  });

  const {
    applyHotspotPagination,
    applyHotspotSelection,
    applyTailChoicesFromAccount,
    articleCreationDerivedState,
    form,
    hotspotSelectOptions,
    hotspotSelector,
    payload,
    selectedAccountId,
    selectedHotspot,
    stream,
  } = useNewArticleCreationStateBridge({
    shellSession,
    notify: message,
  });

  if (host) {
    watch(() => [stream.articleTitle, stream.markdown], () => {
      if (!stream.articleId || host.readOnly.value) return;
      if (stream.articleTitle === host.document.value.title && stream.markdown === host.document.value.html) return;
      try {
        host.changed({ title: stream.articleTitle, html: stream.markdown });
      } catch (error) {
        message.error(error instanceof Error ? error.message : "正文无法保存，请撤销刚才的修改。");
      }
    }, { flush: "post" });
  }
  const {
    previewHistory,
    rememberPreviewHistoryBaseline,
    resetPreviewHistory,
    runPreviewRedoCommand,
    runPreviewUndoCommand,
  } = useNewArticlePreviewHistoryBridge({
    stream,
    notify: message,
    previewBridge,
    getPreviewInlineRefresh: () => previewInlineRefresh,
    getPreviewRefresh: () => previewRefresh,
    clearInlinePreviewEditing,
    startInlinePreviewEditing,
    syncPreviewToolbarBlockValue: (node, target) => syncPreviewToolbarBlockValue(node, target),
    restorePreviewToolbarSelection: (node) => restorePreviewToolbarSelection(node),
    rememberPreviewInlineSelection: (node) => rememberPreviewInlineSelection(node),
    focusPreviewEditableNode: (node, options) => focusPreviewEditableNode(node, options),
    schedulePreviewRefreshAfterInlineCommit,
    getStreamEditorScrollMetrics: () => getStreamEditorScrollMetrics(),
    syncPreviewToEditorPosition: syncPreviewToEditorPositionBridge,
  });
  const {
    clearInlineImagesPolling,
    handleStreamEvent: handleStreamEventRaw,
    previewRefresh,
    reconcileStreamState,
    resetStreamTyping,
    startInlineImagesPolling,
    updateInlineImagesState,
    waitForStreamTypingToFinish,
  } = useNewArticleStreamGenerationPreviewBridge({
    stream,
    form,
    syncArticleRoute: (articleId) => syncNewArticleRoute(articleId),
    normalizeHtmlSource: (html, fallbackTitle) => normalizeHtmlSourceForEditor(html, fallbackTitle),
    renderStreamingHtmlFragment: (html) => renderStreamingHtmlFragmentIntoFrame(html),
    setShouldAutoScroll: (value) => {
      shouldAutoScrollStream = Boolean(value);
    },
    schedulePreviewRefresh: (options) => schedulePreviewRefresh(options),
    freezeCompletedPreviewRefresh: () => freezeCompletedPreviewRefresh(),
    getDisplayTitle: () => streamDisplayTitle.value,
    getUseComposedTemplatePreview: () => useComposedTemplatePreview.value,
    shouldSkipInlineImages: () => streamNeedsSync.value,
    shouldSyncCompletedInlineImages: () => !streamNeedsSync.value,
    syncCompletedInlineImages: (options) => syncCompletedStreamFromServer(options),
    incrementStreamEditorRenderVersion: () => {
      streamEditorRenderVersion.value += 1;
    },
  });
  const handleStreamEvent = (event: unknown) =>
    handleStreamEventRaw(event === null || event === undefined || isRuntimeRecord(event) ? event : {});

  const {
    bindStreamEditorScrollBridge,
    cancelPreviewSmoothScroll,
    disposePreviewScrollSync,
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
    scrollPreviewToPlanComponent,
    scrollPreviewToPlanImage,
    scrollPreviewToPlanSection,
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
    bindPreviewSrcdocSync,
    disposePreviewFrameRenderer,
    handlePreviewFrameLoad,
    previewFrameBootDoc,
    renderStreamingHtmlFragmentIntoFrame,
    resetPreviewFrameState,
  } = useNewArticlePreviewNavigationFrameBridge({
    streamEditorRef,
    getPreviewDocument: () => getPreviewDocument(),
    getUseComposedTemplatePreview: () => useComposedTemplatePreview.value,
    getPreviewNodeIndex: (node) => getPreviewNodeIndex(node),
    getHeadingTags: () => previewHeadingTags,
    getInlineBlockTags: () => previewInlineBlockTags,
    previewNodeKey: (node) => previewNodeKey(node),
    isGeneratedTemplateCoverPreviewNode: (node) => isGeneratedTemplateCoverPreviewNode(node),
    setActivePreviewNode: (node) => setActivePreviewNode(node),
    getPlanSections: () => streamContentPlanSections.value as PreviewPlanSectionLike[],
    stream,
    getPreviewNodeBlockCount: (node) => getPreviewNodeBlockCount(node),
    isStreamEditorReady: () => streamEditorReady.value,
    previewActiveHoverState,
    previewBridge,
    previewInteractiveSelector,
    closestTemplateAssetPreviewNode: (node) => closestTemplateAssetPreviewNode(node),
    commitInlinePreviewEdit: () => commitInlinePreviewEdit(),
    rememberPreviewHistoryBaseline,
    clearPreviewImageResizeControls: () => clearPreviewImageResizeControls(),
    clearPreviewDropIndicator: () => clearPreviewDropIndicator(),
    clearPreviewContextMenu: () => clearPreviewContextMenu(),
    setShouldAutoScroll: (value) => {
      shouldAutoScrollStream = Boolean(value);
    },
    schedulePreviewRefresh: (options = {}) => schedulePreviewRefresh(options),
    applyActivePreviewBlock: () => applyActivePreviewBlock(),
    previewFrame,
    getCurrentSrcdoc: () => streamPreviewSrcdoc.value,
    getBlankPreviewDoc: () => blankPreviewDoc.value,
    isStreamingHtml: () => isHtmlStreamMode.value && stream.active,
    fallbackHtmlDocument: (html) => fallbackHtmlDownloadDocument(html),
    lateBoundRuntime,
    clearPreviewToolbar: () => clearPreviewToolbar(),
    applyPendingPreviewScrollRestore: () => applyPendingPreviewScrollRestore(),
    bindPreviewInteractions: (doc) => bindPreviewInteractions(doc),
    applyPreviewQualityMarks: () => applyPreviewQualityMarks(),
    ensurePreviewMovableImageBlocks: (doc) => ensurePreviewMovableImageBlocks(doc),
    notify: message,
  });

  const {
    applyFontSize: applyPreviewFontSize,
    applyHighlightColor: applyPreviewHighlightColor,
    applyListStyle: applyPreviewListStyle,
    applyTextColor: applyPreviewTextColor,
    handleFontSizeChange: handlePreviewFontSizeChange,
    handleHeadingChange: handlePreviewHeadingChange,
    pickQuoteAccent: pickPreviewQuoteAccent,
    pickQuoteAccentEnabled: pickPreviewQuoteAccentEnabled,
    pickQuoteBackground: pickPreviewQuoteBackground,
    pickQuotePreset: pickPreviewQuotePreset,
    pickTableHeaderColor: pickPreviewTableHeaderColor,
    applyPendingPreviewScrollRestore,
    previewInsertTargetCaptureActions,
    previewInsertTargetState,
    previewScrollRestore,
    previewToolbarInteraction,
    queuePreviewScrollRestore,
    restorePreviewAndPageScroll,
    writerResultWheelBridge,
  } = useNewArticlePreviewToolbarWorkbenchBridge({
    stream,
    palette: previewToolbarPalette,
    getInlineEditNode: () => previewBridge.inlineEditNode,
    getActiveBlockIndex: () => previewActiveHoverState.getActiveBlockIndex(),
    rememberInlineSelection: (node) => rememberPreviewInlineSelection(node),
    restoreSelection: (node: unknown) => restorePreviewToolbarSelection(node),
    captureInsertTargetIndex: () => capturePreviewInsertTargetIndex(),
    captureInlineInsertSnapshot: () => capturePreviewInlineInsertSnapshot(),
    previewActions,
    isEnabled: () => previewInlineEditEnabled.value,
    notify: message,
    focusEditableNode: (node: unknown, options: unknown) => focusPreviewEditableNode(node, options),
    runUndo: () => runPreviewUndoCommand(),
    runRedo: () => runPreviewRedoCommand(),
    openImageDialog: () => openPreviewImageDialog(),
    openTablePicker: () => openPreviewTablePicker(),
    copyArticleContent: () => copyStreamArticleContent(),
    downloadArticleContent: () => downloadStreamArticleContent(),
    splitSelectionIntoBlock: (tagName: unknown) => splitPreviewSelectionIntoBlock(tagName),
    setBlockTag: (tagName: unknown) => setPreviewBlockTag(tagName),
    toggleQuoteBlock: () => togglePreviewQuoteBlock(),
    toggleListBlock: (tagName: unknown, listStyle: unknown) =>
      togglePreviewListBlock(String(tagName || ""), String(listStyle || "")),
    applyListStyleToCurrent: (value: unknown) => applyPreviewListStyleToCurrent(String(value || "")),
    applyFontSizeToSelection: (value: unknown) => applyPreviewFontSizeToSelection(String(value || "")),
    applyQuoteBackground: (value: unknown) => applyPreviewQuoteBackground(String(value || "")),
    applyQuoteAccent: (value: unknown) => applyPreviewQuoteAccent(String(value || "")),
    applyQuoteAccentEnabled: (value: unknown) => applyPreviewQuoteAccentEnabled(String(value || "")),
    applyTableCellColor: (value: unknown) => applyPreviewTableCellColor(String(value || "")),
    applyTableHeaderTheme: () => applyPreviewTableHeaderTheme(),
    applyLink: (href: unknown) => applyPreviewLink(String(href || "")),
    unlinkSelection: () => unlinkPreviewSelection(),
    insertDividerAfterCurrent: () => insertPreviewDividerAfterCurrent(),
    toggleInlineCode: () => togglePreviewInlineCode(),
    toggleBlockTag: (tagName: unknown) => togglePreviewBlockTag(String(tagName || "")),
    openAi: (mode: unknown) => openPreviewAi(String(mode || "")),
    requestLinkHref: (request: unknown) =>
      isPreviewToolbarLinkRequest(request) ? previewLinkRuntime.requestLinkHref(request) : false,
    commitInlinePreviewEdit: () => commitInlinePreviewEdit(),
    clearFormatting: () => clearPreviewFormatting(),
    runCommand: (command: unknown, value: unknown) =>
      runPreviewToolbarCommand(
        String(command || ""),
        value === undefined || value === null ? undefined : String(value)
      ),
    applyQuoteStyle: (options: unknown) => applyPreviewQuoteStyle(isRuntimeRecord(options) ? options : {}),
    quoteAccentForBackground: (background: unknown) => quoteAccentForBackground(String(background || "")),
    endSelectInteraction: (options: unknown) => endPreviewToolbarSelectInteraction(options),
    customTextColor: previewCustomTextColor,
    customHighlightColor: previewCustomHighlightColor,
    customQuoteBgColor: previewCustomQuoteBgColor,
    customQuoteAccentColor: previewCustomQuoteAccentColor,
    quoteAccentEnabled: previewQuoteAccentEnabled,
    toolbarFontSizeValue: previewToolbarFontSizeValue,
    tableHeaderThemeValue: TABLE_HEADER_THEME_VALUE,
    getPreviewScrollElement: () => getPreviewScrollElement(),
    cancelPreviewSmoothScroll: () => cancelPreviewSmoothScroll(),
    setPreviewScrollLockUntil,
    setPreviewScrollRatio,
  });

  const {
    articleCreationModeEntries,
    currentWritingModeLabel,
    editingArticleId,
    ensureTemplateSelection,
    filteredTemplateOptions,
    handleTemplateCategoryChange,
    handleTemplateChange,
    isEditingDraft,
    isManualDraft,
    manualDraftOutlineItems,
    previewBlockFormatOptions,
    previewFontSizeOptions,
    previewHeadingTags,
    previewHighlightPresets,
    previewListStyleOptions,
    previewQuoteBgPresetOptions,
    previewQuoteThemeDefaults,
    previewTableHeaderPresets,
    previewTableThemeGradient,
    previewTextColorPresets,
    previewToolbarOptions,
    previewToolbarFontSizeOptions,
    selectedTemplateCategory,
    selectedTemplateOption,
    selectedTemplateThemeColors,
    showStreamSteps,
    streamContentPlan,
    streamContentPlanComponentItems,
    streamContentPlanComponentPlan,
    streamContentPlanHighlights,
    streamContentPlanImageItems,
    streamContentPlanSections,
    streamContentPlanSummaryPoints,
    streamContentPlanVisualPlan,
    streamPlanState,
    templateCategoryOptions,
    templateOptions,
    templateSelection,
    visibleStreamStages,
  } = useNewArticlePlanningTemplateBridge({
    outlineSource: previewInlineEditingState.outlineSource,
    route,
    payload,
    form,
    stream,
    previewToolbarFontSizeValue,
  });
  const {
    applyPreviewFontSizeToSelection,
    applyPreviewLink,
    applyPreviewListStyleToCurrent,
    applyPreviewQuoteAccent,
    applyPreviewQuoteAccentEnabled,
    applyPreviewQuoteBackground,
    applyPreviewQuoteStyle,
    applyPreviewTableCellColor,
    applyPreviewTableHeaderTheme,
    beginPreviewToolbarSelectInteraction,
    cancelPreviewQuoteBlock,
    capturePreviewInlineInsertSnapshot,
    capturePreviewInsertTargetIndex,
    clearPreviewFormatting,
    deleteImageBeforeCaptionInInlineEdit,
    endPreviewToolbarSelectInteraction,
    focusPreviewEditableNode,
    getPreviewSelectedTableCells,
    holdPreviewToolbarFocus,
    insertPreviewDividerAfterCurrent,
    insertPreviewHtmlAfterCurrent,
    insertPreviewHtmlAtTargetIndex,
    insertPreviewImageAtInlineCaret,
    insertPreviewImageAtPendingInlineSnapshot,
    insertPreviewImageByUrl,
    openPreviewImageDialog,
    openPreviewImagePlaceholderDialog,
    openPreviewLargeImageDialog,
    openPreviewToolbarPalette,
    placePreviewCaretFromPointer,
    previewListOptionForStyle,
    previewTypography,
    quoteAccentForBackground,
    rememberPreviewInlineSelection,
    rememberPreviewInsertTargetIndex,
    replaceInlineImageSlotWithGeneratedImage,
    replaceOrInsertPlanImageInSource,
    replacePreviewEditingNode,
    replacePreviewImagePlaceholderAtPendingTarget,
    resolvePreviewInlineActiveCell,
    resolvePreviewInsertTargetIndex,
    restorePreviewToolbarSelection,
    runPreviewToolbarCommand,
    setPreviewBlockTag,
    setPreviewListStyleOnNode,
    splitPreviewSelectionIntoBlock,
    syncPreviewToolbarBlockValue,
    togglePreviewBlockTag,
    togglePreviewInlineCode,
    togglePreviewListBlock,
    togglePreviewQuoteBlock,
    unlinkPreviewSelection,
  } = useNewArticlePreviewCommandSetupBridge({
    previewActions,
    previewBridge,
    insertTargetCaptureActions: previewInsertTargetCaptureActions,
    insertTargetState: previewInsertTargetState,
    toolbarInteraction: previewToolbarInteraction,
    selectedTemplateThemeColors,
    previewQuoteThemeDefaults,
    customQuoteBgColor: previewCustomQuoteBgColor,
    customQuoteAccentColor: previewCustomQuoteAccentColor,
    previewToolbarBlockValue,
    previewToolbarFontSizeValue,
    form,
    stream,
    getHeadingTags: () => previewHeadingTags,
  });
  lateBoundRuntime.previewTypography = previewTypography;
  const {
    blankPreviewDoc,
    currentTemplateAssetError,
    currentTemplateAssetLoading,
    currentTemplateDisplayPack,
    ensureTemplateAssetPack,
    isHtmlStreamMode,
    previewInlineEditEnabled,
    previewToolbarVisible,
    showStream,
    showTemplateAssetPalette,
    streamEditorMaskVisible,
    streamEditorReady,
    streamPreviewDisplayState,
    streamPreviewSrcdoc,
    streamWaitingFirstToken,
    templateAssetLibrary,
    templateAssetPaletteHint,
    useComposedTemplatePreview,
  } = useNewArticlePreviewDisplayBridge({
    stream,
    form,
    isEditingDraft,
    previewOnlyWorkbench,
    selectedTemplateOption,
    bindPreviewSrcdocSync,
  });
  const {
    copyStreamArticleContent,
    downloadStreamArticleContent,
    fallbackHtmlDownloadDocument,
    goToPublishFromStream,
    previewInlineAutoSave,
    previewWorkbenchGlobalEvents,
    previewWorkbenchShortcuts,
    saveStreamDraft: persistStreamDraft,
    streamDisplayTitle,
    streamDocumentState,
    streamNeedsSync,
    streamWordCount,
  } = useNewArticleStreamPersistenceActions({
    stream,
    form,
    streamSaving,
    publishingFromStream,
    selectedTemplateOption,
    currentTemplateDisplayPack,
    isHtmlStreamMode,
    getTableHeaderBackground: () => previewTableThemeGradient.value,
    getPreviewDocument: () => getPreviewDocument(),
    getPreviewWindow: () => previewFrame.value?.contentWindow || null,
    hasActiveInlineEdit: () => Boolean(previewBridge.inlineEditNode),
    commitInlinePreviewEdit: () => commitInlinePreviewEdit(),
    normalizeHtmlSource: (html, fallbackTitle) => normalizeHtmlSourceForEditor(html, fallbackTitle),
    hasMeaningfulContent: hasMeaningfulEditorContent,
    syncNewArticleRoute,
    navigateToPublish: (articleId) => router.push({ path: "/publish", query: { contentItemId: String(articleId) } }),
    getInlineEditNode: () => previewBridge.inlineEditNode,
    getActiveBlockIndex: () => previewActiveHoverState.getActiveBlockIndex(),
    isInlineEditEnabled: () => previewInlineEditEnabled.value,
    isStreamEditorReady: () => streamEditorReady.value,
    shouldShowStream: () => showStream.value,
    hasUndo: () => previewHistory.hasUndo,
    hasRedo: () => previewHistory.hasRedo,
    runUndo: () => runPreviewUndoCommand(),
    runRedo: () => runPreviewRedoCommand(),
    deleteCurrentPreviewSourceBlock: () => deleteCurrentPreviewSourceBlock(),
    clearTemplateAssetDragState: () => clearTemplateAssetDragState(),
    handleAccountSwitched: () => handleShellAccountSwitched(),
    handleWorkbenchShortcut: (event, options) => handleWorkbenchShortcut(event, options),
    clearPreviewSelectionFromOutside: (event) => clearPreviewSelectionFromOutside(event),
    isManualDraft: () => isManualDraft.value,
    notify: message,
  });
  function readDraft() {
    commitInlinePreviewEdit();
    return { title: stream.articleTitle, html: stream.markdown };
  }
  function saveStreamDraft(saveOptions: { silent?: boolean | undefined; syncRoute?: boolean | undefined } = {}) {
    readDraft();
    return persistStreamDraft(saveOptions);
  }
  const previewInlineRefresh = useNewArticlePreviewAutoRefreshBridge({
    hasInlineEditNode: () => Boolean(previewBridge.inlineEditNode),
    isStreamingHtml: () => stream.active && isHtmlStreamMode.value,
    schedulePreviewRefresh: (options) => schedulePreviewRefresh(options),
    previewRefresh,
    getShouldAutoScroll: () => shouldAutoScrollStream,
    setShouldAutoScroll: (value) => {
      shouldAutoScrollStream = value;
    },
    scrollStreamingOutputToBottom,
    isPreviewOnlyWorkbench: () => previewOnlyWorkbench,
    handleStreamEditorScroll,
  });
  const {
    applyPreviewQualityMarks,
    chooseLocalPreviewImage,
    choosePlanImageReplacementFile,
    clearPlanImageReplacementFile,
    clearPreviewImageResizeControls,
    currentPlanImageDraft,
    generatePreviewAiImage,
    insertGeneratedPreviewImage,
    insertPickedPreviewTable,
    openPreviewAi,
    openPreviewImageResizeControls,
    openPreviewTablePicker,
    openPlanImageRegenerateDialog,
    planImageEditingActions,
    previewAiActions,
    previewAiTitle,
    previewImageActions,
    previewTableInsertActions,
    retryInlineImageGeneration,
    runPreviewAi,
    selectPlanImageReplacementFile,
    submitPlanImageEdit,
    switchPlanImageEditMode,
    uploadLocalPreviewImage,
  } = useNewArticlePreviewEditingSetupBridge({
    stream,
    state: writerPreviewStateRefs,
    inlineState: previewInlineEditingState,
    insertTargetState: previewInsertTargetState,
    toolbarInteraction: previewToolbarInteraction,
    previewBridge,
    previewActions,
    previewInlineRefresh,
    previewHistory,
    qualityOverlayEnabled,
    refs: {
      previewCustomQuoteAccentColor,
      previewCustomQuoteBgColor,
      previewCustomTableHeaderColor,
      previewTableHeaderColor,
      previewToolbarFontSizeValue,
      previewQuoteAccentEnabled,
      tableHeaderThemeValue: { value: TABLE_HEADER_THEME_VALUE },
    },
    callbacks: {
      applyPendingPreviewScrollRestore,
      applyPreviewBlockTypography: (node, tagName) => previewTypography.applyPreviewBlockTypography(node, tagName),
      applyPreviewQualityMarks: () => applyPreviewQualityMarks(),
      clearInlinePreviewEditing: (options: InlinePreviewEditingOptions = {}) => clearInlinePreviewEditing(options),
      clearPreviewImageResizeControls: () => clearPreviewImageResizeControls(),
      clearSelectedImageOnlyIndex: () => previewActiveHoverState.setSelectedImageOnlyIndex(null),
      closestTemplateAssetPreviewNode: (node) => closestTemplateAssetPreviewNode(node),
      commitInlinePreviewEdit: () => Boolean(commitInlinePreviewEdit()),
      deleteImageBeforeCaptionInInlineEdit: (target) => Boolean(deleteImageBeforeCaptionInInlineEdit(target)),
      focusPreviewEditableNode: (node, options) => Boolean(focusPreviewEditableNode(node, options)),
      getHeadingTags: () => previewHeadingTags,
      getListStyleOptions: () => previewListStyleOptions,
      getPreviewNodeBlockCount: (node) => getPreviewNodeBlockCount(node),
      getPreviewNodeIndex: (node) => getPreviewNodeIndex(node),
      getPreviewDocument: () => getPreviewDocument(),
      getPreviewScrollElement: () => getPreviewScrollElement(),
      getQualityMarks: () => streamQualityParagraphsRef.value,
      getQuoteBgPresetOptions: () => previewQuoteBgPresetOptions.value,
      getQuoteThemeDefaults: () => previewQuoteThemeDefaults.value,
      getSelectedTableCells: (node) => {
        const cells = getPreviewSelectedTableCells(node);
        return Array.isArray(cells) ? cells.filter(isDomElement).map((cell) => cell as HTMLElement) : [];
      },
      getStreamEditorScrollMetrics: () => getStreamEditorScrollMetrics(),
      getTableThemeGradient: () => previewTableThemeGradient.value,
      insertPreviewHtmlAtTargetIndex: (html, targetIndex, successText) =>
        Boolean(insertPreviewHtmlAtTargetIndex(html as string, targetIndex as number, successText as string)),
      insertPreviewImageByUrl: (url, alt, successText) =>
        Boolean(insertPreviewImageByUrl(url as string, alt as string, successText as string)),
      isInlineEditEnabled: () => previewInlineEditEnabled.value,
      placePreviewCaretFromPointer: (node, options) => Boolean(placePreviewCaretFromPointer(node, options)),
      previewDocSource: () => stream.previewDoc,
      previewNodeKey: (node) => previewNodeKey(node),
      previewSourceBlockHtml: (tagName, innerHtml) => previewTypography.previewSourceBlockHtml(tagName, innerHtml),
      queuePreviewScrollRestore,
      rememberPreviewHistoryBaseline,
      rememberPreviewInlineSelection: (node, target) => Boolean(rememberPreviewInlineSelection(node, target)),
      rememberPreviewInsertTargetIndex: () => rememberPreviewInsertTargetIndex(),
      replaceInlineImageSlotWithGeneratedImage: (slot, imageUrl, imageName) =>
        Boolean(replaceInlineImageSlotWithGeneratedImage(slot, imageUrl as string, imageName as string)),
      replaceOrInsertPlanImageInSource: (image, imageUrl, imageName, promptOverride, options) =>
        Boolean(
          replaceOrInsertPlanImageInSource(
            image,
            imageUrl as string,
            imageName as string,
            promptOverride as string,
            options
          )
        ),
      replacePreviewEditingNode: (tagName, options) => Boolean(replacePreviewEditingNode(tagName, options)),
      resolvePreviewInsertTargetIndex: () => resolvePreviewInsertTargetIndex(),
      resolvePreviewInlineActiveCell: (node, target) => {
        const cell = resolvePreviewInlineActiveCell(node, target);
        return isDomElement(cell) ? cell : null;
      },
      restorePreviewToolbarSelection: (node) => restorePreviewToolbarSelection(node),
      saveStreamDraft,
      schedulePreviewInlineAutoSave: (delayMs) => schedulePreviewInlineAutoSave(delayMs),
      schedulePreviewRefreshAfterInlineCommit: (options: PreviewRefreshScheduleOptions = {}) =>
        schedulePreviewRefreshAfterInlineCommit(options),
      schedulePreviewRefresh: (options: PreviewRefreshScheduleOptions = {}) => schedulePreviewRefresh(options),
      setActivePreviewBlock: (index, options = { nodeKey: "", pointerActive: false }) => {
        previewActiveHoverState.setActivePreviewBlock(index, options);
      },
      setActivePreviewNode: (node) => setActivePreviewNode(node),
      setSplitActivePreviewBlock: (index) => {
        previewActiveHoverState.setActivePreviewBlock(index, { pointerActive: true, apply: false });
      },
      startInlinePreviewEditing: (target, options: InlinePreviewEditingOptions = {}) =>
        startInlinePreviewEditing(target, options),
      syncPreviewToEditorPosition: syncPreviewToEditorPositionBridge,
      syncPreviewToolbarBlockValue: (node, target) => syncPreviewToolbarBlockValue(node, target),
      togglePreviewBlockTag: (tagName) => Boolean(togglePreviewBlockTag(tagName)),
    },
    notify: message,
  });
  const streamQualityState = useStreamQualityState({
    stream,
    aiTasteMode,
    qualityChecking,
    humanizingDraft,
    streamSaving,
    publishingFromStream,
    postReduceQualityRefreshing,
    streamNeedsSync,
    qualityOverlayEnabled,
  });
  streamQualityParagraphsRef = streamQualityState.streamQualityParagraphs;
  const {
    applyQualityPayload,
    streamHasScore,
    streamHumanizeDisabled,
    streamQualityCaption,
    streamQualityCheckDisabled,
    streamQualityDistribution,
    streamQualityHasDistribution,
    streamQualityHumanizer,
    streamQualityModeMatches,
    streamQualityParagraphs,
    streamQualityPercent,
    streamQualitySections,
    streamQualityStale,
    streamQualityUsesLlm,
    streamScoreKicker,
    streamScoreTone,
  } = streamQualityState;
  const {
    articleComposerActions,
    articleCreationFlow,
    load,
    streamEditorLabels,
    streamQualityActions,
    syncCompletedStreamFromServer,
  } = useNewArticleCreationFlowBridge({
    route,
    router,
    payload,
    form,
    stream,
    loading,
    selectedAccountId,
    editingArticleId,
    resetStream,
    normalizeHtmlSource: (html, fallbackTitle) => normalizeHtmlSourceForEditor(html, fallbackTitle),
    applyQualityPayload,
    resetPreviewHistory,
    clearPreviewSelectionState,
    incrementStreamEditorRenderVersion: () => {
      streamEditorRenderVersion.value += 1;
    },
    applyHotspotPagination,
    applyHotspotSelection,
    applyTailChoicesFromAccount,
    ensureTemplateSelection,
    updateInlineImagesState,
    startInlineImagesPolling,
    refreshShellSession,
    shellSession,
    fileList,
    selectedHotspot,
    accountSwitching,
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
    applyPreviewQualityMarks,
    selectedTemplateOption,
    submitting,
    creatingBlankDraft,
    getBlankPreviewDoc: () => blankPreviewDoc.value,
    ensureTemplateAssetPack,
    setSkipNextRouteLoad: (value) => {
      skipNextRouteLoad = value;
    },
    handleStreamEvent,
    waitForStreamTypingToFinish,
    reconcileStreamState,
    streamEditorReady,
    useComposedTemplatePreview,
    workbenchViewMode,
    previewOnlyWorkbench,
    notify: message,
  });
  const {
    clearTemplateAssetDragState,
    insertTemplateAssetHtmlIntoSource,
    previewDragPayload,
    templateAssetPreviewActions,
  } = useNewArticleTemplateAssetPreviewActionsBridge({
    stream,
    streamEditorReady,
    previewBridge,
    previewInlineRefresh,
    previewActiveHoverState,
    capturePreviewInsertTargetIndex: () => capturePreviewInsertTargetIndex(),
    activePreviewDeleteBlockCount: (index) => activePreviewDeleteBlockCount(index),
    clearPreviewDropIndicator: () => clearPreviewDropIndicator(),
    clearInlinePreviewEditing: (options = {}) => clearInlinePreviewEditing(options),
    commitInlinePreviewEdit: () => commitInlinePreviewEdit(),
    rememberPreviewHistoryBaseline,
    setShouldAutoScroll: (value) => {
      shouldAutoScrollStream = Boolean(value);
    },
    schedulePreviewRefresh: (options = {}) => schedulePreviewRefresh(options),
    schedulePreviewRefreshAfterInlineCommit: (options = {}) => schedulePreviewRefreshAfterInlineCommit(options),
    applyActivePreviewBlock: () => applyActivePreviewBlock(),
    syncPreviewToEditorPosition: syncPreviewToEditorPositionBridge,
    getStreamEditorScrollMetrics: () => getStreamEditorScrollMetrics(),
    notify: message,
  });
  useNewArticlePreviewInteractionBinderSetupBridge({
    previewActions,
    previewBridge,
    previewActiveHoverState,
    previewInteractionBindingState,
    previewInteractiveSelector,
    previewInlineEditableSelector,
    previewInlineEditEnabled,
    previewOnlyWorkbench,
    showTemplateAssetPalette,
    streamEditorReady,
    callbacks: {
      applyActivePreviewBlock,
      applyHoverPreviewBlock,
      applyPreviewDropIndicator,
      clearHoverPreviewNode,
      clearIdlePreviewInteractionFrames,
      clearInlinePreviewEditing,
      clearPreviewContextMenu,
      clearPreviewDropIndicator,
      clearPreviewImageResizeControls,
      clearPreviewInteractions,
      clearPreviewMoveBlockState,
      clearPreviewSelectionState,
      clearTemplateAssetDragState,
      closestTemplateAssetPreviewNode,
      commitInlinePreviewEdit,
      deleteActivePreviewBlock,
      deletePreviewImageOnlyAtIndex,
      ensurePreviewInteractionStyle,
      ensurePreviewMovableImageBlocks,
      focusEditorBlockFromPreview,
      handleWorkbenchShortcut,
      insertTemplateAssetHtmlIntoSource,
      movePreviewImageBlock,
      openPreviewContextMenu: (doc: Document, node: Element, event: MouseEvent) => {
        const range = getPreviewInlineRange(node);
        const editable = node.matches(previewInlineEditableSelector) ? node :
          (event.target as Element | null)?.closest?.(previewInlineEditableSelector);
        const actions = editable && node.contains(editable) && editable.textContent?.trim() && !editable.closest('[data-template-block="image"]') ?
          Object.entries(PREVIEW_AI_PRESETS).map(([mode, preset]) => ({ label: preset.label, run: () => {
            if (!previewInlineEditEnabled.value) return;
            startInlinePreviewEditing(editable, { preserveSelection: true, placeCaret: false });
            if (range && editable.contains(range.commonAncestorContainer)) {
              const selection = doc.defaultView?.getSelection();
              selection?.removeAllRanges();
              selection?.addRange(range);
            }
            openPreviewAi(mode);
          } })) : [];
        return openPreviewContextMenu(doc, node, event, { actions });
      },
      openPreviewImagePlaceholderDialog,
      openPreviewLargeImageDialog,
      previewDragPayload,
      previewDropTargetInfo,
      previewMoveBlockPayload,
      previewSourceTargetNode,
      rememberPreviewInlineSelection,
      retryInlineImageGeneration,
      setActivePreviewNode,
      setHoverPreviewNode,
      startInlinePreviewEditing,
      startPreviewMoveBlockDrag,
      syncPreviewToolbarBlockValue,
    },
  });

  const {
    writerStreamActionsProps,
    writerStreamActionsEvents,
    writerMetaCardProps,
    writerMetaCardEvents,
    writerScoreCardProps,
    writerScoreCardEvents,
    writerEditorCardProps,
    writerResultWorkbenchProps,
    writerResultWorkbenchEvents,
    writerPreviewModalsProps,
    writerPreviewModalsEvents,
    articleComposerPanelProps,
    articleComposerPanelEvents,
  } = useNewArticleWriterViewBindingBridge({
    stream,
    form,
    writerPreviewUiState,
    runtimeState: {
      postReduceQualityRefreshing,
      qualityChecking,
      qualityOverlayEnabled,
      humanizingDraft,
      streamEditorRenderVersion,
      streamSaving,
      publishingFromStream,
      creatingBlankDraft,
      fileList,
      submitting,
    },
    derivedState: {
      articleCreationDerivedState,
      streamPlanState,
      templateSelection,
      previewToolbarOptions,
      streamPreviewDisplayState,
      templateAssetLibrary,
      streamDocumentState,
      streamQualityState,
      streamEditorLabels,
      articleCreationModeEntries,
      hotspotSelectOptions,
      previewAiTitle,
    },
    helpers: {
      stepClass,
      setPreviewFrame,
      currentPlanImageDraft,
    },
    actionGroups: {
      hotspotSelector,
      templateSelection,
      articleComposerActions,
      streamQualityActions,
      articleCreationFlow,
      templateAssetPreviewActions,
      planImageEditingActions,
      previewImageActions,
      previewAiActions,
      previewTableInsertActions,
    },
    actions: {
      openTaskDetail,
      backToComposer,
      saveStreamDraft,
      holdPreviewToolbarFocus,
      beginPreviewToolbarSelectInteraction,
      endPreviewToolbarSelectInteraction,
      handlePreviewHeadingChange,
      handlePreviewFontSizeChange,
      runPreviewToolbarCommand,
      openPreviewToolbarPalette,
      applyPreviewTextColor,
      applyPreviewHighlightColor,
      applyPreviewListStyle,
      pickPreviewQuotePreset,
      pickPreviewQuoteBackground,
      pickPreviewQuoteAccent,
      pickPreviewQuoteAccentEnabled,
      pickPreviewTableHeaderColor,
      submitPreviewLinkHref: previewLinkRuntime.submitLinkHref,
      copyStreamArticleContent,
      downloadStreamArticleContent,
      handlePreviewFrameLoad,
      scrollPreviewToPlanImage,
      scrollPreviewToPlanComponent,
      scrollPreviewToPlanSection,
    },
  });

  if (host) {
    watch(() => host.readOnly.value, (locked) => {
      if (locked) clearInlinePreviewEditing({ restore: false });
    });
  }
  useNewArticlePageLifecycleBridge({
    lateBoundRuntime,
    route,
    router,
    stream,
    form,
    stageOrder,
    streamEditorRef,
    useComposedTemplatePreview,
    editingArticleId,
    showStream,
    previewBridge,
    previewActions,
    previewWorkbenchShortcuts,
    previewInlineAutoSave,
    previewInlineRefresh,
    previewActiveHoverState,
    previewRefresh,
    previewScrollRestore,
    previewWorkbenchGlobalEvents,
    writerResultWheelBridge,
    previewOutsideSelectionKeepSelectors,
    shouldSkipNextRouteLoad: () => skipNextRouteLoad,
    setSkipNextRouteLoad: (value) => {
      skipNextRouteLoad = value;
    },
    load,
    bindStreamEditorScrollBridge,
    startStreamEditorScrollPolling,
    clearInlineImagesPolling,
    resetPreviewHistory,
    resetStreamTyping,
    resetScrollSyncState,
    resetPreviewFrameState,
    getPreviewDocument: () => getPreviewDocument(),
    clearPreviewToolbar,
    clearHoverPreviewNode,
    clearPreviewContextMenu,
    clearPreviewImageResizeControls,
    clearPreviewDropIndicator,
    clearPreviewMoveBlockState: (doc?: unknown) => clearPreviewMoveBlockState(doc instanceof Document ? doc : null),
    clearPreviewSelectionState,
    disposePreviewFrameRenderer,
    disposePreviewScrollSync,
    clearPlanImageReplacementFile,
    syncPreviewScrollToRatio,
  });

  return {
    readDraft,
    loading,
    showStream,
    writerStreamActionsProps,
    writerStreamActionsEvents,
    workbenchViewMode,
    previewOnlyWorkbench,
    writerMetaCardProps,
    writerMetaCardEvents,
    writerScoreCardProps,
    writerScoreCardEvents,
    streamEditorRef,
    stream,
    writerEditorCardProps,
    handleStreamEditorScroll,
    writerResultWorkbenchProps,
    writerResultWorkbenchEvents,
    writerPreviewModalsProps,
    writerPreviewModalsEvents,
    planImageFileInput,
    selectPlanImageReplacementFile,
    previewImageFileInput,
    uploadLocalPreviewImage,
    publishingFromStream,
    goToPublishFromStream,
    articleComposerPanelProps,
    articleComposerPanelEvents,
  };
}
