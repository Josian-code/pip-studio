import {
  type PreviewDialogActionsOptions,
  type PreviewDialogActionsResult,
  useNewArticlePreviewDialogActions,
} from "./useNewArticlePreviewDialogActions";
import {
  type PreviewFormattingBridgeOptions,
  useNewArticlePreviewFormattingActions,
} from "./useNewArticlePreviewFormattingActions";
import {
  type PreviewInlineEditingBridgeOptions,
  useNewArticlePreviewInlineEditingActions,
} from "./useNewArticlePreviewInlineEditingActions";
import { useNewArticlePreviewVisualActions } from "./useNewArticlePreviewVisualActions";
import type { ArticleStreamState } from "./articleCreationRuntimeTypes";
import type { PreviewActionBridge } from "./useNewArticlePreviewActionBridge";
import type { useNewArticleWriterPreviewStateRefs } from "./useNewArticleWriterPreviewStateRefs";
import type { usePreviewInsertTargetState } from "./usePreviewWorkbenchRuntime";

type RuntimeCallback = (...args: unknown[]) => unknown;
type RefLike<T = unknown> = {
  value: T;
};
type WriterPreviewStateRefs = ReturnType<typeof useNewArticleWriterPreviewStateRefs>;
type PreviewInsertTargetState = ReturnType<typeof usePreviewInsertTargetState>;

type PreviewEditingSetupCallbacks = {
  applyPendingPreviewScrollRestore: PreviewDialogActionsOptions["applyPendingPreviewScrollRestore"];
  applyPreviewBlockTypography: PreviewFormattingBridgeOptions["applyPreviewBlockTypography"];
  applyPreviewQualityMarks: PreviewInlineEditingBridgeOptions["applyPreviewQualityMarks"];
  clearInlinePreviewEditing: PreviewFormattingBridgeOptions["clearInlinePreviewEditing"];
  clearPreviewImageResizeControls: PreviewInlineEditingBridgeOptions["clearPreviewImageResizeControls"];
  clearSelectedImageOnlyIndex: PreviewInlineEditingBridgeOptions["clearSelectedImageOnlyIndex"];
  closestTemplateAssetPreviewNode: PreviewInlineEditingBridgeOptions["closestTemplateAssetPreviewNode"];
  commitInlinePreviewEdit: () => boolean;
  deleteImageBeforeCaptionInInlineEdit: PreviewInlineEditingBridgeOptions["deleteImageBeforeCaptionInInlineEdit"];
  focusPreviewEditableNode: PreviewFormattingBridgeOptions["focusPreviewEditableNode"];
  getHeadingTags: PreviewFormattingBridgeOptions["getHeadingTags"];
  getInlineEditNode?: (() => HTMLElement | null) | undefined;
  getListStyleOptions: PreviewFormattingBridgeOptions["getListStyleOptions"];
  getPreviewDocument: () => Document | null | undefined;
  getPreviewNodeBlockCount: (node: unknown) => unknown;
  getPreviewNodeIndex: PreviewInlineEditingBridgeOptions["getPreviewNodeIndex"];
  getPreviewScrollElement: PreviewDialogActionsOptions["getPreviewScrollElement"];
  getQualityMarks: NonNullable<import("./streamQualityTypes").PreviewQualityOverlayOptions["getMarks"]>;
  getQuoteBgPresetOptions: PreviewFormattingBridgeOptions["getQuoteBgPresetOptions"];
  getQuoteThemeDefaults: PreviewInlineEditingBridgeOptions["getQuoteThemeDefaults"];
  getSelectedTableCells: PreviewFormattingBridgeOptions["getSelectedTableCells"];
  getStreamEditorScrollMetrics: PreviewFormattingBridgeOptions["getStreamEditorScrollMetrics"];
  getTableThemeGradient: PreviewDialogActionsOptions["getTableThemeGradient"];
  insertPreviewHtmlAtTargetIndex: PreviewDialogActionsOptions["insertPreviewHtmlAtTargetIndex"];
  insertPreviewImageByUrl: PreviewDialogActionsOptions["insertPreviewImageByUrl"];
  isInlineEditEnabled: PreviewInlineEditingBridgeOptions["isInlineEditEnabled"];
  placePreviewCaretFromPointer: PreviewInlineEditingBridgeOptions["placePreviewCaretFromPointer"];
  previewDocSource: NonNullable<import("./streamQualityTypes").PreviewQualityOverlayOptions["previewDocSource"]>;
  previewNodeKey: PreviewInlineEditingBridgeOptions["previewNodeKey"];
  previewSourceBlockHtml: PreviewFormattingBridgeOptions["previewSourceBlockHtml"];
  queuePreviewScrollRestore: PreviewDialogActionsOptions["queuePreviewScrollRestore"];
  rememberPreviewHistoryBaseline: PreviewInlineEditingBridgeOptions["rememberPreviewHistoryBaseline"];
  rememberPreviewInlineSelection: PreviewInlineEditingBridgeOptions["rememberPreviewInlineSelection"];
  rememberPreviewInsertTargetIndex: PreviewDialogActionsOptions["rememberPreviewInsertTargetIndex"];
  replaceInlineImageSlotWithGeneratedImage: PreviewDialogActionsOptions["replaceInlineImageSlotWithGeneratedImage"];
  replaceOrInsertPlanImageInSource: PreviewDialogActionsOptions["replaceOrInsertPlanImageInSource"];
  replacePreviewEditingNode: PreviewFormattingBridgeOptions["replacePreviewEditingNode"];
  resolvePreviewInlineActiveCell: PreviewFormattingBridgeOptions["resolvePreviewInlineActiveCell"];
  resolvePreviewInsertTargetIndex: PreviewDialogActionsOptions["resolvePreviewInsertTargetIndex"];
  restorePreviewToolbarSelection: PreviewInlineEditingBridgeOptions["restorePreviewToolbarSelection"];
  saveStreamDraft: PreviewDialogActionsOptions["saveStreamDraft"];
  schedulePreviewInlineAutoSave: PreviewFormattingBridgeOptions["schedulePreviewInlineAutoSave"];
  schedulePreviewRefresh: import("./useNewArticlePreviewVisualActions").PreviewVisualActionsBridgeOptions["schedulePreviewRefresh"];
  schedulePreviewRefreshAfterInlineCommit: PreviewFormattingBridgeOptions["schedulePreviewRefreshAfterInlineCommit"];
  setActivePreviewBlock: import("./useNewArticlePreviewVisualActions").PreviewVisualActionsBridgeOptions["setActivePreviewBlock"];
  setActivePreviewNode: PreviewInlineEditingBridgeOptions["setActivePreviewNode"];
  setSplitActivePreviewBlock: PreviewFormattingBridgeOptions["setSplitActivePreviewBlock"];
  startInlinePreviewEditing: PreviewFormattingBridgeOptions["startInlinePreviewEditing"];
  syncPreviewToEditorPosition: PreviewFormattingBridgeOptions["syncPreviewToEditorPosition"];
  syncPreviewToolbarBlockValue: PreviewInlineEditingBridgeOptions["syncPreviewToolbarBlockValue"];
  togglePreviewBlockTag: PreviewFormattingBridgeOptions["togglePreviewBlockTag"];
};

type PreviewEditingSetupRefs = Pick<
  WriterPreviewStateRefs,
  | "previewCustomQuoteAccentColor"
  | "previewCustomQuoteBgColor"
  | "previewCustomTableHeaderColor"
  | "previewQuoteAccentEnabled"
  | "previewTableHeaderColor"
  | "previewToolbarFontSizeValue"
> & {
  tableHeaderThemeValue: RefLike<string>;
};

type PreviewEditingSetupBridgeOptions = {
  callbacks: PreviewEditingSetupCallbacks;
  inlineState: PreviewInlineEditingBridgeOptions["inlineState"];
  insertTargetState: PreviewInsertTargetState;
  notify: PreviewDialogActionsOptions["notify"];
  previewActions: PreviewActionBridge;
  previewBridge: {
    inlineEditNode: HTMLElement | null;
  };
  previewHistory: {
    clearTransientRedoHtml: () => void;
  };
  previewInlineRefresh: {
    lockCommit: () => void;
    setCommitLockUntil: (value: number) => void;
  };
  qualityOverlayEnabled: import("./useNewArticlePreviewVisualActions").PreviewVisualActionsBridgeOptions["qualityOverlayEnabled"];
  refs: PreviewEditingSetupRefs;
  state: WriterPreviewStateRefs;
  stream: ArticleStreamState;
  toolbarInteraction: PreviewInlineEditingBridgeOptions["toolbarInteraction"];
};

type PreviewEditingSetupBridgeResult = {
  applyPreviewQualityMarks: RuntimeCallback;
  chooseLocalPreviewImage: RuntimeCallback;
  choosePlanImageReplacementFile: RuntimeCallback;
  clearPlanImageReplacementFile: RuntimeCallback;
  clearPreviewImageResizeControls: RuntimeCallback;
  currentPlanImageDraft: RuntimeCallback;
  generatePreviewAiImage: RuntimeCallback;
  insertGeneratedPreviewImage: RuntimeCallback;
  insertPickedPreviewTable: RuntimeCallback;
  openPlanImageRegenerateDialog: RuntimeCallback;
  openPreviewAi: RuntimeCallback;
  openPreviewImageResizeControls: RuntimeCallback;
  openPreviewTablePicker: RuntimeCallback;
  planImageEditingActions: PreviewDialogActionsResult["planImageEditingActions"];
  previewAiActions: PreviewDialogActionsResult["previewAiActions"];
  previewAiTitle: unknown;
  previewImageActions: PreviewDialogActionsResult["previewImageActions"];
  previewTableInsertActions: PreviewDialogActionsResult["previewTableInsertActions"];
  retryInlineImageGeneration: RuntimeCallback;
  runPreviewAi: RuntimeCallback;
  selectPlanImageReplacementFile: RuntimeCallback;
  submitPlanImageEdit: RuntimeCallback;
  switchPlanImageEditMode: RuntimeCallback;
  uploadLocalPreviewImage: RuntimeCallback;
};

export function useNewArticlePreviewEditingSetupBridge(
  options: PreviewEditingSetupBridgeOptions
): PreviewEditingSetupBridgeResult {
  const {
    callbacks,
    inlineState,
    insertTargetState,
    notify,
    previewActions,
    previewBridge,
    previewHistory,
    previewInlineRefresh,
    qualityOverlayEnabled,
    refs,
    state,
    stream,
    toolbarInteraction,
  } = options;
  const insertPreviewHtmlAtTargetIndex = (html: string, targetIndex: unknown, successText = "内容已插入") =>
    callbacks.insertPreviewHtmlAtTargetIndex(html, targetIndex, successText);

  useNewArticlePreviewInlineEditingActions({
    stream,
    state,
    inlineState,
    toolbarInteraction,
    isInlineEditEnabled: callbacks.isInlineEditEnabled,
    closestTemplateAssetPreviewNode: callbacks.closestTemplateAssetPreviewNode,
    getPreviewNodeIndex: callbacks.getPreviewNodeIndex,
    getPreviewNodeBlockCount: callbacks.getPreviewNodeBlockCount,
    previewNodeKey: callbacks.previewNodeKey,
    setActivePreviewNode: callbacks.setActivePreviewNode,
    rememberPreviewHistoryBaseline: callbacks.rememberPreviewHistoryBaseline,
    clearPreviewImageResizeControls: callbacks.clearPreviewImageResizeControls,
    clearTransientRedoHtml: () => previewHistory.clearTransientRedoHtml(),
    clearSelectedImageOnlyIndex: callbacks.clearSelectedImageOnlyIndex,
    schedulePreviewInlineAutoSave: callbacks.schedulePreviewInlineAutoSave,
    schedulePreviewRefreshAfterInlineCommit: callbacks.schedulePreviewRefreshAfterInlineCommit,
    lockInlineCommit: () => previewInlineRefresh.lockCommit(),
    applyPreviewQualityMarks: callbacks.applyPreviewQualityMarks,
    syncPreviewToolbarBlockValue: callbacks.syncPreviewToolbarBlockValue,
    restorePreviewToolbarSelection: callbacks.restorePreviewToolbarSelection,
    resolvePreviewInlineActiveCell: callbacks.resolvePreviewInlineActiveCell,
    focusPreviewEditableNode: callbacks.focusPreviewEditableNode,
    placePreviewCaretFromPointer: callbacks.placePreviewCaretFromPointer,
    rememberPreviewInlineSelection: callbacks.rememberPreviewInlineSelection,
    deleteImageBeforeCaptionInInlineEdit: callbacks.deleteImageBeforeCaptionInInlineEdit,
    getQuoteThemeDefaults: callbacks.getQuoteThemeDefaults,
    previewActions,
    notify,
  });

  const previewDialogActions = useNewArticlePreviewDialogActions({
    stream,
    state,
    saveStreamDraft: callbacks.saveStreamDraft,
    replaceOrInsertPlanImageInSource: callbacks.replaceOrInsertPlanImageInSource,
    rememberPreviewHistoryBaseline: callbacks.rememberPreviewHistoryBaseline,
    schedulePreviewRefreshAfterInlineCommit: callbacks.schedulePreviewRefreshAfterInlineCommit,
    queuePreviewScrollRestore: callbacks.queuePreviewScrollRestore,
    applyPendingPreviewScrollRestore: callbacks.applyPendingPreviewScrollRestore,
    getPreviewScrollElement: callbacks.getPreviewScrollElement,
    setInlineCommitLockUntil: (value) => previewInlineRefresh.setCommitLockUntil(value),
    insertPreviewImageByUrl: callbacks.insertPreviewImageByUrl,
    replaceInlineImageSlotWithGeneratedImage: callbacks.replaceInlineImageSlotWithGeneratedImage,
    getInlineEditNode: () => previewBridge.inlineEditNode,
    isInlineEditEnabled: callbacks.isInlineEditEnabled,
    focusPreviewEditableNode: callbacks.focusPreviewEditableNode,
    commitInlinePreviewEdit: callbacks.commitInlinePreviewEdit,
    rememberPreviewInsertTargetIndex: callbacks.rememberPreviewInsertTargetIndex,
    resolvePreviewInsertTargetIndex: callbacks.resolvePreviewInsertTargetIndex,
    insertPreviewHtmlAtTargetIndex,
    getTableThemeGradient: callbacks.getTableThemeGradient,
    notify,
  });

  useNewArticlePreviewFormattingActions({
    stream,
    inlineState,
    insertTargetState,
    insertPreviewHtmlAtTargetIndex,
    resolvePreviewInsertTargetIndex: callbacks.resolvePreviewInsertTargetIndex,
    getInlineEditNode: () => previewBridge.inlineEditNode,
    rememberPreviewHistoryBaseline: callbacks.rememberPreviewHistoryBaseline,
    lockInlineCommit: () => previewInlineRefresh.lockCommit(),
    clearInlinePreviewEditing: callbacks.clearInlinePreviewEditing,
    schedulePreviewRefreshAfterInlineCommit: callbacks.schedulePreviewRefreshAfterInlineCommit,
    customQuoteAccentColor: refs.previewCustomQuoteAccentColor,
    customQuoteBgColor: refs.previewCustomQuoteBgColor,
    customTableHeaderColor: refs.previewCustomTableHeaderColor,
    tableHeaderColor: refs.previewTableHeaderColor,
    tableHeaderThemeValue: refs.tableHeaderThemeValue.value,
    getTableThemeGradient: callbacks.getTableThemeGradient,
    rememberPreviewInlineSelection: callbacks.rememberPreviewInlineSelection,
    focusPreviewEditableNode: callbacks.focusPreviewEditableNode,
    getHeadingTags: callbacks.getHeadingTags,
    previewSourceBlockHtml: callbacks.previewSourceBlockHtml,
    applyPreviewBlockTypography: callbacks.applyPreviewBlockTypography,
    syncPreviewToEditorPosition: callbacks.syncPreviewToEditorPosition,
    getStreamEditorScrollMetrics: callbacks.getStreamEditorScrollMetrics,
    setSplitActivePreviewBlock: callbacks.setSplitActivePreviewBlock,
    startInlinePreviewEditing: callbacks.startInlinePreviewEditing,
    toolbarInteraction: toolbarInteraction || {},
    toolbarFontSizeValue: refs.previewToolbarFontSizeValue,
    getListStyleOptions: callbacks.getListStyleOptions,
    getSelectedTableCells: callbacks.getSelectedTableCells,
    resolvePreviewInlineActiveCell: callbacks.resolvePreviewInlineActiveCell,
    replacePreviewEditingNode: callbacks.replacePreviewEditingNode,
    togglePreviewBlockTag: callbacks.togglePreviewBlockTag,
    syncPreviewToolbarBlockValue: callbacks.syncPreviewToolbarBlockValue,
    quoteAccentEnabled: refs.previewQuoteAccentEnabled,
    getQuoteThemeDefaults: callbacks.getQuoteThemeDefaults,
    getQuoteBgPresetOptions: callbacks.getQuoteBgPresetOptions,
    getPreviewNodeBlockCount: callbacks.getPreviewNodeBlockCount,
    schedulePreviewInlineAutoSave: callbacks.schedulePreviewInlineAutoSave,
    clearTransientRedoHtml: () => previewHistory.clearTransientRedoHtml(),
    restorePreviewToolbarSelection: callbacks.restorePreviewToolbarSelection,
    previewActions,
    notify,
  });

  const visualActions = useNewArticlePreviewVisualActions({
    stream,
    state,
    inlineState,
    insertTargetState,
    qualityOverlayEnabled,
    getPreviewDocument: () => callbacks.getPreviewDocument() || null,
    getQualityMarks: callbacks.getQualityMarks,
    previewDocSource: callbacks.previewDocSource,
    getInlineEditNode: () => previewBridge.inlineEditNode,
    getPreviewNodeIndex: callbacks.getPreviewNodeIndex,
    rememberPreviewInsertTargetIndex: callbacks.rememberPreviewInsertTargetIndex,
    resolvePreviewInsertTargetIndex: callbacks.resolvePreviewInsertTargetIndex,
    insertPreviewHtmlAtTargetIndex,
    rememberPreviewInlineSelection: callbacks.rememberPreviewInlineSelection,
    restorePreviewToolbarSelection: callbacks.restorePreviewToolbarSelection,
    commitInlinePreviewEdit: callbacks.commitInlinePreviewEdit,
    clearInlinePreviewEditing: callbacks.clearInlinePreviewEditing,
    rememberPreviewHistoryBaseline: callbacks.rememberPreviewHistoryBaseline,
    schedulePreviewRefreshAfterInlineCommit: callbacks.schedulePreviewRefreshAfterInlineCommit,
    lockInlineCommit: () => previewInlineRefresh.lockCommit(),
    clearTransientRedoHtml: () => previewHistory.clearTransientRedoHtml(),
    setActivePreviewBlock: callbacks.setActivePreviewBlock,
    setInlineCommitLockUntil: (value) => previewInlineRefresh.setCommitLockUntil(value),
    schedulePreviewRefresh: callbacks.schedulePreviewRefresh,
    previewActions,
    notify,
  });

  const runtimeAction =
    (action: unknown): RuntimeCallback =>
    (...args: unknown[]) =>
      typeof action === "function" ? action(...args) : undefined;

  return {
    applyPreviewQualityMarks: runtimeAction(visualActions.applyPreviewQualityMarks),
    chooseLocalPreviewImage: runtimeAction(previewDialogActions.chooseLocalPreviewImage),
    choosePlanImageReplacementFile: runtimeAction(previewDialogActions.choosePlanImageReplacementFile),
    clearPlanImageReplacementFile: runtimeAction(previewDialogActions.clearPlanImageReplacementFile),
    clearPreviewImageResizeControls: runtimeAction(visualActions.clearPreviewImageResizeControls),
    currentPlanImageDraft: runtimeAction(previewDialogActions.currentPlanImageDraft),
    generatePreviewAiImage: runtimeAction(previewDialogActions.generatePreviewAiImage),
    insertGeneratedPreviewImage: runtimeAction(previewDialogActions.insertGeneratedPreviewImage),
    insertPickedPreviewTable: runtimeAction(previewDialogActions.insertPickedPreviewTable),
    openPlanImageRegenerateDialog: runtimeAction(previewDialogActions.openPlanImageRegenerateDialog),
    openPreviewAi: runtimeAction(previewDialogActions.openPreviewAi),
    openPreviewImageResizeControls: runtimeAction(visualActions.openPreviewImageResizeControls),
    openPreviewTablePicker: runtimeAction(previewDialogActions.openPreviewTablePicker),
    planImageEditingActions: previewDialogActions.planImageEditingActions,
    previewAiActions: previewDialogActions.previewAiActions,
    previewAiTitle: previewDialogActions.previewAiTitle,
    previewImageActions: previewDialogActions.previewImageActions,
    previewTableInsertActions: previewDialogActions.previewTableInsertActions,
    retryInlineImageGeneration: runtimeAction(previewDialogActions.retryInlineImageGeneration),
    runPreviewAi: runtimeAction(previewDialogActions.runPreviewAi),
    selectPlanImageReplacementFile: runtimeAction(previewDialogActions.selectPlanImageReplacementFile),
    submitPlanImageEdit: runtimeAction(previewDialogActions.submitPlanImageEdit),
    switchPlanImageEditMode: runtimeAction(previewDialogActions.switchPlanImageEditMode),
    uploadLocalPreviewImage: runtimeAction(previewDialogActions.uploadLocalPreviewImage),
  };
}
