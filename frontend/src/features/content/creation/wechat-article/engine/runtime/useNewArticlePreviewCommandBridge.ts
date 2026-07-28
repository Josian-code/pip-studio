import type { PreviewActionBridge } from "./useNewArticlePreviewActionBridge";

type PreviewInsertTargetCaptureActions = {
  captureInlineInsertSnapshot: () => unknown;
  captureInsertTargetIndex: () => unknown;
};

type PreviewInsertTargetState = {
  rememberInsertTargetIndex: () => unknown;
  resolveInsertTargetIndex: () => unknown;
};

type PreviewToolbarInteraction = {
  beginSelectInteraction: () => void;
  endSelectInteraction: {
    bivarianceHack(options?: unknown): void;
  }["bivarianceHack"];
  holdFocus: () => void;
  openPalette: {
    bivarianceHack(name: unknown): void;
  }["bivarianceHack"];
};

export type PreviewCommandBridgeOptions = {
  getQuoteThemeAccent?: (() => unknown) | undefined;
  getInlineEditNode?: (() => unknown) | undefined;
  insertTargetCaptureActions: PreviewInsertTargetCaptureActions;
  insertTargetState: PreviewInsertTargetState;
  previewActions: PreviewActionBridge;
  toolbarInteraction: PreviewToolbarInteraction;
};

function withFalseFallback(value: unknown) {
  return value || false;
}

export function useNewArticlePreviewCommandBridge(options: PreviewCommandBridgeOptions) {
  const previewActions = options.previewActions;
  const insertTargetCaptureActions = options.insertTargetCaptureActions;
  const insertTargetState = options.insertTargetState;
  const toolbarInteraction = options.toolbarInteraction;
  const getInlineEditNode = options.getInlineEditNode || (() => null);
  const getQuoteThemeAccent = options.getQuoteThemeAccent || (() => "");

  function deleteImageBeforeCaptionInInlineEdit(target: unknown) {
    return withFalseFallback(previewActions.inlineImageCaptionActions?.["deleteImageBeforeCaption"]?.(target));
  }

  function placePreviewCaretFromPointer(node: unknown, caretOptions: unknown = {}) {
    return withFalseFallback(
      previewActions.inlineSelectionActions?.["placePreviewCaretFromPointer"]?.(node, caretOptions)
    );
  }

  function focusPreviewEditableNode(node: unknown, focusOptions: unknown = {}) {
    return withFalseFallback(previewActions.inlineSelectionActions?.["focusPreviewEditableNode"]?.(node, focusOptions));
  }

  function syncPreviewToolbarBlockValue(node: unknown = getInlineEditNode(), target: unknown = null) {
    previewActions.inlineSelectionActions?.["syncPreviewToolbarBlockValue"]?.(node, target);
  }

  function capturePreviewInlineInsertSnapshot() {
    return insertTargetCaptureActions.captureInlineInsertSnapshot();
  }

  function capturePreviewInsertTargetIndex() {
    return insertTargetCaptureActions.captureInsertTargetIndex();
  }

  function rememberPreviewInsertTargetIndex() {
    return insertTargetState.rememberInsertTargetIndex();
  }

  function resolvePreviewInsertTargetIndex() {
    return insertTargetState.resolveInsertTargetIndex();
  }

  function resolvePreviewInlineActiveCell(node: unknown = getInlineEditNode(), target: unknown = null) {
    return previewActions.inlineSelectionActions?.["resolvePreviewInlineActiveCell"]?.(node, target) || null;
  }

  function rememberPreviewInlineSelection(node: unknown = getInlineEditNode(), target: unknown = null) {
    return withFalseFallback(previewActions.inlineSelectionActions?.["rememberPreviewInlineSelection"]?.(node, target));
  }

  function splitPreviewSelectionIntoBlock(nextTagName: unknown) {
    return withFalseFallback(previewActions.blockFormattingActions?.["splitSelectionIntoBlock"]?.(nextTagName));
  }

  function replacePreviewEditingNode(nextTagName: unknown, replaceOptions: unknown = {}) {
    return withFalseFallback(
      previewActions.blockFormattingActions?.["replaceEditingNode"]?.(nextTagName, replaceOptions)
    );
  }

  function togglePreviewBlockTag(tagName: unknown) {
    return withFalseFallback(previewActions.blockFormattingActions?.["toggleBlockTag"]?.(tagName));
  }

  function setPreviewBlockTag(tagName: unknown) {
    return withFalseFallback(previewActions.blockFormattingActions?.["setBlockTag"]?.(tagName));
  }

  function insertPreviewDividerAfterCurrent() {
    return withFalseFallback(previewActions.blockFormattingActions?.["insertDividerAfterCurrent"]?.());
  }

  function insertPreviewHtmlAtTargetIndex(insertedHtml: unknown, targetIndex: unknown, successText = "内容已插入") {
    return withFalseFallback(
      previewActions.htmlInsertionActions?.["insertAtTargetIndex"]?.(insertedHtml, targetIndex, successText)
    );
  }

  function insertPreviewHtmlAfterCurrent(insertedHtml: unknown, successText = "内容已插入") {
    return withFalseFallback(previewActions.htmlInsertionActions?.["insertAfterCurrent"]?.(insertedHtml, successText));
  }

  function openPreviewImageDialog() {
    return withFalseFallback(previewActions.imageInsertionActions?.["openPreviewImageDialog"]?.());
  }

  function openPreviewImagePlaceholderDialog(block: unknown) {
    return withFalseFallback(previewActions.imageInsertionActions?.["openPreviewImagePlaceholderDialog"]?.(block));
  }

  function replacePreviewImagePlaceholderAtPendingTarget(url: unknown, alt: unknown, successText = "图片已插入") {
    return withFalseFallback(
      previewActions.imageInsertionActions?.["replacePreviewImagePlaceholderAtPendingTarget"]?.(url, alt, successText)
    );
  }

  function openPreviewLargeImageDialog(image: unknown) {
    return withFalseFallback(previewActions.imageInsertionActions?.["openPreviewLargeImageDialog"]?.(image));
  }

  function insertPreviewImageAtPendingInlineSnapshot(url: unknown, alt: unknown, successText = "图片已插入") {
    return withFalseFallback(
      previewActions.imageInsertionActions?.["insertPreviewImageAtPendingInlineSnapshot"]?.(url, alt, successText)
    );
  }

  function insertPreviewImageAtInlineCaret(url: unknown, alt: unknown, successText = "图片已插入") {
    return withFalseFallback(
      previewActions.imageInsertionActions?.["insertPreviewImageAtInlineCaret"]?.(url, alt, successText)
    );
  }

  function insertPreviewImageByUrl(url: unknown, alt: unknown, successText = "图片已插入") {
    return withFalseFallback(
      previewActions.imageInsertionActions?.["insertPreviewImageByUrl"]?.(url, alt, successText)
    );
  }

  function replaceOrInsertPlanImageInSource(
    image: unknown,
    imageUrl: unknown,
    imageName = "",
    promptOverride = "",
    sourceOptions: unknown = {}
  ) {
    return withFalseFallback(
      previewActions.generatedImageSourceActions?.["replaceOrInsertPlanImageInSource"]?.(
        image,
        imageUrl,
        imageName,
        promptOverride,
        sourceOptions
      )
    );
  }

  function replaceInlineImageSlotWithGeneratedImage(slot: unknown, imageUrl: unknown, imageName = "") {
    return withFalseFallback(
      previewActions.generatedImageSourceActions?.["replaceInlineImageSlotWithGeneratedImage"]?.(
        slot,
        imageUrl,
        imageName
      )
    );
  }

  function quoteAccentForBackground(background: unknown) {
    return previewActions.quoteFormattingActions?.["quoteAccentForBackground"]?.(background) || getQuoteThemeAccent();
  }

  function applyPreviewQuoteStyle(quoteOptions: unknown = {}) {
    return withFalseFallback(previewActions.quoteFormattingActions?.["applyQuoteStyle"]?.(quoteOptions));
  }

  function applyPreviewQuoteBackground(value: unknown) {
    return withFalseFallback(previewActions.quoteFormattingActions?.["applyQuoteBackground"]?.(value));
  }

  function applyPreviewQuoteAccent(value: unknown) {
    return withFalseFallback(previewActions.quoteFormattingActions?.["applyQuoteAccent"]?.(value));
  }

  function applyPreviewQuoteAccentEnabled(value: unknown) {
    return withFalseFallback(previewActions.quoteFormattingActions?.["applyQuoteAccentEnabled"]?.(value));
  }

  function cancelPreviewQuoteBlock() {
    return withFalseFallback(previewActions.quoteFormattingActions?.["cancelQuoteBlock"]?.());
  }

  function togglePreviewQuoteBlock() {
    return withFalseFallback(previewActions.quoteFormattingActions?.["toggleQuoteBlock"]?.());
  }

  function getPreviewSelectedTableCells(node: unknown) {
    return previewActions.tableFormattingActions?.["getSelectedTableCells"]?.(node) || [];
  }

  function applyPreviewTableCellColor(value: unknown) {
    return withFalseFallback(previewActions.tableFormattingActions?.["applyTableCellColor"]?.(value));
  }

  function applyPreviewTableHeaderTheme() {
    return withFalseFallback(previewActions.tableFormattingActions?.["applyTableHeaderTheme"]?.());
  }

  function applyPreviewLink(href: unknown) {
    return withFalseFallback(previewActions.inlineFormattingActions?.["applyLinkToSelection"]?.(href));
  }

  function unlinkPreviewSelection() {
    return withFalseFallback(previewActions.inlineFormattingActions?.["unlinkSelection"]?.());
  }

  function clearPreviewFormatting() {
    return withFalseFallback(previewActions.inlineFormattingActions?.["clearFormatting"]?.());
  }

  function togglePreviewInlineCode() {
    return withFalseFallback(previewActions.inlineFormattingActions?.["toggleInlineCode"]?.());
  }

  function holdPreviewToolbarFocus() {
    toolbarInteraction.holdFocus();
  }

  function beginPreviewToolbarSelectInteraction() {
    toolbarInteraction.beginSelectInteraction();
  }

  function endPreviewToolbarSelectInteraction(selectOptions: unknown = {}) {
    toolbarInteraction.endSelectInteraction(selectOptions);
  }

  function restorePreviewToolbarSelection(node: unknown) {
    previewActions.inlineSelectionActions?.["restorePreviewToolbarSelection"]?.(node);
  }

  function openPreviewToolbarPalette(name: unknown) {
    toolbarInteraction.openPalette(name);
  }

  function applyPreviewFontSizeToSelection(value: unknown) {
    return withFalseFallback(previewActions.textStyleActions?.["applyFontSizeToSelection"]?.(value));
  }

  function previewListOptionForStyle(value: unknown) {
    return previewActions.textStyleActions?.["listOptionForStyle"]?.(value) || null;
  }

  function setPreviewListStyleOnNode(node: unknown, value: unknown) {
    return withFalseFallback(previewActions.textStyleActions?.["setListStyleOnNode"]?.(node, value));
  }

  function togglePreviewListBlock(tagName: unknown, listStyle = "") {
    return withFalseFallback(previewActions.textStyleActions?.["toggleListBlock"]?.(tagName, listStyle));
  }

  function applyPreviewListStyleToCurrent(value: unknown) {
    return withFalseFallback(previewActions.textStyleActions?.["applyListStyleToCurrent"]?.(value));
  }

  function runPreviewToolbarCommand(command: unknown, value = "") {
    return withFalseFallback(previewActions.toolbarCommandActions?.["runCommand"]?.(command, value));
  }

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
  };
}
