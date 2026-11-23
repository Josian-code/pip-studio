import { nextTick } from "vue";

import { isDomElement } from "../../lib/dom";
import { serializePreviewEditedNode } from "../../lib/previewEditedNode";
import { replaceHtmlSourceBlocksAtIndex } from "../../lib/htmlSourceEditing";
import {
  bindPreviewInlineEditingEvents,
  disablePreviewInlineEditing,
  enablePreviewInlineEditing,
} from "../../lib/previewInlineEditing";
import { previewQuoteAccentVisible, suppressPreviewQuoteAccent } from "../../lib/previewQuoteDom";
import { getPreviewInlineRange, placeCaretAtEnd, placeCaretAtLastTextEnd } from "../../lib/previewSelectionRange";
import { normalizePreviewTableHeaderTextStyles } from "../../lib/previewTableDom";
import { htmlSourceWithTemplateCoverSubtitle } from "../../lib/templateCoverSource";
import type {
  PreviewCaretOptions,
  PreviewFocusOptions,
  PreviewInlineState,
  PreviewRefreshOptions,
  QuoteThemeDefaults,
  RefLike,
  StreamDraftState,
  ToolbarInteractionState,
} from "./previewInlineTypes";

type PreviewInlineStartOptions = PreviewCaretOptions & {
  commitExisting?: boolean | undefined;
  historyBaselineHtml?: unknown | undefined;
  historyBaselineOuterHtml?: unknown | undefined;
  preserveSelection?: boolean | undefined;
};

export type PreviewInlineEditingActionsOptions = {
  stream?: StreamDraftState | undefined;
  state?: PreviewInlineState | undefined;
  toolbarInteraction?: ToolbarInteractionState | undefined;
  toolbarBlockValue?: RefLike<string> | undefined;
  toolbarFontSizeValue?: RefLike<string> | undefined;
  customQuoteBgColor?: RefLike<string> | undefined;
  customQuoteAccentColor?: RefLike<string> | undefined;
  quoteAccentEnabled?: RefLike<boolean> | undefined;
  customTableHeaderColor?: RefLike<string> | undefined;
  isInlineEditEnabled?: (() => boolean) | undefined;
  closestTemplateAssetPreviewNode?: ((node: Element | null) => Element | null) | undefined;
  getPreviewNodeIndex?: ((node: Element) => unknown) | undefined;
  getPreviewNodeBlockCount?: ((node: Element) => unknown) | undefined;
  previewNodeKey?: ((node: Element) => string) | undefined;
  setActivePreviewNode?: ((node: Element) => void) | undefined;
  rememberPreviewHistoryBaseline?: (() => void) | undefined;
  schedulePreviewInlineAutoSave?: (() => void) | undefined;
  schedulePreviewRefreshAfterInlineCommit?: ((options?: PreviewRefreshOptions) => void) | undefined;
  lockInlineCommit?: (() => void) | undefined;
  clearTransientRedoHtml?: (() => void) | undefined;
  applyPreviewQualityMarks?: (() => void) | undefined;
  syncPreviewToolbarBlockValue?: ((node?: unknown, target?: unknown) => void) | undefined;
  restorePreviewToolbarSelection?: ((node: Element) => void) | undefined;
  resolvePreviewInlineActiveCell?: ((node?: unknown, target?: unknown) => Element | null) | undefined;
  focusPreviewEditableNode?: ((node: unknown, options?: PreviewFocusOptions) => boolean) | undefined;
  placePreviewCaretFromPointer?: ((node: unknown, options?: PreviewCaretOptions) => boolean) | undefined;
  rememberPreviewInlineSelection?: ((node?: unknown, target?: unknown) => boolean) | undefined;
  deleteImageBeforeCaptionInInlineEdit?: ((target: Element) => boolean) | undefined;
  getQuoteThemeDefaults?: (() => QuoteThemeDefaults) | undefined;
};

function syncPreviewToolbarSelectControls(root: Element | null | undefined, blockValue: string, fontSizeValue: string) {
  const doc = root?.ownerDocument;
  if (!doc) return;
  const blockSelect = doc.querySelector<HTMLSelectElement>("[data-preview-command='heading']");
  if (blockSelect) {
    blockSelect.value = blockValue;
  }
  const fontSizeSelect = doc.querySelector<HTMLSelectElement>("[data-preview-command='font-size']");
  if (fontSizeSelect) {
    fontSizeSelect.value = fontSizeValue;
  }
}

export function usePreviewInlineEditingActions(options: PreviewInlineEditingActionsOptions = {}) {
  const stream = options.stream || {};
  const state = options.state || {};
  const toolbarInteraction = options.toolbarInteraction;
  const toolbarBlockValue = options.toolbarBlockValue;
  const toolbarFontSizeValue = options.toolbarFontSizeValue;
  const customQuoteBgColor = options.customQuoteBgColor;
  const customQuoteAccentColor = options.customQuoteAccentColor;
  const quoteAccentEnabled = options.quoteAccentEnabled;
  const customTableHeaderColor = options.customTableHeaderColor;

  const isInlineEditEnabled = options.isInlineEditEnabled || (() => false);
  const closestTemplateAssetPreviewNode = options.closestTemplateAssetPreviewNode || ((node) => node);
  const getPreviewNodeIndex = options.getPreviewNodeIndex || (() => null);
  const getPreviewNodeBlockCount = options.getPreviewNodeBlockCount || (() => 1);
  const previewNodeKey = options.previewNodeKey || (() => "");
  const setActivePreviewNode = options.setActivePreviewNode || (() => {});
  const rememberPreviewHistoryBaseline = options.rememberPreviewHistoryBaseline || (() => {});
  const schedulePreviewInlineAutoSave = options.schedulePreviewInlineAutoSave || (() => {});
  const schedulePreviewRefreshAfterInlineCommit = options.schedulePreviewRefreshAfterInlineCommit || (() => {});
  const lockInlineCommit = options.lockInlineCommit || (() => {});
  const clearTransientRedoHtml = options.clearTransientRedoHtml || (() => {});
  const applyPreviewQualityMarks = options.applyPreviewQualityMarks || (() => {});
  const syncPreviewToolbarBlockValue = options.syncPreviewToolbarBlockValue || (() => {});
  const restorePreviewToolbarSelection = options.restorePreviewToolbarSelection || (() => {});
  const resolvePreviewInlineActiveCell = options.resolvePreviewInlineActiveCell || (() => null);
  const focusPreviewEditableNode = options.focusPreviewEditableNode || (() => false);
  const placePreviewCaretFromPointer = options.placePreviewCaretFromPointer || (() => false);
  const rememberPreviewInlineSelection = options.rememberPreviewInlineSelection || (() => false);
  const deleteImageBeforeCaptionInInlineEdit = options.deleteImageBeforeCaptionInInlineEdit || (() => false);
  const getQuoteThemeDefaults = options.getQuoteThemeDefaults || (() => ({}) as QuoteThemeDefaults);

  function clearInlinePreviewEditing(clearOptions: { restore?: boolean } = {}) {
    const { restore = false } = clearOptions;
    const cleanup = state.cleanup;
    const currentNode = isDomElement(state.node) ? state.node : null;
    if (cleanup) {
      cleanup();
    }
    if (isDomElement(currentNode)) {
      disablePreviewInlineEditing(currentNode, {
        restore,
        originalHtml: state.originalHtml,
        normalize: normalizePreviewTableHeaderTextStyles,
      });
    }
    state.node = null;
    if (state.outlineSource) state.outlineSource.value = null;
    state.activeCell = null;
    state.originalHtml = "";
    state.originalOuterHtml = "";
    toolbarInteraction?.clearSavedRange?.();
    if (toolbarBlockValue) toolbarBlockValue.value = "paragraph";
    if (toolbarFontSizeValue) toolbarFontSizeValue.value = "16px";
    syncPreviewToolbarSelectControls(currentNode, "paragraph", "16px");
    toolbarInteraction?.reset?.();
  }

  function withEditedBlock(node: Element, index: number, html: string) {
    return !String(stream.markdown || "").trim() && index === 0 ? html
      : replaceHtmlSourceBlocksAtIndex(stream.markdown, index, getPreviewNodeBlockCount(node), html);
  }

  function commitInlinePreviewEdit() {
    const node = state.node;
    if (!isDomElement(node)) return false;

    const sourceRole = String(node.getAttribute("data-preview-source-role") || "").trim();
    const sourceIndex = Number(node.getAttribute("data-preview-source-index"));
    lockInlineCommit();

    if (sourceRole === "title") {
      const nextTitle = node.textContent?.trim() || stream.articleTitle || stream.persistedTitle || "未命名标题";
      const previousTitle = stream.articleTitle;
      clearInlinePreviewEditing();
      if (nextTitle !== previousTitle) {
        rememberPreviewHistoryBaseline();
        stream.articleTitle = nextTitle;
        schedulePreviewInlineAutoSave();
      }
      schedulePreviewRefreshAfterInlineCommit();
      return true;
    }

    if (sourceRole === "title-subtitle") {
      const nextSubtitle = node.textContent?.trim() || "";
      const nextHtml = htmlSourceWithTemplateCoverSubtitle(stream.markdown, nextSubtitle);
      clearInlinePreviewEditing();
      if (nextHtml.trim() && nextHtml !== stream.markdown) {
        rememberPreviewHistoryBaseline();
        stream.markdown = nextHtml;
        schedulePreviewInlineAutoSave();
      }
      schedulePreviewRefreshAfterInlineCommit();
      return true;
    }

    if (!Number.isFinite(sourceIndex) || stream.contentFormat !== "html") {
      clearInlinePreviewEditing();
      return false;
    }

    const currentOuterHtml = serializePreviewEditedNode(node);
    if (
      node.innerHTML === state.originalHtml &&
      (!state.originalOuterHtml || currentOuterHtml === state.originalOuterHtml)
    ) {
      clearInlinePreviewEditing();
      nextTick(() => applyPreviewQualityMarks());
      return false;
    }

    const nextHtml = withEditedBlock(node, sourceIndex, currentOuterHtml);
    clearInlinePreviewEditing();
    if (nextHtml !== stream.markdown) {
      rememberPreviewHistoryBaseline();
      stream.markdown = nextHtml;
      schedulePreviewInlineAutoSave();
    }
    schedulePreviewRefreshAfterInlineCommit();
    return true;
  }

  function startInlinePreviewEditing(target: unknown, startOptions: PreviewInlineStartOptions = {}) {
    if (!isInlineEditEnabled() || !isDomElement(target)) return;
    if (state.node === target) {
      if (startOptions.preserveSelection) {
        syncPreviewToolbarBlockValue(target, startOptions.caretTarget || target);
        rememberPreviewInlineSelection(target, startOptions.caretTarget || target);
      }
      return;
    }
    const { placeCaret = true } = startOptions;
    const preservedRange = startOptions.preserveSelection ? getPreviewInlineRange(target) : null;
    const targetBlock = closestTemplateAssetPreviewNode(target) || target;
    const targetIndexValue = getPreviewNodeIndex(targetBlock);
    const targetIndex = targetIndexValue === null ? NaN : Number(targetIndexValue);
    if (Number.isFinite(targetIndex) || previewNodeKey(targetBlock)) {
      setActivePreviewNode(targetBlock);
    }

    if (isDomElement(state.node)) {
      if (startOptions.commitExisting === false) {
        clearInlinePreviewEditing();
      } else {
        commitInlinePreviewEdit();
      }
    } else {
      clearInlinePreviewEditing();
    }

    state.node = target;
    state.originalHtml =
      startOptions.historyBaselineHtml !== undefined && startOptions.historyBaselineHtml !== null
        ? String(startOptions.historyBaselineHtml)
        : target.innerHTML;
    state.originalOuterHtml =
      startOptions.historyBaselineOuterHtml !== undefined && startOptions.historyBaselineOuterHtml !== null
        ? String(startOptions.historyBaselineOuterHtml)
        : serializePreviewEditedNode(target);
    clearTransientRedoHtml();
    enablePreviewInlineEditing(target);
    syncPreviewToolbarBlockValue(target, startOptions.caretTarget || target);

    if (String(target.tagName || "").toLowerCase() === "blockquote") {
      const defaults = getQuoteThemeDefaults();
      if (customQuoteBgColor) {
        customQuoteBgColor.value =
          String(
            target.getAttribute("data-quote-bg") || customQuoteBgColor.value || defaults.background || ""
          ).trim() || "";
      }
      if (customQuoteAccentColor) {
        customQuoteAccentColor.value =
          String(
            target.getAttribute("data-quote-accent") || customQuoteAccentColor.value || defaults.accent || ""
          ).trim() || "";
      }
    }
    if (quoteAccentEnabled) {
      quoteAccentEnabled.value = previewQuoteAccentVisible(target);
      if (String(target.tagName || "").toLowerCase() === "blockquote" && !quoteAccentEnabled.value) {
        suppressPreviewQuoteAccent(target);
      }
    }

    state.activeCell = resolvePreviewInlineActiveCell(target, target);
    if (isDomElement(state.activeCell) && customTableHeaderColor) {
      customTableHeaderColor.value =
        String(
          state.activeCell.getAttribute("data-cell-bg") ||
            state.activeCell.getAttribute("data-header-bg") ||
            customTableHeaderColor.value ||
            "#f3f8f4"
        ).trim() || "#f3f8f4";
    }
    normalizePreviewTableHeaderTextStyles(target);

    const onBlur = () => {
      if (toolbarInteraction?.isSelectActive?.()) {
        return;
      }
      if (Date.now() < (toolbarInteraction?.getInteractionUntil?.() || 0)) {
        window.setTimeout(() => {
          if (state.node === target) {
            restorePreviewToolbarSelection(target);
          }
        }, 0);
        return;
      }
      commitInlinePreviewEdit();
    };
    const onInput = () => {
      if (state.outlineSource && target.hasAttribute("data-preview-source-index") && !["title", "title-subtitle"].includes(target.getAttribute("data-preview-source-role") || "")) {
        state.outlineSource.value = () => withEditedBlock(target, Number(target.getAttribute("data-preview-source-index")), target.outerHTML);
      }
      clearTransientRedoHtml();
      normalizePreviewTableHeaderTextStyles(target);
      syncPreviewToolbarBlockValue(target);
      rememberPreviewInlineSelection(target);
    };
    const onKeydown: EventListener = (event) => {
      if (!(event instanceof KeyboardEvent)) return;
      if (event.key === "Escape") {
        event.preventDefault();
        clearInlinePreviewEditing({ restore: true });
        return;
      }
      if (
        event.key === "Backspace" &&
        !event.metaKey &&
        !event.ctrlKey &&
        !event.altKey &&
        deleteImageBeforeCaptionInInlineEdit(target)
      ) {
        event.preventDefault();
        event.stopPropagation();
        return;
      }
      if ((event.metaKey || event.ctrlKey) && event.key === "Enter") {
        event.preventDefault();
        commitInlinePreviewEdit();
      }
    };
    const onSelectionSync = (event: Event) => {
      normalizePreviewTableHeaderTextStyles(target);
      rememberPreviewInlineSelection(target, event?.target || null);
    };
    const onSelectionChange = () => {
      if (state.node === target) {
        normalizePreviewTableHeaderTextStyles(target);
        rememberPreviewInlineSelection(target);
      }
    };

    const cleanupInlineEditingEvents = bindPreviewInlineEditingEvents(target, {
      onBlur,
      onInput,
      onKeydown,
      onSelectionSync,
      onSelectionChange,
    });
    state.cleanup = () => {
      cleanupInlineEditingEvents?.();
      state.cleanup = null;
    };

    if (startOptions.preserveSelection && preservedRange) {
      const selection = target.ownerDocument?.defaultView?.getSelection?.();
      selection?.removeAllRanges?.();
      selection?.addRange?.(preservedRange);
      toolbarInteraction?.setSavedRange?.(preservedRange.cloneRange());
      rememberPreviewInlineSelection(target, startOptions.caretTarget || target);
      return;
    }

    focusPreviewEditableNode(target, { placeCaret: false });
    if (!placePreviewCaretFromPointer(target, startOptions) && placeCaret) {
      if (!placeCaretAtLastTextEnd(target)) {
        placeCaretAtEnd(target);
      }
    }
    normalizePreviewTableHeaderTextStyles(target);
    rememberPreviewInlineSelection(target, startOptions.caretTarget || target);
  }

  return {
    clearInlinePreviewEditing,
    commitInlinePreviewEdit,
    startInlinePreviewEditing,
  };
}
