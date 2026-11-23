import { type InlineImageRetryActionsOptions, useInlineImageRetryActions } from "./useInlineImagesRuntime";
import { type UsePlanImageEditingActionsOptions, usePlanImageEditingActions } from "./usePlanImageEditingActions";
import { type PreviewAiActionsOptions, usePreviewAiActions } from "./usePreviewEditingRuntime";
import { type PreviewImageActionsOptions, usePreviewImageActions } from "./usePreviewImageRuntime";
import { type PreviewTableInsertOptions, usePreviewTableInsertActions } from "./usePreviewTableRuntime";
import type { ArticleStreamState } from "./articleCreationRuntimeTypes";
import type { useNewArticleWriterPreviewStateRefs } from "./useNewArticleWriterPreviewStateRefs";

type WriterPreviewStateRefs = ReturnType<typeof useNewArticleWriterPreviewStateRefs>;
type PreviewDialogActionsState = Pick<
  WriterPreviewStateRefs,
  | "inlineImageRetryingIds"
  | "planImageEditMode"
  | "planImageEditParagraphIndex"
  | "planImageEditPrompt"
  | "planImageEditSectionIndex"
  | "planImageEditWidthPercent"
  | "planImageFileInput"
  | "planImageRegenerateLoading"
  | "planImageRegenerateOpen"
  | "planImageRegenerateTarget"
  | "planImageReplacementFile"
  | "planImageReplacementName"
  | "planImageReplacementPreviewUrl"
  | "planImageUploadLoading"
  | "previewAiInstruction"
  | "previewAiLoading"
  | "previewAiMode"
  | "previewAiOpen"
  | "previewAiSelectedText"
  | "previewCustomTableHeaderColor"
  | "previewImageAlt"
  | "previewImageFileInput"
  | "previewImageLoading"
  | "previewImageOpen"
  | "previewImagePreviewName"
  | "previewImagePreviewUrl"
  | "previewImagePrompt"
  | "previewImageUploading"
  | "previewTableCols"
  | "previewTableHeaderColor"
  | "previewTableOpen"
  | "previewTableRows"
>;

export type PreviewDialogActionsOptions = {
  applyPendingPreviewScrollRestore: UsePlanImageEditingActionsOptions["applyPendingPreviewScrollRestore"];
  commitInlinePreviewEdit: NonNullable<PreviewAiActionsOptions["commitInlinePreviewEdit"]>;
  focusPreviewEditableNode: NonNullable<PreviewAiActionsOptions["focusPreviewEditableNode"]>;
  getInlineEditNode: NonNullable<PreviewAiActionsOptions["getInlineEditNode"]>;
  getPreviewScrollElement: UsePlanImageEditingActionsOptions["getPreviewScrollElement"];
  getTableThemeGradient: NonNullable<PreviewTableInsertOptions["getTableThemeGradient"]>;
  insertPreviewHtmlAtTargetIndex: NonNullable<PreviewTableInsertOptions["insertPreviewHtmlAtTargetIndex"]>;
  insertPreviewImageByUrl: NonNullable<PreviewImageActionsOptions["insertPreviewImageByUrl"]>;
  isInlineEditEnabled: NonNullable<PreviewAiActionsOptions["isInlineEditEnabled"]>;
  notify: UsePlanImageEditingActionsOptions["notify"];
  queuePreviewScrollRestore: UsePlanImageEditingActionsOptions["queuePreviewScrollRestore"];
  rememberPreviewHistoryBaseline: UsePlanImageEditingActionsOptions["rememberPreviewHistoryBaseline"];
  rememberPreviewInsertTargetIndex: NonNullable<PreviewTableInsertOptions["rememberPreviewInsertTargetIndex"]>;
  replaceInlineImageSlotWithGeneratedImage: InlineImageRetryActionsOptions["replaceInlineImageSlotWithGeneratedImage"];
  replaceOrInsertPlanImageInSource: UsePlanImageEditingActionsOptions["replaceOrInsertPlanImageInSource"];
  resolvePreviewInsertTargetIndex: NonNullable<PreviewTableInsertOptions["resolvePreviewInsertTargetIndex"]>;
  saveStreamDraft: (options: { silent: boolean; syncRoute?: boolean }) => Promise<unknown>;
  schedulePreviewRefreshAfterInlineCommit: UsePlanImageEditingActionsOptions["schedulePreviewRefreshAfterInlineCommit"];
  setInlineCommitLockUntil: UsePlanImageEditingActionsOptions["setInlineCommitLockUntil"];
  state: PreviewDialogActionsState;
  stream: ArticleStreamState;
};

type PlanImageEditingActions = ReturnType<typeof usePlanImageEditingActions>;
type PreviewAiActions = ReturnType<typeof usePreviewAiActions>;
type PreviewImageActions = ReturnType<typeof usePreviewImageActions>;
type PreviewTableInsertActions = ReturnType<typeof usePreviewTableInsertActions>;
type InlineImageRetryActions = ReturnType<typeof useInlineImageRetryActions>;

export type PreviewDialogActionsResult = PlanImageEditingActions &
  PreviewAiActions &
  PreviewImageActions &
  PreviewTableInsertActions & {
    planImageEditingActions: PlanImageEditingActions;
    previewAiActions: PreviewAiActions;
    previewImageActions: PreviewImageActions;
    previewTableInsertActions: PreviewTableInsertActions;
    retryInlineImageGeneration: InlineImageRetryActions["retryInlineImageGeneration"];
  };

export function useNewArticlePreviewDialogActions(options: PreviewDialogActionsOptions): PreviewDialogActionsResult {
  const {
    applyPendingPreviewScrollRestore,
    commitInlinePreviewEdit,
    focusPreviewEditableNode,
    getInlineEditNode,
    getPreviewScrollElement,
    getTableThemeGradient,
    insertPreviewHtmlAtTargetIndex,
    insertPreviewImageByUrl,
    isInlineEditEnabled,
    notify,
    queuePreviewScrollRestore,
    rememberPreviewHistoryBaseline,
    rememberPreviewInsertTargetIndex,
    replaceInlineImageSlotWithGeneratedImage,
    replaceOrInsertPlanImageInSource,
    resolvePreviewInsertTargetIndex,
    saveStreamDraft,
    schedulePreviewRefreshAfterInlineCommit,
    setInlineCommitLockUntil,
    state,
    stream,
  } = options;
  const saveStreamDraftSafe = (saveOptions: { silent: boolean; syncRoute?: boolean }) =>
    saveStreamDraft(saveOptions) ?? Promise.resolve(false);

  const planImageEditingActions = usePlanImageEditingActions({
    stream,
    state: {
      planImageFileInput: state.planImageFileInput,
      planImageRegenerateOpen: state.planImageRegenerateOpen,
      planImageRegenerateLoading: state.planImageRegenerateLoading,
      planImageUploadLoading: state.planImageUploadLoading,
      planImageRegenerateTarget: state.planImageRegenerateTarget,
      planImageEditMode: state.planImageEditMode,
      planImageEditSectionIndex: state.planImageEditSectionIndex,
      planImageEditParagraphIndex: state.planImageEditParagraphIndex,
      planImageEditPrompt: state.planImageEditPrompt,
      planImageEditWidthPercent: state.planImageEditWidthPercent,
      planImageReplacementFile: state.planImageReplacementFile,
      planImageReplacementPreviewUrl: state.planImageReplacementPreviewUrl,
      planImageReplacementName: state.planImageReplacementName,
    },
    saveStreamDraft: saveStreamDraftSafe,
    replaceOrInsertPlanImageInSource,
    rememberPreviewHistoryBaseline,
    schedulePreviewRefreshAfterInlineCommit,
    queuePreviewScrollRestore,
    applyPendingPreviewScrollRestore,
    getPreviewScrollElement,
    setInlineCommitLockUntil,
    notify,
  });

  const previewImageActions = usePreviewImageActions({
    stream,
    getTargetIndex: resolvePreviewInsertTargetIndex,
    state: {
      previewImageFileInput: state.previewImageFileInput,
      previewImageOpen: state.previewImageOpen,
      previewImageAlt: state.previewImageAlt,
      previewImagePrompt: state.previewImagePrompt,
      previewImagePreviewUrl: state.previewImagePreviewUrl,
      previewImagePreviewName: state.previewImagePreviewName,
      previewImageLoading: state.previewImageLoading,
      previewImageUploading: state.previewImageUploading,
    },
    insertPreviewImageByUrl,
    notify,
  });

  const { retryInlineImageGeneration } = useInlineImageRetryActions({
    stream,
    retryingIds: state.inlineImageRetryingIds,
    replaceInlineImageSlotWithGeneratedImage,
    saveStreamDraft: saveStreamDraftSafe,
    notify,
  });

  const previewAiActions = usePreviewAiActions({
    stream,
    state: {
      previewAiOpen: state.previewAiOpen,
      previewAiLoading: state.previewAiLoading,
      previewAiMode: state.previewAiMode,
      previewAiInstruction: state.previewAiInstruction,
      previewAiSelectedText: state.previewAiSelectedText,
    },
    getInlineEditNode,
    isInlineEditEnabled,
    focusPreviewEditableNode,
    commitInlinePreviewEdit,
    notify,
  });

  const previewTableInsertActions = usePreviewTableInsertActions({
    state: {
      previewTableOpen: state.previewTableOpen,
      previewTableRows: state.previewTableRows,
      previewTableCols: state.previewTableCols,
      previewTableHeaderColor: state.previewTableHeaderColor,
      previewCustomTableHeaderColor: state.previewCustomTableHeaderColor,
    },
    rememberPreviewInsertTargetIndex,
    resolvePreviewInsertTargetIndex,
    insertPreviewHtmlAtTargetIndex,
    getTableThemeGradient,
  });

  return {
    ...planImageEditingActions,
    ...previewAiActions,
    ...previewImageActions,
    ...previewTableInsertActions,
    planImageEditingActions,
    previewAiActions,
    previewImageActions,
    previewTableInsertActions,
    retryInlineImageGeneration,
  };
}
