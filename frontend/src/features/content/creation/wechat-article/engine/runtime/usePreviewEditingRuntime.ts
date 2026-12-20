import { useWriterWorkbenchHost } from "./writerWorkbenchHost";
import { computed, nextTick, ref, type Ref } from "vue";

import {
  findRichEditorListStyle,
  preservePreviewAnnotationAttrs,
  type RichEditorListStyleOption,
} from "@/features/content/rich-editor";
import { assistArticleContent } from "@/features/content/editor";

import { PREVIEW_AI_PRESETS } from "../../config";
import { isDomElement } from "../../lib/dom";
import { insertHtmlSourceModuleRelativeAtBlockIndex } from "../../lib/htmlSourceBlocks";
import {
  parsePreviewEditedElement,
  previewInlineTagNameFromHtml,
  serializePreviewEditedNode,
} from "../../lib/previewEditedNode";
import { createPreviewHistory } from "../../lib/previewHistory";
import { previewAiContext, previewNodeText } from "../../lib/previewAiContext";
import {
  createNodeContentsRange,
  createNodeEndRange,
  getPreviewInlineRange,
  rangeBelongsToNode,
} from "../../lib/previewSelectionRange";
import { normalizePreviewFontSize } from "../../lib/previewToolbarMarkup";
import { previewRangeCoversWholeNode } from "../../lib/previewTextEditing";

type ArticleId = string | number | null | undefined;

type PreviewStreamState = {
  articleId?: ArticleId | undefined;
  articleTitle: string;
  contentFormat?: string | undefined;
  markdown: string;
};

type NotifyApi = {
  error?: ((message: string) => void) | undefined;
  info?: ((message: string) => void) | undefined;
  success?: ((message: string) => void) | undefined;
  warning?: ((message: string) => void) | undefined;
};

type PreviewFocusOptions = {
  commitExisting?: boolean | undefined;
  historyBaselineHtml?: string | undefined;
  historyBaselineOuterHtml?: string | undefined;
  placeCaret?: boolean | undefined;
};

type PreviewAiOperation = "rewrite" | "insert";

type PreviewAiPreset = {
  label: string;
  operation: PreviewAiOperation;
  prompt: string;
};

type PreviewAiState = {
  previewAiInstruction: Ref<string>;
  previewAiLoading: Ref<boolean>;
  previewAiMode: Ref<string>;
  previewAiOpen: Ref<boolean>;
  previewAiSelectedText: Ref<string>;
};

export type PreviewAiActionsOptions = {
  commitInlinePreviewEdit?: (() => void) | undefined;
  focusPreviewEditableNode?: ((node: HTMLElement, options?: PreviewFocusOptions) => unknown) | undefined;
  getInlineEditNode?: (() => HTMLElement | null) | undefined;
  isInlineEditEnabled?: (() => boolean) | undefined;
  notify?: NotifyApi | undefined;
  state?: PreviewAiState | undefined;
  stream?: PreviewStreamState | undefined;
};

export type PreviewTextStyleActionsOptions = {
  focusPreviewEditableNode?: ((node: HTMLElement, options?: PreviewFocusOptions) => unknown) | undefined;
  getInlineEditNode?: (() => HTMLElement | null) | undefined;
  getListStyleOptions?: (() => RichEditorListStyleOption[]) | undefined;
  getSelectedTableCells?: ((node: HTMLElement) => HTMLElement[]) | undefined;
  rememberPreviewInlineSelection?: ((node: HTMLElement, anchor?: Node | null) => unknown) | undefined;
  replacePreviewEditingNode?: ((tagName: string, options?: PreviewFocusOptions) => boolean) | undefined;
  resolvePreviewInlineActiveCell?: ((node: HTMLElement) => HTMLElement | null) | undefined;
  syncPreviewToolbarBlockValue?: ((node: HTMLElement, target?: unknown) => void) | undefined;
  togglePreviewBlockTag?: ((tagName: string) => boolean) | undefined;
  toolbarFontSizeValue?: Ref<string> | undefined;
  toolbarInteraction?: {
    getSavedRange?: (() => Range | null) | undefined;
    setSavedRange?: ((range: Range) => void) | undefined;
  };
};

export type PreviewHtmlInsertionActionsOptions = {
  clearInlinePreviewEditing?: (() => void) | undefined;
  getInlineEditNode?: (() => HTMLElement | null) | undefined;
  insertTargetState?: {
    clearPendingInsertTargetIndex?: (() => void) | undefined;
  };
  lockInlineCommit?: (() => void) | undefined;
  notify?: NotifyApi | undefined;
  rememberPreviewHistoryBaseline?: (() => void) | undefined;
  schedulePreviewRefreshAfterInlineCommit?: (() => void) | undefined;
  stream?: PreviewStreamState | undefined;
};

type PreviewHistorySnapshot = {
  articleTitle: string;
  markdown: string;
};

export type PreviewHistoryActionsOptions = {
  clearInlinePreviewEditing?: (() => void) | undefined;
  focusPreviewEditableNode?: ((node: HTMLElement, options?: PreviewFocusOptions) => unknown) | undefined;
  getInlineEditNode?: (() => HTMLElement | null) | undefined;
  getInlineOriginalHtml?: (() => string) | undefined;
  getInlineOriginalOuterHtml?: (() => string) | undefined;
  getStreamEditorScrollMetrics?: (() => unknown) | undefined;
  historyOptions?: unknown | undefined;
  markPreviewUserEdited?: (() => void) | undefined;
  notify?: NotifyApi | undefined;
  rememberPreviewInlineSelection?: ((node: HTMLElement) => unknown) | undefined;
  restorePreviewToolbarSelection?: ((node: HTMLElement) => void) | undefined;
  schedulePreviewRefreshAfterInlineCommit?: (options?: { delayMs?: number; force?: boolean }) => void | undefined;
  setInlineCommitLockUntil?: ((value: number) => void) | undefined;
  startInlinePreviewEditing?: ((node: HTMLElement, options?: PreviewFocusOptions) => void) | undefined;
  stream?: PreviewStreamState | undefined;
  syncPreviewToolbarBlockValue?: ((node: HTMLElement, target?: unknown) => void) | undefined;
  syncPreviewToEditorPosition?: ((metrics: unknown, options?: { immediate?: boolean }) => void) | undefined;
};

const PREVIEW_AI_PRESET_MAP = PREVIEW_AI_PRESETS as Record<string, PreviewAiPreset>;

function resolvePreviewAiPreset(mode: unknown): PreviewAiPreset {
  if (mode === "assistant") return { label: "选区改稿", operation: "rewrite", prompt: "" };
  return (
    PREVIEW_AI_PRESET_MAP[String(mode)] ||
    PREVIEW_AI_PRESET_MAP["polish"] || {
      label: "AI 工具",
      operation: "rewrite",
      prompt: "",
    }
  );
}

function errorMessage(error: unknown, fallback: string): string {
  const message = error && typeof error === "object" ? (error as { message?: unknown }).message : "";
  return String(message || fallback);
}

function previewElement(node: unknown): HTMLElement | null {
  return isDomElement(node) ? (node as HTMLElement) : null;
}

function insertTextIntoPreviewRange(range: Range | null | undefined, text: unknown, node: unknown) {
  if (!range || !isDomElement(node)) return false;
  const doc = node.ownerDocument;
  range.deleteContents();
  const normalized = String(text || "")
    .replace(/\n{3,}/g, "\n\n")
    .trim();
  if (!normalized) return false;
  const lines = normalized.split(/\n+/);
  lines.forEach((line, index) => {
    if (index > 0) {
      range.insertNode(doc.createElement("br"));
      range.collapse(false);
    }
    range.insertNode(doc.createTextNode(line));
    range.collapse(false);
  });
  const selection = doc.defaultView?.getSelection?.();
  selection?.removeAllRanges?.();
  selection?.addRange?.(range);
  return true;
}

export function usePreviewAiActions(options: PreviewAiActionsOptions = {}) {
  const host = useWriterWorkbenchHost();
  const {
    stream = { articleTitle: "", markdown: "" },
    state = {
      previewAiInstruction: ref(""),
      previewAiLoading: ref(false),
      previewAiMode: ref("polish"),
      previewAiOpen: ref(false),
      previewAiSelectedText: ref(""),
    },
    getInlineEditNode = () => null,
    isInlineEditEnabled = () => false,
    focusPreviewEditableNode = () => undefined,
    commitInlinePreviewEdit = () => undefined,
    notify = {},
  } = options;
  const { previewAiOpen, previewAiLoading, previewAiMode, previewAiInstruction, previewAiSelectedText } = state;

  let previewAiTargetNode: HTMLElement | null = null;
  let previewAiSavedRange: Range | null = null;

  const previewAiTitle = computed(() => resolvePreviewAiPreset(previewAiMode.value)?.label || "AI 工具");

  function restorePreviewAiRange() {
    const node = previewAiTargetNode;
    if (!isDomElement(node)) return null;
    const savedRange = previewAiSavedRange;
    if (savedRange && rangeBelongsToNode(savedRange, node)) {
      return savedRange.cloneRange();
    }
    return createNodeEndRange(node);
  }

  function openPreviewAi(mode: string) {
    const node = getInlineEditNode();
    if (!isInlineEditEnabled() || !isDomElement(node)) {
      notify.info?.("先点击生成结果预览里要编辑的段落");
      return false;
    }
    if (!stream.articleId) {
      notify.warning?.("请先保存为草稿，再使用 AI 工具。");
      return false;
    }
    const preset = resolvePreviewAiPreset(mode);
    const selectedRange = getPreviewInlineRange(node);
    const selectedText = selectedRange && !selectedRange.collapsed ? String(selectedRange.toString() || "").trim() : "";
    if (mode === "assistant" && (!host || !selectedText)) {
      notify.warning?.("请先在一段正文中选中要改写的文字。");
      return false;
    }
    const fullText = previewNodeText(node);
    if (preset.operation === "rewrite" && !selectedText && !fullText) {
      notify.warning?.("先选中内容，或把光标放到要处理的段落里。");
      return false;
    }
    previewAiTargetNode = node;
    previewAiSavedRange =
      preset.operation === "rewrite"
        ? (selectedText ? selectedRange : createNodeContentsRange(node))
        : selectedRange || createNodeEndRange(node);
    previewAiSelectedText.value = preset.operation === "rewrite" ? selectedText || fullText : selectedText;
    previewAiMode.value = mode;
    previewAiInstruction.value = preset.prompt;
    if (mode === "assistant") {
      void runPreviewAi("assistant");
      return true;
    }
    previewAiOpen.value = true;
    return true;
  }

  async function runPreviewAi(destination?: "assistant") {
    if (previewAiLoading.value || (destination === "assistant" && !host)) return;
    const node = previewElement(previewAiTargetNode);
    const preset = resolvePreviewAiPreset(previewAiMode.value);
    if (!node || !stream.articleId) {
      previewAiOpen.value = false;
      return;
    }
    const range = restorePreviewAiRange();
    if (!range) return;
    const selectedText = preset.operation === "rewrite" ? previewAiSelectedText.value || previewNodeText(node) : "";
    if (preset.operation === "rewrite" && !selectedText.trim()) {
      notify.warning?.("没有可改写的文字。");
      return;
    }
    previewAiLoading.value = true;
    const context = destination === "assistant" ? { before: "", after: "" } : previewAiContext(node, selectedText);
    try {
      if (host) {
        if (host.readOnly.value || host.saving.value) {
          notify.info?.("正在更新工作稿，请稍后再试。");
          return;
        }
        const toAssistant = destination === "assistant";
        const source = toAssistant ? node.closest("[data-preview-source-index]") : node;
        if (!source || (toAssistant && (preset.operation !== "rewrite" || range.collapsed
            || range.toString().trim() !== selectedText.trim()))) {
          notify.warning?.("选区已变化，请在原文中重新选择。");
          return;
        }
        const prefix = node.ownerDocument.createRange();
        prefix.selectNodeContents(source);
        prefix.setEnd(range.startContainer, range.startOffset);
        const selectionStart = prefix.toString().length;
        const generated = await host.assist({
          mode: previewAiMode.value,
          operation: preset.operation,
          ...(toAssistant ? { destination } : {}),
          instruction: previewAiInstruction.value || preset.prompt,
          selectedText: toAssistant ? range.toString() : selectedText,
          contextBefore: context.before,
          contextAfter: context.after,
          html: stream.markdown,
          blockIndex: Number(source.getAttribute("data-preview-source-index")),
          blockText: node.textContent || "",
          selectionStart,
          selectionEnd: selectionStart + range.toString().length,
        });
        if (generated === false) return;
        if (generated && !toAssistant) {
          insertTextIntoPreviewRange(range, generated, node);
          focusPreviewEditableNode(node, { placeCaret: false });
          commitInlinePreviewEdit();
        }
        previewAiOpen.value = false;
        return;
      }
      const result = await assistArticleContent(stream.articleId, {
        operation: preset.operation,
        instruction: previewAiInstruction.value || preset.prompt,
        selectedText,
        markdownContent: stream.markdown,
        contentFormat: stream.contentFormat || "html",
        contextBefore: context.before,
        contextAfter: context.after,
      });
      const generatedText = String(result.generatedText || "").trim();
      if (!generatedText) {
        throw new Error("AI 没有返回可插入内容。");
      }
      insertTextIntoPreviewRange(range, generatedText, node);
      focusPreviewEditableNode(node, { placeCaret: false });
      commitInlinePreviewEdit();
      previewAiOpen.value = false;
      notify.success?.(`${preset.label}已完成`);
    } catch (error) {
      notify.error?.(errorMessage(error, "AI 生成失败"));
    } finally {
      previewAiLoading.value = false;
    }
  }

  return {
    openPreviewAi,
    previewAiTitle,
    runPreviewAi,
  };
}

export function usePreviewTextStyleActions(options: PreviewTextStyleActionsOptions = {}) {
  const toolbarInteraction = options.toolbarInteraction;
  const toolbarFontSizeValue = options.toolbarFontSizeValue;
  const getInlineEditNode = options.getInlineEditNode || (() => null);
  const getListStyleOptions = options.getListStyleOptions || (() => []);
  const getSelectedTableCells = options.getSelectedTableCells || (() => []);
  const resolvePreviewInlineActiveCell = options.resolvePreviewInlineActiveCell || (() => null);
  const replacePreviewEditingNode = options.replacePreviewEditingNode || (() => false);
  const togglePreviewBlockTag = options.togglePreviewBlockTag || (() => false);
  const rememberPreviewInlineSelection = options.rememberPreviewInlineSelection || (() => false);
  const syncPreviewToolbarBlockValue = options.syncPreviewToolbarBlockValue || (() => {});
  const focusPreviewEditableNode = options.focusPreviewEditableNode || (() => false);

  function applyFontSizeToSelection(value: unknown) {
    const size = normalizePreviewFontSize(value);
    const node = previewElement(getInlineEditNode());
    if (!size || !node) return false;
    const tagName = String(node.tagName || "").toLowerCase();
    if (tagName === "table") {
      const activeCell = resolvePreviewInlineActiveCell(node);
      const targets = getSelectedTableCells(node).length
        ? getSelectedTableCells(node)
        : activeCell
          ? [activeCell]
          : [node];
      targets.forEach((target) => {
        target.style.fontSize = size;
        target.querySelectorAll?.("p,li,span,strong,em").forEach((child) => {
          (child as HTMLElement).style.fontSize = size;
        });
      });
      rememberPreviewInlineSelection(node, activeCell || targets[0]);
      focusPreviewEditableNode(node, { placeCaret: false });
      return true;
    }

    const doc = node.ownerDocument;
    const savedRange = toolbarInteraction?.getSavedRange?.();
    const range = rangeBelongsToNode(savedRange, node) ? savedRange?.cloneRange() : getPreviewInlineRange(node);
    if (range && !range.collapsed && !previewRangeCoversWholeNode(range, node)) {
      const span = doc.createElement("span");
      span.style.fontSize = size;
      span.appendChild(range.extractContents());
      range.insertNode(span);
      const nextRange = doc.createRange();
      nextRange.selectNodeContents(span);
      const selection = doc.defaultView?.getSelection?.();
      selection?.removeAllRanges?.();
      selection?.addRange?.(nextRange);
      toolbarInteraction?.setSavedRange?.(nextRange);
    } else {
      node.style.fontSize = size;
      if (tagName === "ul" || tagName === "ol") {
        node.querySelectorAll(":scope > li").forEach((item) => {
          (item as HTMLElement).style.fontSize = size;
        });
      }
      rememberPreviewInlineSelection(node);
    }
    if (toolbarFontSizeValue) toolbarFontSizeValue.value = size;
    focusPreviewEditableNode(node, { placeCaret: false });
    return true;
  }

  function listOptionForStyle(value: unknown) {
    return findRichEditorListStyle(value, getListStyleOptions());
  }

  function setListStyleOnNode(node: HTMLElement | null, value: unknown) {
    const option = listOptionForStyle(value);
    if (!node || !option) return false;
    node.style.listStyleType = option.value;
    node.style.paddingLeft = node.style.paddingLeft || "1.35em";
    node.querySelectorAll(":scope > li").forEach((item) => {
      (item as HTMLElement).style.listStyleType = "";
    });
    return true;
  }

  function toggleListBlock(tagName: unknown, listStyle = "") {
    const node = previewElement(getInlineEditNode());
    if (!node) return false;
    const currentTag = String(node.tagName || "").toLowerCase();
    const normalized = String(tagName || "").toLowerCase();
    const ok = togglePreviewBlockTag(normalized);
    const nextNode = previewElement(getInlineEditNode());
    if (ok && currentTag !== normalized && listStyle && nextNode) {
      setListStyleOnNode(nextNode, listStyle);
      rememberPreviewInlineSelection(nextNode);
      focusPreviewEditableNode(nextNode, { placeCaret: false });
    }
    return ok;
  }

  function applyListStyleToCurrent(value: unknown) {
    const option = listOptionForStyle(value);
    let node = previewElement(getInlineEditNode());
    if (!option || !node) return false;
    const currentTag = String(node.tagName || "").toLowerCase();
    if (currentTag !== option.tag) {
      if (!replacePreviewEditingNode(option.tag, { placeCaret: false })) return false;
      node = previewElement(getInlineEditNode());
    }
    if (!node || !setListStyleOnNode(node, option.value)) return false;
    rememberPreviewInlineSelection(node);
    syncPreviewToolbarBlockValue(node);
    focusPreviewEditableNode(node, { placeCaret: false });
    return true;
  }

  return {
    applyFontSizeToSelection,
    applyListStyleToCurrent,
    listOptionForStyle,
    setListStyleOnNode,
    toggleListBlock,
  };
}

export function usePreviewHtmlInsertionActions(options: PreviewHtmlInsertionActionsOptions = {}) {
  const stream = options.stream;
  const insertTargetState = options.insertTargetState;
  const notify = options.notify;

  const getInlineEditNode = options.getInlineEditNode || (() => null);
  const rememberPreviewHistoryBaseline = options.rememberPreviewHistoryBaseline || (() => {});
  const lockInlineCommit = options.lockInlineCommit || (() => {});
  const clearInlinePreviewEditing = options.clearInlinePreviewEditing || (() => {});
  const schedulePreviewRefreshAfterInlineCommit = options.schedulePreviewRefreshAfterInlineCommit || (() => {});

  function insertAtTargetIndex(insertedHtml: unknown, targetIndex: unknown, successText = "内容已插入") {
    if (!stream) return false;
    if (stream.contentFormat !== "html") return false;
    const nextHtml = insertHtmlSourceModuleRelativeAtBlockIndex(
      stream.markdown,
      targetIndex,
      String(insertedHtml || "").trim(),
      "after"
    );
    if (!nextHtml.trim() || nextHtml === stream.markdown) return false;
    rememberPreviewHistoryBaseline();
    stream.markdown = nextHtml;
    lockInlineCommit();
    clearInlinePreviewEditing();
    schedulePreviewRefreshAfterInlineCommit();
    insertTargetState?.clearPendingInsertTargetIndex?.();
    notify?.success?.(successText);
    return true;
  }

  function insertAfterCurrent(insertedHtml: unknown, successText = "内容已插入") {
    const node = getInlineEditNode();
    if (!isDomElement(node)) return false;
    const sourceIndex = Number(node.getAttribute("data-preview-source-index"));
    if (!Number.isFinite(sourceIndex)) return false;
    return insertAtTargetIndex(insertedHtml, sourceIndex, successText);
  }

  return {
    insertAfterCurrent,
    insertAtTargetIndex,
  };
}

export function usePreviewHistoryActions(options: PreviewHistoryActionsOptions = {}) {
  const { stream, notify } = options;
  const previewHistory = createPreviewHistory(options.historyOptions || {});
  const getInlineEditNode = options.getInlineEditNode || (() => null);
  const getInlineOriginalHtml = options.getInlineOriginalHtml || (() => "");
  const getInlineOriginalOuterHtml = options.getInlineOriginalOuterHtml || (() => "");
  const setInlineCommitLockUntil = options.setInlineCommitLockUntil || (() => {});
  const markPreviewUserEditedCallback = options.markPreviewUserEdited || (() => {});
  const clearInlinePreviewEditing = options.clearInlinePreviewEditing || (() => {});
  const startInlinePreviewEditing = options.startInlinePreviewEditing || (() => {});
  const syncPreviewToolbarBlockValue = options.syncPreviewToolbarBlockValue || (() => {});
  const restorePreviewToolbarSelection = options.restorePreviewToolbarSelection || (() => {});
  const rememberPreviewInlineSelection = options.rememberPreviewInlineSelection || (() => false);
  const focusPreviewEditableNode = options.focusPreviewEditableNode || (() => false);
  const schedulePreviewRefreshAfterInlineCommit = options.schedulePreviewRefreshAfterInlineCommit || (() => {});
  const getStreamEditorScrollMetrics = options.getStreamEditorScrollMetrics || (() => null);
  const syncPreviewToEditorPosition = options.syncPreviewToEditorPosition || (() => {});

  function currentPreviewHistorySnapshot() {
    return previewHistory.cloneSnapshot({
      articleTitle: stream?.articleTitle || "",
      markdown: stream?.markdown || "",
    });
  }

  function resetPreviewHistory() {
    previewHistory.reset();
  }

  function markPreviewUserEdited() {
    markPreviewUserEditedCallback();
  }

  function rememberPreviewHistoryBaseline() {
    markPreviewUserEdited();
    previewHistory.rememberBaseline(currentPreviewHistorySnapshot());
  }

  function applyPreviewHistorySnapshot(snapshot: PreviewHistorySnapshot) {
    const normalized = previewHistory.cloneSnapshot(snapshot);
    clearInlinePreviewEditing();
    setInlineCommitLockUntil(Date.now());
    if (!stream) return;
    stream.articleTitle = normalized.articleTitle;
    stream.markdown = normalized.markdown;
    markPreviewUserEdited();
    schedulePreviewRefreshAfterInlineCommit({ force: true, delayMs: 0 });
    nextTick(() => syncPreviewToEditorPosition(getStreamEditorScrollMetrics(), { immediate: true }));
  }

  function replaceInlinePreviewEditingNodeWithHtml(html: unknown, replaceOptions: PreviewFocusOptions = {}) {
    const current = previewElement(getInlineEditNode());
    if (!current) return null;
    const replacement = previewElement(parsePreviewEditedElement(html, current.ownerDocument));
    if (!replacement) return null;
    preservePreviewAnnotationAttrs(current, replacement);
    current.replaceWith(replacement);
    startInlinePreviewEditing(replacement, {
      placeCaret: false,
      commitExisting: false,
      historyBaselineHtml: replaceOptions.historyBaselineHtml ?? getInlineOriginalHtml(),
      historyBaselineOuterHtml: replaceOptions.historyBaselineOuterHtml ?? getInlineOriginalOuterHtml(),
    });
    syncPreviewToolbarBlockValue(replacement);
    restorePreviewToolbarSelection(replacement);
    return replacement;
  }

  function undoPreviewHistory() {
    const node = previewElement(getInlineEditNode());
    const originalHtml = getInlineOriginalHtml();
    const originalOuterHtml = getInlineOriginalOuterHtml();
    if (node) {
      const currentOuterHtml = serializePreviewEditedNode(node);
      if (originalOuterHtml && currentOuterHtml !== originalOuterHtml) {
        const redoOuterHtml = currentOuterHtml;
        const restored = replaceInlinePreviewEditingNodeWithHtml(originalOuterHtml, {
          historyBaselineHtml: originalHtml,
          historyBaselineOuterHtml: originalOuterHtml,
        });
        if (restored) {
          previewHistory.setTransientRedoHtml(redoOuterHtml);
          return true;
        }
      }
      if (node.innerHTML !== originalHtml) {
        previewHistory.setTransientRedoHtml(serializePreviewEditedNode(node));
        node.innerHTML = originalHtml;
        syncPreviewToolbarBlockValue(node);
        restorePreviewToolbarSelection(node);
        return true;
      }
    }
    const snapshot = previewHistory.popUndo();
    if (!snapshot) {
      notify?.info?.("没有可撤销的内容");
      return false;
    }
    previewHistory.pushRedo(currentPreviewHistorySnapshot());
    applyPreviewHistorySnapshot(snapshot);
    return true;
  }

  function redoPreviewHistory() {
    const node = previewElement(getInlineEditNode());
    const originalHtml = getInlineOriginalHtml();
    const originalOuterHtml = getInlineOriginalOuterHtml();
    if (node && previewHistory.transientRedoHtml) {
      const currentOuterHtml = serializePreviewEditedNode(node);
      if (!originalOuterHtml || currentOuterHtml === originalOuterHtml || node.innerHTML === originalHtml) {
        const redoOuterHtml = previewHistory.transientRedoHtml;
        const restored = replaceInlinePreviewEditingNodeWithHtml(redoOuterHtml, {
          historyBaselineHtml: originalHtml,
          historyBaselineOuterHtml: originalOuterHtml,
        });
        if (restored) {
          previewHistory.clearTransientRedoHtml();
          return true;
        }
      }
    }
    const snapshot = previewHistory.popRedo();
    if (!snapshot) {
      notify?.info?.("没有可重做的内容");
      return false;
    }
    previewHistory.pushUndo(currentPreviewHistorySnapshot());
    applyPreviewHistorySnapshot(snapshot);
    return true;
  }

  function previewHasInlineBlockOperationChange() {
    const node = previewElement(getInlineEditNode());
    const originalOuterHtml = getInlineOriginalOuterHtml();
    if (!node || !originalOuterHtml) return false;
    const currentOuterHtml = serializePreviewEditedNode(node);
    if (currentOuterHtml === originalOuterHtml) return false;
    const currentTag = String(node.tagName || "").toLowerCase();
    const originalTag = previewInlineTagNameFromHtml(originalOuterHtml, node.ownerDocument);
    return Boolean(originalTag && currentTag && originalTag !== currentTag);
  }

  function runNativePreviewUndoRedo(mode = "undo") {
    const node = previewElement(getInlineEditNode());
    if (!node) return false;
    const doc = node.ownerDocument;
    const beforeHtml = node.innerHTML;
    restorePreviewToolbarSelection(node);
    try {
      doc.execCommand?.(mode, false, undefined);
    } catch {
      return false;
    }
    if (node.innerHTML === beforeHtml) {
      return false;
    }
    previewHistory.clearTransientRedoHtml();
    syncPreviewToolbarBlockValue(node);
    rememberPreviewInlineSelection(node);
    focusPreviewEditableNode(node, { placeCaret: false });
    return true;
  }

  function runPreviewUndoCommand() {
    const hasBlockOperationChange = previewHasInlineBlockOperationChange();
    if (!hasBlockOperationChange && runNativePreviewUndoRedo("undo")) {
      return true;
    }
    if ((hasBlockOperationChange || previewHistory.hasUndo) && undoPreviewHistory()) {
      return true;
    }
    return runNativePreviewUndoRedo("undo");
  }

  function runPreviewRedoCommand() {
    if (!previewHasInlineBlockOperationChange() && runNativePreviewUndoRedo("redo")) {
      return true;
    }
    if (previewHistory.canRedo && redoPreviewHistory()) {
      return true;
    }
    return runNativePreviewUndoRedo("redo");
  }

  return {
    currentPreviewHistorySnapshot,
    previewHistory,
    rememberPreviewHistoryBaseline,
    resetPreviewHistory,
    runPreviewRedoCommand,
    runPreviewUndoCommand,
  };
}
