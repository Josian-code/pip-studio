import { usePreviewInlineSelectionState } from "./usePreviewInlineRuntime";
import type { PreviewInlineSelectionStateOptions } from "./usePreviewInlineRuntime";
import { usePreviewQuoteThemeDraftSync } from "./usePreviewQuoteRuntime";
import type { PreviewQuoteThemeDraftSyncOptions } from "./usePreviewQuoteRuntime";
import { useNewArticlePreviewCommandBridge } from "./useNewArticlePreviewCommandBridge";
import type { PreviewCommandBridgeOptions } from "./useNewArticlePreviewCommandBridge";
import { useNewArticlePreviewTypographyBridge } from "./useNewArticlePreviewTypographyBridge";
import type { PreviewTypographyBridgeOptions } from "./useNewArticlePreviewTypographyBridge";
import type { ArticleFormState, ArticleStreamState } from "./articleCreationRuntimeTypes";
import type { PreviewActionBridge } from "./useNewArticlePreviewActionBridge";

type PreviewCommandSetupBridgeOptions = {
  customQuoteAccentColor: NonNullable<PreviewQuoteThemeDraftSyncOptions["customQuoteAccentColor"]>;
  customQuoteBgColor: NonNullable<PreviewQuoteThemeDraftSyncOptions["customQuoteBgColor"]>;
  form: Pick<ArticleFormState, "templateKey" | "templateKind">;
  getHeadingTags: NonNullable<PreviewInlineSelectionStateOptions["getHeadingTags"]>;
  insertTargetCaptureActions: PreviewCommandBridgeOptions["insertTargetCaptureActions"];
  insertTargetState: PreviewCommandBridgeOptions["insertTargetState"];
  previewActions: PreviewActionBridge;
  previewBridge: {
    inlineEditingState: NonNullable<PreviewInlineSelectionStateOptions["state"]>;
    inlineEditNode?: unknown | undefined;
  };
  previewQuoteThemeDefaults: NonNullable<PreviewTypographyBridgeOptions["previewQuoteThemeDefaults"]>;
  previewToolbarBlockValue: PreviewInlineSelectionStateOptions["toolbarBlockValue"];
  previewToolbarFontSizeValue: PreviewInlineSelectionStateOptions["toolbarFontSizeValue"];
  selectedTemplateThemeColors: PreviewTypographyBridgeOptions["selectedTemplateThemeColors"];
  stream: Pick<ArticleStreamState, "previewDoc">;
  toolbarInteraction: NonNullable<PreviewInlineSelectionStateOptions["toolbarInteraction"]> &
    PreviewCommandBridgeOptions["toolbarInteraction"];
};

export function useNewArticlePreviewCommandSetupBridge(options: PreviewCommandSetupBridgeOptions) {
  const {
    customQuoteAccentColor,
    customQuoteBgColor,
    form,
    getHeadingTags,
    insertTargetCaptureActions,
    insertTargetState,
    previewActions,
    previewBridge,
    previewQuoteThemeDefaults,
    previewToolbarBlockValue,
    previewToolbarFontSizeValue,
    selectedTemplateThemeColors = { value: null },
    stream,
    toolbarInteraction,
  } = options;
  const previewCommands = useNewArticlePreviewCommandBridge({
    previewActions,
    insertTargetCaptureActions,
    insertTargetState,
    toolbarInteraction,
    getInlineEditNode: () => previewBridge.inlineEditNode,
    getQuoteThemeAccent: () => previewQuoteThemeDefaults.value?.accent,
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
  } = previewCommands;
  const previewTypography = useNewArticlePreviewTypographyBridge({
    selectedTemplateThemeColors,
    previewQuoteThemeDefaults,
    getHeadingTags,
  });
  usePreviewQuoteThemeDraftSync({
    customQuoteBgColor,
    customQuoteAccentColor,
    getQuoteThemeDefaults: () => previewQuoteThemeDefaults.value || {},
    templateIdentitySource: () => [form.templateKind, form.templateKey],
    previewDocSource: () => stream.previewDoc,
  });
  previewActions.inlineSelectionActions = usePreviewInlineSelectionState({
    state: previewBridge.inlineEditingState,
    toolbarInteraction,
    toolbarBlockValue: previewToolbarBlockValue,
    toolbarFontSizeValue: previewToolbarFontSizeValue,
    getHeadingTags,
  });

  return {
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
    previewCommands,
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
  };
}
