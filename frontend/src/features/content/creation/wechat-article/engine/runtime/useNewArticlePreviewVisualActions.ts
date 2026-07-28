import {
  type PreviewGeneratedImageSourceActionsOptions,
  type PreviewImageInsertionActionsOptions,
  type PreviewImageResizeActionsOptions,
  usePreviewGeneratedImageSourceActions,
  usePreviewImageInsertionActions,
  usePreviewImageResizeActions,
} from "./usePreviewImageRuntime";
import type { PreviewQualityOverlayOptions, RefLike } from "./streamQualityTypes";
import { usePreviewQualityOverlayActions } from "./useStreamQualityRuntime";
import type { ArticleStreamState } from "./articleCreationRuntimeTypes";
import type { PreviewActionBridge } from "./useNewArticlePreviewActionBridge";
import type { useNewArticleWriterPreviewStateRefs } from "./useNewArticleWriterPreviewStateRefs";
import type { usePreviewInsertTargetState } from "./usePreviewWorkbenchRuntime";

type WriterPreviewStateRefs = ReturnType<typeof useNewArticleWriterPreviewStateRefs>;
type PreviewInsertTargetState = ReturnType<typeof usePreviewInsertTargetState>;
type PendingImagePlaceholderTarget = {
  sourceIndex: number;
};
type PreviewVisualActionsState = Pick<
  WriterPreviewStateRefs,
  | "previewImageAlt"
  | "previewImageOpen"
  | "previewImagePreviewName"
  | "previewImagePreviewUrl"
  | "previewImagePrompt"
  | "previewLargeImageAlt"
  | "previewLargeImageOpen"
  | "previewLargeImageSrc"
>;

export type PreviewVisualActionsBridgeOptions = {
  clearInlinePreviewEditing: NonNullable<PreviewImageInsertionActionsOptions["clearInlinePreviewEditing"]>;
  clearTransientRedoHtml: NonNullable<PreviewImageInsertionActionsOptions["clearTransientRedoHtml"]>;
  commitInlinePreviewEdit: NonNullable<PreviewImageInsertionActionsOptions["commitInlinePreviewEdit"]>;
  getInlineEditNode: NonNullable<PreviewImageInsertionActionsOptions["getInlineEditNode"]>;
  getPreviewDocument: NonNullable<PreviewQualityOverlayOptions["getPreviewDocument"]>;
  getPreviewNodeIndex: PreviewImageResizeActionsOptions["getPreviewNodeIndex"];
  getQualityMarks: NonNullable<PreviewQualityOverlayOptions["getMarks"]>;
  inlineState: PreviewImageInsertionActionsOptions["inlineState"];
  insertPreviewHtmlAtTargetIndex: NonNullable<PreviewImageInsertionActionsOptions["insertPreviewHtmlAtTargetIndex"]>;
  insertTargetState: PreviewInsertTargetState;
  lockInlineCommit: NonNullable<PreviewImageInsertionActionsOptions["lockInlineCommit"]>;
  notify: PreviewImageInsertionActionsOptions["notify"];
  previewActions: Pick<PreviewActionBridge, "generatedImageSourceActions" | "imageInsertionActions">;
  previewDocSource: NonNullable<PreviewQualityOverlayOptions["previewDocSource"]>;
  qualityOverlayEnabled: RefLike<boolean>;
  rememberPreviewHistoryBaseline: PreviewImageResizeActionsOptions["rememberPreviewHistoryBaseline"];
  rememberPreviewInlineSelection: NonNullable<PreviewImageInsertionActionsOptions["rememberPreviewInlineSelection"]>;
  rememberPreviewInsertTargetIndex: NonNullable<
    PreviewImageInsertionActionsOptions["rememberPreviewInsertTargetIndex"]
  >;
  resolvePreviewInsertTargetIndex: NonNullable<PreviewImageInsertionActionsOptions["resolvePreviewInsertTargetIndex"]>;
  restorePreviewToolbarSelection: NonNullable<PreviewImageInsertionActionsOptions["restorePreviewToolbarSelection"]>;
  schedulePreviewRefresh: PreviewImageResizeActionsOptions["schedulePreviewRefresh"];
  schedulePreviewRefreshAfterInlineCommit: NonNullable<
    PreviewImageInsertionActionsOptions["schedulePreviewRefreshAfterInlineCommit"]
  >;
  setActivePreviewBlock: NonNullable<PreviewImageInsertionActionsOptions["setActivePreviewBlock"]>;
  setInlineCommitLockUntil: PreviewImageResizeActionsOptions["setInlineCommitLockUntil"];
  state: PreviewVisualActionsState;
  stream: ArticleStreamState;
};

function pendingImagePlaceholderTarget(value: unknown): PendingImagePlaceholderTarget | null {
  if (!value || typeof value !== "object") return null;
  const sourceIndex = Number(Reflect.get(value, "sourceIndex"));
  return Number.isFinite(sourceIndex) ? { sourceIndex } : null;
}

export function useNewArticlePreviewVisualActions(options: PreviewVisualActionsBridgeOptions) {
  const {
    clearInlinePreviewEditing,
    clearTransientRedoHtml,
    commitInlinePreviewEdit,
    getInlineEditNode,
    getPreviewDocument,
    getPreviewNodeIndex,
    getQualityMarks,
    inlineState,
    insertPreviewHtmlAtTargetIndex,
    insertTargetState,
    lockInlineCommit,
    notify,
    previewActions,
    previewDocSource,
    qualityOverlayEnabled,
    rememberPreviewHistoryBaseline,
    rememberPreviewInlineSelection,
    rememberPreviewInsertTargetIndex,
    resolvePreviewInsertTargetIndex,
    restorePreviewToolbarSelection,
    schedulePreviewRefresh,
    schedulePreviewRefreshAfterInlineCommit,
    setActivePreviewBlock,
    setInlineCommitLockUntil,
    state,
    stream,
  } = options;

  const { applyPreviewQualityMarks } = usePreviewQualityOverlayActions({
    getPreviewDocument,
    isEnabled: () => Boolean(qualityOverlayEnabled.value),
    getMarks: getQualityMarks,
    previewDocSource,
  });

  const { clearPreviewImageResizeControls, openPreviewImageResizeControls } = usePreviewImageResizeActions({
    stream,
    getPreviewNodeIndex,
    rememberPreviewHistoryBaseline,
    setInlineCommitLockUntil,
    schedulePreviewRefresh,
  });
  const imageInsertTargetState: PreviewImageInsertionActionsOptions["insertTargetState"] = {
    ...insertTargetState,
    getPendingImagePlaceholderTarget: () =>
      pendingImagePlaceholderTarget(insertTargetState.getPendingImagePlaceholderTarget()),
  };

  previewActions.imageInsertionActions = usePreviewImageInsertionActions({
    stream,
    imageState: {
      previewImageOpen: state.previewImageOpen,
      previewImageAlt: state.previewImageAlt,
      previewImagePrompt: state.previewImagePrompt,
      previewImagePreviewUrl: state.previewImagePreviewUrl,
      previewImagePreviewName: state.previewImagePreviewName,
      previewLargeImageOpen: state.previewLargeImageOpen,
      previewLargeImageSrc: state.previewLargeImageSrc,
      previewLargeImageAlt: state.previewLargeImageAlt,
    },
    inlineState,
    insertTargetState: imageInsertTargetState,
    getInlineEditNode,
    getPreviewNodeIndex,
    rememberPreviewInsertTargetIndex,
    resolvePreviewInsertTargetIndex,
    insertPreviewHtmlAtTargetIndex,
    rememberPreviewInlineSelection,
    restorePreviewToolbarSelection,
    commitInlinePreviewEdit,
    clearInlinePreviewEditing,
    rememberPreviewHistoryBaseline,
    schedulePreviewRefreshAfterInlineCommit,
    lockInlineCommit,
    clearTransientRedoHtml,
    setActivePreviewBlock,
    clearPreviewImageResizeControls: () => clearPreviewImageResizeControls(),
    notify,
  });

  previewActions.generatedImageSourceActions = usePreviewGeneratedImageSourceActions({
    stream,
    rememberPreviewHistoryBaseline,
    lockInlineCommit,
    clearInlinePreviewEditing,
    schedulePreviewRefreshAfterInlineCommit,
  });

  return {
    applyPreviewQualityMarks,
    clearPreviewImageResizeControls,
    openPreviewImageResizeControls,
  };
}
