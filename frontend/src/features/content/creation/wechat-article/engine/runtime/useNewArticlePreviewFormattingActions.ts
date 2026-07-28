import { type PreviewBlockFormattingOptions, usePreviewBlockFormattingActions } from "./usePreviewBlockRuntime";
import {
  type PreviewHtmlInsertionActionsOptions,
  type PreviewTextStyleActionsOptions,
  usePreviewHtmlInsertionActions,
  usePreviewTextStyleActions,
} from "./usePreviewEditingRuntime";
import {
  type PreviewInlineFormattingActionsOptions,
  usePreviewInlineFormattingActions,
} from "./usePreviewInlineRuntime";
import { type PreviewQuoteFormattingOptions, usePreviewQuoteFormattingActions } from "./usePreviewQuoteRuntime";
import { type PreviewTableFormattingOptions, usePreviewTableFormattingActions } from "./usePreviewTableRuntime";
import type { ArticleStreamState } from "./articleCreationRuntimeTypes";
import type { PreviewActionBridge } from "./useNewArticlePreviewActionBridge";
import type { RefLike, ToolbarInteractionState } from "./previewInlineTypes";
import { isDomElement } from "../../lib/dom";

type PreviewFormattingAction = (node: Element) => unknown;

interface PreviewInlineEditOptions {
  [key: string]: unknown;
  placeCaret?: boolean | undefined;
}

type PreviewFocusAction = (node: unknown, options?: PreviewInlineEditOptions) => boolean;
type PreviewReplaceAction = (tagName: string, options?: PreviewInlineEditOptions) => boolean;
type PreviewStartInlineEditingAction = (target: Element, options?: PreviewInlineEditOptions) => unknown;
type PreviewFormattingInlineState = NonNullable<PreviewBlockFormattingOptions["inlineState"]> &
  NonNullable<PreviewQuoteFormattingOptions["inlineState"]> &
  NonNullable<PreviewTableFormattingOptions["inlineState"]>;
type PreviewFormattingActionRegistry = Pick<
  PreviewActionBridge,
  | "blockFormattingActions"
  | "htmlInsertionActions"
  | "inlineFormattingActions"
  | "quoteFormattingActions"
  | "tableFormattingActions"
  | "textStyleActions"
>;

export type PreviewFormattingBridgeOptions = {
  applyPreviewBlockTypography: NonNullable<PreviewBlockFormattingOptions["applyPreviewBlockTypography"]>;
  clearInlinePreviewEditing: NonNullable<PreviewHtmlInsertionActionsOptions["clearInlinePreviewEditing"]>;
  clearTransientRedoHtml: NonNullable<PreviewQuoteFormattingOptions["clearTransientRedoHtml"]>;
  customQuoteAccentColor: NonNullable<PreviewQuoteFormattingOptions["customQuoteAccentColor"]>;
  customQuoteBgColor: NonNullable<PreviewQuoteFormattingOptions["customQuoteBgColor"]>;
  customTableHeaderColor: NonNullable<PreviewTableFormattingOptions["customTableHeaderColor"]>;
  focusPreviewEditableNode: PreviewFocusAction;
  getHeadingTags: NonNullable<PreviewBlockFormattingOptions["getHeadingTags"]>;
  getInlineEditNode: () => HTMLElement | null;
  getListStyleOptions: NonNullable<PreviewTextStyleActionsOptions["getListStyleOptions"]>;
  getPreviewNodeBlockCount: NonNullable<PreviewQuoteFormattingOptions["getPreviewNodeBlockCount"]>;
  getQuoteBgPresetOptions: NonNullable<PreviewQuoteFormattingOptions["getQuoteBgPresetOptions"]>;
  getQuoteThemeDefaults: NonNullable<PreviewQuoteFormattingOptions["getQuoteThemeDefaults"]>;
  getSelectedTableCells: NonNullable<PreviewTextStyleActionsOptions["getSelectedTableCells"]>;
  getStreamEditorScrollMetrics: NonNullable<PreviewBlockFormattingOptions["getStreamEditorScrollMetrics"]>;
  getTableThemeGradient: NonNullable<PreviewTableFormattingOptions["getTableThemeGradient"]>;
  inlineState: PreviewFormattingInlineState;
  insertPreviewHtmlAtTargetIndex: NonNullable<PreviewBlockFormattingOptions["insertPreviewHtmlAtTargetIndex"]>;
  insertTargetState: PreviewHtmlInsertionActionsOptions["insertTargetState"];
  lockInlineCommit: NonNullable<PreviewHtmlInsertionActionsOptions["lockInlineCommit"]>;
  notify: PreviewInlineFormattingActionsOptions["notify"] & PreviewTableFormattingOptions["notify"];
  previewActions: PreviewFormattingActionRegistry;
  previewSourceBlockHtml: NonNullable<PreviewBlockFormattingOptions["previewSourceBlockHtml"]>;
  quoteAccentEnabled: NonNullable<PreviewInlineFormattingActionsOptions["quoteAccentEnabled"]>;
  rememberPreviewHistoryBaseline: NonNullable<PreviewHtmlInsertionActionsOptions["rememberPreviewHistoryBaseline"]>;
  rememberPreviewInlineSelection: NonNullable<PreviewInlineFormattingActionsOptions["rememberPreviewInlineSelection"]>;
  replacePreviewEditingNode: PreviewReplaceAction;
  resolvePreviewInsertTargetIndex: NonNullable<PreviewBlockFormattingOptions["resolvePreviewInsertTargetIndex"]>;
  resolvePreviewInlineActiveCell: NonNullable<PreviewInlineEditingCellResolver>;
  restorePreviewToolbarSelection: NonNullable<PreviewInlineFormattingActionsOptions["restorePreviewToolbarSelection"]>;
  schedulePreviewInlineAutoSave: NonNullable<PreviewQuoteFormattingOptions["schedulePreviewInlineAutoSave"]>;
  schedulePreviewRefreshAfterInlineCommit: NonNullable<
    PreviewHtmlInsertionActionsOptions["schedulePreviewRefreshAfterInlineCommit"]
  >;
  setSplitActivePreviewBlock: NonNullable<PreviewBlockFormattingOptions["setSplitActivePreviewBlock"]>;
  startInlinePreviewEditing: PreviewStartInlineEditingAction;
  stream: ArticleStreamState;
  syncPreviewToEditorPosition: NonNullable<PreviewBlockFormattingOptions["syncPreviewToEditorPosition"]>;
  syncPreviewToolbarBlockValue: NonNullable<PreviewTextStyleActionsOptions["syncPreviewToolbarBlockValue"]>;
  tableHeaderColor: NonNullable<PreviewTableFormattingOptions["tableHeaderColor"]>;
  tableHeaderThemeValue: PreviewTableFormattingOptions["tableHeaderThemeValue"];
  toolbarFontSizeValue: NonNullable<PreviewTextStyleActionsOptions["toolbarFontSizeValue"]>;
  toolbarInteraction: ToolbarInteractionState;
  togglePreviewBlockTag: NonNullable<PreviewTextStyleActionsOptions["togglePreviewBlockTag"]>;
};

type PreviewInlineEditingCellResolver = (node?: unknown, target?: unknown) => Element | null;

function isPreviewFormattingAction(value: unknown): value is PreviewFormattingAction {
  return typeof value === "function";
}

function asHtmlElement(node: unknown): HTMLElement | null {
  return isDomElement(node) ? (node as HTMLElement) : null;
}

function clearTableFormattingFromRegistry(previewActions: PreviewFormattingActionRegistry, node: Element): boolean {
  const clearTableFormatting = previewActions.tableFormattingActions?.["clearTableFormatting"];
  return isPreviewFormattingAction(clearTableFormatting) ? Boolean(clearTableFormatting(node)) : false;
}

export function useNewArticlePreviewFormattingActions(options: PreviewFormattingBridgeOptions) {
  const {
    applyPreviewBlockTypography,
    clearInlinePreviewEditing,
    clearTransientRedoHtml,
    customQuoteAccentColor,
    customQuoteBgColor,
    customTableHeaderColor,
    focusPreviewEditableNode,
    getHeadingTags,
    getInlineEditNode,
    getListStyleOptions,
    getPreviewNodeBlockCount,
    getQuoteBgPresetOptions,
    getQuoteThemeDefaults,
    getSelectedTableCells,
    getStreamEditorScrollMetrics,
    getTableThemeGradient,
    inlineState,
    insertPreviewHtmlAtTargetIndex,
    insertTargetState,
    lockInlineCommit,
    notify,
    previewActions,
    previewSourceBlockHtml,
    quoteAccentEnabled,
    rememberPreviewHistoryBaseline,
    rememberPreviewInlineSelection,
    replacePreviewEditingNode,
    resolvePreviewInsertTargetIndex,
    resolvePreviewInlineActiveCell,
    restorePreviewToolbarSelection,
    schedulePreviewInlineAutoSave,
    schedulePreviewRefreshAfterInlineCommit,
    setSplitActivePreviewBlock,
    stream,
    syncPreviewToEditorPosition,
    syncPreviewToolbarBlockValue,
    tableHeaderColor,
    tableHeaderThemeValue,
    toolbarFontSizeValue,
    toolbarInteraction,
    togglePreviewBlockTag,
    startInlinePreviewEditing,
  } = options;
  const syncPreviewToolbarBlockValueFromElement = (node: Element, target?: unknown) => {
    const element = asHtmlElement(node);
    if (element) syncPreviewToolbarBlockValue(element, target);
  };
  const previewSourceBlockHtmlFromUnknown = (tagName: string, innerHtml: unknown) =>
    previewSourceBlockHtml(tagName, String(innerHtml || ""));

  previewActions.htmlInsertionActions = usePreviewHtmlInsertionActions({
    stream,
    insertTargetState: insertTargetState || {},
    getInlineEditNode,
    rememberPreviewHistoryBaseline,
    lockInlineCommit,
    clearInlinePreviewEditing,
    schedulePreviewRefreshAfterInlineCommit,
    notify,
  });

  previewActions.tableFormattingActions = usePreviewTableFormattingActions({
    inlineState,
    customTableHeaderColor,
    tableHeaderColor,
    tableHeaderThemeValue,
    getInlineEditNode,
    getTableThemeGradient,
    rememberPreviewInlineSelection,
    focusPreviewEditableNode,
    notify,
  });

  previewActions.blockFormattingActions = usePreviewBlockFormattingActions({
    stream,
    inlineState,
    getInlineEditNode,
    getHeadingTags,
    previewSourceBlockHtml: previewSourceBlockHtmlFromUnknown,
    applyPreviewBlockTypography,
    rememberPreviewHistoryBaseline,
    lockInlineCommit,
    clearInlinePreviewEditing,
    insertPreviewHtmlAtTargetIndex,
    resolvePreviewInsertTargetIndex,
    schedulePreviewRefreshAfterInlineCommit,
    syncPreviewToEditorPosition,
    syncPreviewToolbarBlockValue: syncPreviewToolbarBlockValueFromElement,
    getStreamEditorScrollMetrics,
    setSplitActivePreviewBlock,
    startInlinePreviewEditing,
  });

  previewActions.textStyleActions = usePreviewTextStyleActions({
    toolbarInteraction,
    toolbarFontSizeValue,
    getInlineEditNode,
    getListStyleOptions,
    getSelectedTableCells,
    resolvePreviewInlineActiveCell: (node) => asHtmlElement(resolvePreviewInlineActiveCell(node)),
    replacePreviewEditingNode,
    togglePreviewBlockTag,
    rememberPreviewInlineSelection,
    syncPreviewToolbarBlockValue,
    focusPreviewEditableNode,
  });

  previewActions.quoteFormattingActions = usePreviewQuoteFormattingActions({
    stream,
    inlineState,
    customQuoteBgColor,
    customQuoteAccentColor,
    quoteAccentEnabled,
    getInlineEditNode,
    getQuoteThemeDefaults,
    getQuoteBgPresetOptions,
    getPreviewNodeBlockCount,
    replacePreviewEditingNode,
    previewSourceBlockHtml: previewSourceBlockHtmlFromUnknown,
    rememberPreviewInlineSelection,
    focusPreviewEditableNode,
    clearInlinePreviewEditing,
    rememberPreviewHistoryBaseline,
    schedulePreviewInlineAutoSave,
    schedulePreviewRefreshAfterInlineCommit,
    clearTransientRedoHtml,
  });

  previewActions.inlineFormattingActions = usePreviewInlineFormattingActions({
    quoteAccentEnabled,
    getInlineEditNode,
    getHeadingTags,
    clearTableFormatting: (node) => clearTableFormattingFromRegistry(previewActions, node),
    replacePreviewEditingNode,
    restorePreviewToolbarSelection,
    rememberPreviewInlineSelection,
    focusPreviewEditableNode,
    notify,
  });
}
