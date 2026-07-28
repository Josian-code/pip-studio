import {
  type PreviewInlineImageCaptionActionsOptions,
  usePreviewInlineImageCaptionActions,
} from "./usePreviewImageRuntime";
import { type PreviewInlineEditingActionsOptions, usePreviewInlineEditingActions } from "./usePreviewInlineRuntime";
import type { ArticleStreamState } from "./articleCreationRuntimeTypes";
import type { PreviewActionBridge } from "./useNewArticlePreviewActionBridge";
import type { useNewArticleWriterPreviewStateRefs } from "./useNewArticleWriterPreviewStateRefs";

type WriterPreviewStateRefs = ReturnType<typeof useNewArticleWriterPreviewStateRefs>;
type PreviewInlineEditingBridgeState = Pick<
  WriterPreviewStateRefs,
  | "previewCustomQuoteAccentColor"
  | "previewCustomQuoteBgColor"
  | "previewCustomTableHeaderColor"
  | "previewQuoteAccentEnabled"
  | "previewToolbarBlockValue"
  | "previewToolbarFontSizeValue"
>;

export type PreviewInlineEditingBridgeOptions = {
  applyPreviewQualityMarks: NonNullable<PreviewInlineEditingActionsOptions["applyPreviewQualityMarks"]>;
  clearPreviewImageResizeControls: NonNullable<
    PreviewInlineImageCaptionActionsOptions["clearPreviewImageResizeControls"]
  >;
  clearSelectedImageOnlyIndex: NonNullable<PreviewInlineImageCaptionActionsOptions["clearSelectedImageOnlyIndex"]>;
  clearTransientRedoHtml: NonNullable<PreviewInlineEditingActionsOptions["clearTransientRedoHtml"]>;
  closestTemplateAssetPreviewNode: NonNullable<PreviewInlineEditingActionsOptions["closestTemplateAssetPreviewNode"]>;
  deleteImageBeforeCaptionInInlineEdit: NonNullable<
    PreviewInlineEditingActionsOptions["deleteImageBeforeCaptionInInlineEdit"]
  >;
  focusPreviewEditableNode: NonNullable<PreviewInlineEditingActionsOptions["focusPreviewEditableNode"]>;
  getPreviewNodeBlockCount: NonNullable<PreviewInlineEditingActionsOptions["getPreviewNodeBlockCount"]>;
  getPreviewNodeIndex: NonNullable<PreviewInlineEditingActionsOptions["getPreviewNodeIndex"]>;
  getQuoteThemeDefaults: NonNullable<PreviewInlineEditingActionsOptions["getQuoteThemeDefaults"]>;
  inlineState: NonNullable<PreviewInlineEditingActionsOptions["state"]>;
  isInlineEditEnabled: NonNullable<PreviewInlineEditingActionsOptions["isInlineEditEnabled"]>;
  lockInlineCommit: NonNullable<PreviewInlineEditingActionsOptions["lockInlineCommit"]>;
  notify: PreviewInlineImageCaptionActionsOptions["notify"];
  placePreviewCaretFromPointer: NonNullable<PreviewInlineEditingActionsOptions["placePreviewCaretFromPointer"]>;
  previewActions: Pick<PreviewActionBridge, "inlineEditingActions" | "inlineImageCaptionActions">;
  previewNodeKey: NonNullable<PreviewInlineEditingActionsOptions["previewNodeKey"]>;
  rememberPreviewHistoryBaseline: NonNullable<PreviewInlineEditingActionsOptions["rememberPreviewHistoryBaseline"]>;
  rememberPreviewInlineSelection: NonNullable<PreviewInlineEditingActionsOptions["rememberPreviewInlineSelection"]>;
  resolvePreviewInlineActiveCell: NonNullable<PreviewInlineEditingActionsOptions["resolvePreviewInlineActiveCell"]>;
  restorePreviewToolbarSelection: NonNullable<PreviewInlineEditingActionsOptions["restorePreviewToolbarSelection"]>;
  schedulePreviewInlineAutoSave: ((delayMs?: unknown) => void) | undefined;
  schedulePreviewRefreshAfterInlineCommit: NonNullable<
    PreviewInlineEditingActionsOptions["schedulePreviewRefreshAfterInlineCommit"]
  >;
  setActivePreviewNode: NonNullable<PreviewInlineEditingActionsOptions["setActivePreviewNode"]>;
  state: PreviewInlineEditingBridgeState;
  stream: ArticleStreamState;
  syncPreviewToolbarBlockValue: NonNullable<PreviewInlineEditingActionsOptions["syncPreviewToolbarBlockValue"]>;
  toolbarInteraction: PreviewInlineEditingActionsOptions["toolbarInteraction"];
};

export function useNewArticlePreviewInlineEditingActions(options: PreviewInlineEditingBridgeOptions) {
  const {
    applyPreviewQualityMarks,
    clearPreviewImageResizeControls,
    clearSelectedImageOnlyIndex,
    clearTransientRedoHtml,
    closestTemplateAssetPreviewNode,
    deleteImageBeforeCaptionInInlineEdit,
    focusPreviewEditableNode,
    getPreviewNodeBlockCount,
    getPreviewNodeIndex,
    getQuoteThemeDefaults,
    inlineState,
    isInlineEditEnabled,
    lockInlineCommit,
    notify,
    placePreviewCaretFromPointer,
    previewActions,
    previewNodeKey,
    rememberPreviewHistoryBaseline,
    rememberPreviewInlineSelection,
    resolvePreviewInlineActiveCell,
    restorePreviewToolbarSelection,
    schedulePreviewInlineAutoSave,
    schedulePreviewRefreshAfterInlineCommit,
    setActivePreviewNode,
    state,
    stream,
    syncPreviewToolbarBlockValue,
    toolbarInteraction,
  } = options;

  previewActions.inlineImageCaptionActions = usePreviewInlineImageCaptionActions({
    stream,
    inlineState,
    rememberPreviewHistoryBaseline,
    clearPreviewImageResizeControls,
    clearTransientRedoHtml,
    clearSelectedImageOnlyIndex,
    rememberPreviewInlineSelection,
    notify,
  });

  previewActions.inlineEditingActions = usePreviewInlineEditingActions({
    stream,
    state: inlineState,
    toolbarInteraction,
    toolbarBlockValue: state.previewToolbarBlockValue,
    toolbarFontSizeValue: state.previewToolbarFontSizeValue,
    customQuoteBgColor: state.previewCustomQuoteBgColor,
    customQuoteAccentColor: state.previewCustomQuoteAccentColor,
    quoteAccentEnabled: state.previewQuoteAccentEnabled,
    customTableHeaderColor: state.previewCustomTableHeaderColor,
    isInlineEditEnabled,
    closestTemplateAssetPreviewNode,
    getPreviewNodeIndex,
    getPreviewNodeBlockCount,
    previewNodeKey,
    setActivePreviewNode,
    rememberPreviewHistoryBaseline,
    schedulePreviewInlineAutoSave,
    schedulePreviewRefreshAfterInlineCommit,
    lockInlineCommit,
    clearTransientRedoHtml,
    applyPreviewQualityMarks,
    syncPreviewToolbarBlockValue,
    restorePreviewToolbarSelection,
    resolvePreviewInlineActiveCell,
    focusPreviewEditableNode,
    placePreviewCaretFromPointer,
    rememberPreviewInlineSelection,
    deleteImageBeforeCaptionInInlineEdit,
    getQuoteThemeDefaults,
  });
}
