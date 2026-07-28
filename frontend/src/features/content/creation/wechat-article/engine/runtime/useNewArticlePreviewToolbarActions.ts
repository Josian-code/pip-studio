import { usePreviewToolbarCommandActions, usePreviewToolbarHandlers } from "./usePreviewToolbarRuntime";
import type { PreviewToolbarCommandActionsOptions, PreviewToolbarHandlersOptions } from "./usePreviewToolbarRuntime";
import type { PreviewActionBridge } from "./useNewArticlePreviewActionBridge";

type PreviewActionsWithToolbar = Pick<PreviewActionBridge, "toolbarCommandActions">;

export type NewArticlePreviewToolbarActionsOptions = Omit<
  PreviewToolbarCommandActionsOptions,
  "applyFontSize" | "applyListStyle" | "commitEdit"
> &
  PreviewToolbarHandlersOptions & {
    applyFontSizeToSelection?: PreviewToolbarCommandActionsOptions["applyFontSize"] | undefined;
    applyListStyleToCurrent?: PreviewToolbarCommandActionsOptions["applyListStyle"] | undefined;
    commitInlinePreviewEdit?: PreviewToolbarCommandActionsOptions["commitEdit"] | undefined;
    previewActions?: PreviewActionsWithToolbar | undefined;
  };

export function useNewArticlePreviewToolbarActions(options: NewArticlePreviewToolbarActionsOptions) {
  const {
    applyFontSizeToSelection,
    applyListStyleToCurrent,
    applyLink,
    applyQuoteAccent,
    applyQuoteAccentEnabled,
    applyQuoteBackground,
    applyQuoteStyle,
    applyTableCellColor,
    applyTableHeaderTheme,
    clearFormatting,
    closePalette,
    commitInlinePreviewEdit,
    copyArticleContent,
    customHighlightColor,
    customQuoteAccentColor,
    customQuoteBgColor,
    customTextColor,
    downloadArticleContent,
    endSelectInteraction,
    focusEditableNode,
    getInlineEditNode,
    isEnabled,
    insertDividerAfterCurrent,
    notify,
    openAi,
    openImageDialog,
    openTablePicker,
    previewActions,
    quoteAccentEnabled,
    quoteAccentForBackground,
    requestLinkHref,
    restoreSelection,
    runCommand,
    runRedo,
    runUndo,
    setBlockTag,
    splitSelectionIntoBlock,
    tableHeaderThemeValue,
    toggleBlockTag,
    toggleInlineCode,
    toggleListBlock,
    toggleQuoteBlock,
    toolbarFontSizeValue,
    unlinkSelection,
  } = options;

  previewActions!.toolbarCommandActions = usePreviewToolbarCommandActions({
    isEnabled,
    getInlineEditNode,
    notify,
    restoreSelection,
    focusEditableNode,
    runUndo,
    runRedo,
    openImageDialog,
    openTablePicker,
    copyArticleContent,
    downloadArticleContent,
    splitSelectionIntoBlock,
    setBlockTag,
    toggleQuoteBlock,
    toggleListBlock,
    applyListStyle: applyListStyleToCurrent,
    applyFontSize: applyFontSizeToSelection,
    applyLink,
    applyQuoteBackground,
    applyQuoteAccent,
    applyQuoteAccentEnabled,
    applyTableCellColor,
    applyTableHeaderTheme,
    unlinkSelection,
    insertDividerAfterCurrent,
    toggleInlineCode,
    toggleBlockTag,
    openAi,
    requestLinkHref,
    commitEdit: commitInlinePreviewEdit,
    clearFormatting,
  });

  return usePreviewToolbarHandlers({
    runCommand,
    applyQuoteStyle,
    quoteAccentForBackground,
    endSelectInteraction,
    closePalette,
    customTextColor,
    customHighlightColor,
    customQuoteBgColor,
    customQuoteAccentColor,
    quoteAccentEnabled,
    toolbarFontSizeValue,
    tableHeaderThemeValue,
  });
}
