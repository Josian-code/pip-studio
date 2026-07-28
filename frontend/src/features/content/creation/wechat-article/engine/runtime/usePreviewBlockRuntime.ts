import { nextTick } from "vue";

import { escapeHtml, isDomElement } from "../../lib/dom";
import { deleteHtmlSourceBlocksAtIndex } from "../../lib/htmlSourceEditing";
import { moveHtmlSourceBlockRelative, replaceHtmlSourceBlockAtIndex } from "../../lib/htmlSourceBlocks";
import { htmlSourceWithoutImagesAtIndex } from "../../lib/previewImageSourceEditing";
import { serializePreviewEditedNode } from "../../lib/previewEditedNode";
import {
  MOVE_BLOCK_DRAG_MIME,
  previewMoveBlockPayload as readPreviewMoveBlockPayload,
} from "../../lib/previewDragDrop";
import { getPreviewInlineRange } from "../../lib/previewSelectionRange";
import { previewFragmentHtml, previewFragmentText, previewRangeCoversWholeNode } from "../../lib/previewTextEditing";
import { htmlSourceWithTemplateCoverHidden } from "../../lib/templateCoverSource";
import { preservePreviewAnnotationAttrs, previewSourceKindForTag } from "@/features/content/rich-editor";

type PreviewStreamState = {
  contentFormat?: unknown | undefined;
  markdown: string;
};

type NotifyLike = {
  info?: ((message: string) => unknown) | undefined;
  success?: ((message: string) => unknown) | undefined;
};

type PreviewMoveBlockPayload = {
  sourceIndex: number;
};

type PreviewNodePlacement = "before" | "after";

type ScrollSyncOptions = {
  immediate?: boolean | undefined;
};

type ActivePreviewBlockOptions = {
  nodeKey?: string | undefined;
  pointerActive?: boolean | undefined;
};

type DeletePreviewBlockOptions = {
  blockCount?: unknown | undefined;
};

export type PreviewBlockActionsOptions = {
  applyActivePreviewBlock?: (() => void) | undefined;
  clearActivePreviewBlock?: (() => void) | undefined;
  clearPreviewContextMenu?: (() => void) | undefined;
  clearPreviewDropIndicator?: (() => void) | undefined;
  clearPreviewImageResizeControls?: (() => void) | undefined;
  clearSelectedImageOnlyIndex?: (() => void) | undefined;
  closestTemplateAssetPreviewNode?: ((node: Element | null) => Element | null) | undefined;
  commitInlinePreviewEdit?: (() => unknown) | undefined;
  findPreviewNodeForBlock?: ((index: unknown) => Element | null) | undefined;
  getActiveBlockIndex?: (() => unknown) | undefined;
  getActiveNodeKey?: (() => string) | undefined;
  getInlineEditNode?: (() => unknown) | undefined;
  getPreviewDocument?: (() => Document | null) | undefined;
  getPreviewInteractiveSelector?: (() => string) | undefined;
  getPreviewNodeBlockCount?: ((node: Element | null) => number) | undefined;
  getPreviewNodeIndex?: ((node: Element | null) => unknown) | undefined;
  getPreviewNodeKey?: ((node: Element) => string) | undefined;
  getSelectedImageOnlyIndex?: (() => unknown) | undefined;
  getStreamEditorScrollMetrics?: (() => unknown) | undefined;
  isEditorReady?: (() => boolean) | undefined;
  isGeneratedTemplateCoverPreviewNode?: ((node: Element | null) => boolean) | undefined;
  notify?: NotifyLike | undefined;
  rememberPreviewHistoryBaseline?: (() => void) | undefined;
  schedulePreviewRefresh?: (() => void) | undefined;
  setActivePreviewBlock?: ((index: unknown, options?: ActivePreviewBlockOptions) => void) | undefined;
  setShouldAutoScroll?: ((value: boolean) => void) | undefined;
  stream?: PreviewStreamState | undefined;
  syncPreviewToEditorPosition?: ((metrics: unknown, options?: ScrollSyncOptions) => void) | undefined;
};

type InlineStateLike = {
  originalHtml?: unknown | undefined;
  originalOuterHtml?: unknown | undefined;
};

type ReplaceEditingNodeOptions = {
  commitExisting?: boolean | undefined;
  historyBaselineHtml?: unknown | undefined;
  historyBaselineOuterHtml?: unknown | undefined;
  placeCaret?: boolean | undefined;
};

export type PreviewBlockFormattingOptions = {
  applyPreviewBlockTypography?: ((node: Element, tagName: string) => void) | undefined;
  clearInlinePreviewEditing?: (() => void) | undefined;
  getHeadingTags?: (() => string[]) | undefined;
  getInlineEditNode?: (() => unknown) | undefined;
  getStreamEditorScrollMetrics?: (() => unknown) | undefined;
  inlineState?: InlineStateLike | undefined;
  insertPreviewHtmlAtTargetIndex?: ((html: string, targetIndex: unknown, successText?: string) => boolean) | undefined;
  lockInlineCommit?: (() => void) | undefined;
  previewSourceBlockHtml?: ((tagName: string, html: string) => string) | undefined;
  rememberPreviewHistoryBaseline?: (() => void) | undefined;
  resolvePreviewInsertTargetIndex?: (() => unknown) | undefined;
  schedulePreviewRefreshAfterInlineCommit?: (() => void) | undefined;
  setSplitActivePreviewBlock?: ((index: number) => void) | undefined;
  startInlinePreviewEditing?: ((node: Element, options?: ReplaceEditingNodeOptions) => void) | undefined;
  stream?: PreviewStreamState | undefined;
  syncPreviewToolbarBlockValue?: ((node: Element, target?: unknown) => void) | undefined;
  syncPreviewToEditorPosition?: ((metrics: unknown, options?: ScrollSyncOptions) => void) | undefined;
};

function isHtmlElement(node: Element): node is HTMLElement {
  return "offsetWidth" in node && "offsetHeight" in node;
}

export function usePreviewBlockActions(options: PreviewBlockActionsOptions = {}) {
  const stream = options.stream as PreviewStreamState;
  const isEditorReady = options.isEditorReady || (() => false);
  const getPreviewDocument = options.getPreviewDocument || (() => null);
  const getPreviewNodeIndex = options.getPreviewNodeIndex || (() => null);
  const getPreviewNodeKey = options.getPreviewNodeKey || (() => "");
  const getPreviewNodeBlockCount = options.getPreviewNodeBlockCount || (() => 1);
  const getActiveBlockIndex = options.getActiveBlockIndex || (() => null);
  const getActiveNodeKey = options.getActiveNodeKey || (() => "");
  const getSelectedImageOnlyIndex = options.getSelectedImageOnlyIndex || (() => null);
  const getInlineEditNode = options.getInlineEditNode || (() => null);
  const getPreviewInteractiveSelector = options.getPreviewInteractiveSelector || (() => "");
  const closestTemplateAssetPreviewNode = options.closestTemplateAssetPreviewNode || ((node) => node);
  const findPreviewNodeForBlock = options.findPreviewNodeForBlock || (() => null);
  const isGeneratedTemplateCoverPreviewNode = options.isGeneratedTemplateCoverPreviewNode || (() => false);
  const commitInlinePreviewEdit = options.commitInlinePreviewEdit || (() => false);
  const rememberPreviewHistoryBaseline = options.rememberPreviewHistoryBaseline || (() => {});
  const clearPreviewImageResizeControls = options.clearPreviewImageResizeControls || (() => {});
  const setActivePreviewBlock = options.setActivePreviewBlock || (() => {});
  const clearActivePreviewBlock = options.clearActivePreviewBlock || (() => {});
  const clearSelectedImageOnlyIndex = options.clearSelectedImageOnlyIndex || (() => {});
  const setShouldAutoScroll = options.setShouldAutoScroll || (() => {});
  const schedulePreviewRefresh = options.schedulePreviewRefresh || (() => {});
  const syncPreviewToEditorPosition = options.syncPreviewToEditorPosition || (() => {});
  const getStreamEditorScrollMetrics = options.getStreamEditorScrollMetrics || (() => null);
  const applyActivePreviewBlock = options.applyActivePreviewBlock || (() => {});
  const notify = options.notify || {};
  let previewDraggedMoveBlockPayload: PreviewMoveBlockPayload | null = null;

  function canEditHtml(): boolean {
    return Boolean(isEditorReady() && stream?.contentFormat === "html");
  }

  function clearPreviewMoveBlockState(doc: Document | null = getPreviewDocument()) {
    if (doc?.body) {
      doc.querySelectorAll(".is-preview-dragging").forEach((node) => {
        node.classList.remove("is-preview-dragging");
      });
    }
    previewDraggedMoveBlockPayload = null;
    options.clearPreviewDropIndicator?.();
  }

  function previewMoveBlockPayload(event: DragEvent | null | undefined) {
    return readPreviewMoveBlockPayload(event, previewDraggedMoveBlockPayload);
  }

  function startPreviewMoveBlockDrag(event: DragEvent | null | undefined, moveNode: unknown) {
    if (!isDomElement(moveNode) || !canEditHtml() || !event?.dataTransfer) return false;
    const sourceIndex = getPreviewNodeIndex(moveNode);
    if (!Number.isFinite(Number(sourceIndex))) return false;
    clearPreviewImageResizeControls();
    if (isDomElement(getInlineEditNode())) {
      commitInlinePreviewEdit();
    }
    previewDraggedMoveBlockPayload = { sourceIndex: Number(sourceIndex) };
    moveNode.classList.add("is-preview-dragging");
    event.dataTransfer.effectAllowed = "move";
    event.dataTransfer.setData(MOVE_BLOCK_DRAG_MIME, JSON.stringify(previewDraggedMoveBlockPayload));
    event.dataTransfer.setData("text/plain", "move-image-block");
    try {
      const dragImage = isHtmlElement(moveNode) ? moveNode : (moveNode as HTMLElement);
      event.dataTransfer.setDragImage(
        dragImage,
        Math.min(48, dragImage.offsetWidth / 2),
        Math.min(48, dragImage.offsetHeight / 2)
      );
    } catch {
      // Custom drag images are best-effort across browser DOM states.
    }
    return true;
  }

  function movePreviewImageBlock(
    sourceIndex: unknown,
    targetIndex: unknown,
    placement: PreviewNodePlacement = "after"
  ) {
    if (!canEditHtml()) return false;
    if (isDomElement(getInlineEditNode())) {
      commitInlinePreviewEdit();
    }
    const result = moveHtmlSourceBlockRelative(stream.markdown, sourceIndex, targetIndex, placement);
    if (!result.moved || !result.html.trim() || result.html === stream.markdown) {
      return false;
    }
    rememberPreviewHistoryBaseline();
    stream.markdown = result.html;
    setActivePreviewBlock(Number.isFinite(Number(result.newIndex)) ? Number(result.newIndex) : Number(targetIndex), {
      nodeKey: "",
      pointerActive: true,
    });
    setShouldAutoScroll(false);
    schedulePreviewRefresh();
    nextTick(() => {
      applyActivePreviewBlock();
      syncPreviewToEditorPosition(getStreamEditorScrollMetrics(), { immediate: true });
    });
    notify.success?.("图片块已移动。");
    return true;
  }

  function deletePreviewBlockAtIndex(index: unknown, deleteOptions: DeletePreviewBlockOptions = {}) {
    const numericIndex = Number(index);
    if (!canEditHtml() || !Number.isFinite(numericIndex)) return false;
    const blockCount = Math.max(1, Math.floor(Number(deleteOptions.blockCount) || 1));
    const result = deleteHtmlSourceBlocksAtIndex(stream.markdown, numericIndex, blockCount);
    const nextHtml = result.html;
    if (!result.removed || nextHtml === stream.markdown) return false;
    rememberPreviewHistoryBaseline();
    clearPreviewImageResizeControls();
    stream.markdown = nextHtml;
    clearActivePreviewBlock();
    setShouldAutoScroll(false);
    schedulePreviewRefresh();
    nextTick(() => syncPreviewToEditorPosition(getStreamEditorScrollMetrics(), { immediate: true }));
    notify.success?.(result.removedPlaceholderCount ? "图片模块和占位说明已删除。" : "模块已删除。");
    return true;
  }

  function deleteGeneratedTemplateCoverBlock(blockNode: Element | null = null) {
    if (!canEditHtml()) return false;
    const sourceIndex = getPreviewNodeIndex(blockNode);
    const nextHtml = htmlSourceWithTemplateCoverHidden(stream.markdown, sourceIndex);
    if (!nextHtml.trim() || nextHtml === stream.markdown) return false;
    rememberPreviewHistoryBaseline();
    clearPreviewImageResizeControls();
    stream.markdown = nextHtml;
    clearActivePreviewBlock();
    setShouldAutoScroll(false);
    schedulePreviewRefresh();
    nextTick(() => syncPreviewToEditorPosition(getStreamEditorScrollMetrics(), { immediate: true }));
    notify.success?.("封面模块已删除。");
    return true;
  }

  function activePreviewDeleteBlockCount(index: unknown) {
    const target = findPreviewNodeForBlock(index);
    const root = closestTemplateAssetPreviewNode(target) || target;
    return getPreviewNodeBlockCount(root);
  }

  function deleteActivePreviewBlock() {
    const doc = getPreviewDocument();
    const activeNodeKey = getActiveNodeKey();
    const activeBlockIndex = getActiveBlockIndex();
    const activeNode = activeNodeKey
      ? Array.from(doc?.querySelectorAll?.(getPreviewInteractiveSelector()) || []).find(
          (node): node is Element => isDomElement(node) && getPreviewNodeKey(node) === activeNodeKey
        )
      : null;
    const target =
      (isDomElement(activeNode) ? activeNode : null) ||
      (Number.isFinite(Number(activeBlockIndex)) ? findPreviewNodeForBlock(activeBlockIndex) : null);
    const root = closestTemplateAssetPreviewNode(target) || target;
    if (isGeneratedTemplateCoverPreviewNode(root) && deleteGeneratedTemplateCoverBlock(root)) {
      return true;
    }
    if (!Number.isFinite(Number(activeBlockIndex))) return false;
    return deletePreviewBlockAtIndex(activeBlockIndex, {
      blockCount: activePreviewDeleteBlockCount(activeBlockIndex),
    });
  }

  function deletePreviewImageOnlyAtIndex(index: unknown) {
    const numericIndex = Number(index);
    if (!canEditHtml() || !Number.isFinite(numericIndex)) return false;
    const result = htmlSourceWithoutImagesAtIndex(stream.markdown, numericIndex);
    const nextHtml = result.html;
    const remainingText = result.remainingText;
    if (!result.changed) return false;
    if (!nextHtml || nextHtml === stream.markdown) return false;
    rememberPreviewHistoryBaseline();
    clearPreviewImageResizeControls();
    stream.markdown = nextHtml;
    clearSelectedImageOnlyIndex();
    setActivePreviewBlock(remainingText ? numericIndex : null, {
      nodeKey: "",
      pointerActive: Boolean(remainingText),
    });
    setShouldAutoScroll(false);
    schedulePreviewRefresh();
    nextTick(() => syncPreviewToEditorPosition(getStreamEditorScrollMetrics(), { immediate: true }));
    notify.success?.(remainingText ? "图片已删除，说明文字已保留。" : "图片已删除。");
    return true;
  }

  function resolvePreviewDeleteSourceIndex() {
    const inlineNode = getInlineEditNode();
    if (isDomElement(inlineNode)) return null;
    const activeBlockIndex = getActiveBlockIndex();
    return Number.isFinite(Number(activeBlockIndex)) ? Number(activeBlockIndex) : null;
  }

  function deleteCurrentPreviewSourceBlock() {
    const targetIndex = resolvePreviewDeleteSourceIndex();
    if (!Number.isFinite(Number(targetIndex))) {
      notify.info?.("先在右侧预览里选中要删除的模块");
      return false;
    }
    options.clearPreviewContextMenu?.();
    return deletePreviewBlockAtIndex(Number(targetIndex), {
      blockCount: activePreviewDeleteBlockCount(Number(targetIndex)),
    });
  }

  function deleteSelectedPreviewImageOnly() {
    const selectedImageOnlyIndex = getSelectedImageOnlyIndex();
    const activeBlockIndex = getActiveBlockIndex();
    if (
      Number.isFinite(Number(selectedImageOnlyIndex)) &&
      Number(selectedImageOnlyIndex) === Number(activeBlockIndex)
    ) {
      return deletePreviewImageOnlyAtIndex(activeBlockIndex);
    }
    return false;
  }

  return {
    activePreviewDeleteBlockCount,
    clearPreviewMoveBlockState,
    deleteActivePreviewBlock,
    deleteCurrentPreviewSourceBlock,
    deleteGeneratedTemplateCoverBlock,
    deletePreviewBlockAtIndex,
    deletePreviewImageOnlyAtIndex,
    deleteSelectedPreviewImageOnly,
    movePreviewImageBlock,
    previewMoveBlockPayload,
    resolvePreviewDeleteSourceIndex,
    startPreviewMoveBlockDrag,
  };
}

export function usePreviewBlockFormattingActions(options: PreviewBlockFormattingOptions = {}) {
  const stream = options.stream as PreviewStreamState;
  const inlineState = options.inlineState || {};
  const getInlineEditNode = options.getInlineEditNode || (() => null);
  const getHeadingTags = options.getHeadingTags || (() => []);
  const previewSourceBlockHtml = options.previewSourceBlockHtml || (() => "");
  const applyPreviewBlockTypography = options.applyPreviewBlockTypography || (() => {});
  const rememberPreviewHistoryBaseline = options.rememberPreviewHistoryBaseline || (() => {});
  const lockInlineCommit = options.lockInlineCommit || (() => {});
  const clearInlinePreviewEditing = options.clearInlinePreviewEditing || (() => {});
  const schedulePreviewRefreshAfterInlineCommit = options.schedulePreviewRefreshAfterInlineCommit || (() => {});
  const syncPreviewToEditorPosition = options.syncPreviewToEditorPosition || (() => {});
  const getStreamEditorScrollMetrics = options.getStreamEditorScrollMetrics || (() => null);
  const setSplitActivePreviewBlock = options.setSplitActivePreviewBlock || (() => {});
  const startInlinePreviewEditing = options.startInlinePreviewEditing || (() => {});
  const syncPreviewToolbarBlockValue = options.syncPreviewToolbarBlockValue || (() => {});
  const resolvePreviewInsertTargetIndex = options.resolvePreviewInsertTargetIndex || (() => null);
  const insertPreviewHtmlAtTargetIndex = options.insertPreviewHtmlAtTargetIndex || (() => false);

  function splitSelectionIntoBlock(nextTagName: unknown) {
    const node = getInlineEditNode();
    if (!isDomElement(node)) return false;
    const sourceIndex = Number(node.getAttribute("data-preview-source-index"));
    if (!Number.isFinite(sourceIndex) || stream.contentFormat !== "html") return false;
    const headingTags = getHeadingTags();
    const currentTag = String(node.tagName || "").toLowerCase();
    const targetTag = String(nextTagName || "").toLowerCase();
    if (!["p", "blockquote", ...headingTags].includes(currentTag)) return false;
    if (!["p", ...headingTags].includes(targetTag)) return false;
    if (currentTag === targetTag) return false;
    const range = getPreviewInlineRange(node);
    if (!range || range.collapsed || previewRangeCoversWholeNode(range, node)) return false;

    const selectedText = String(range.toString() || "")
      .replace(/\s+/g, " ")
      .trim();
    if (!selectedText) return false;

    const prefixRange = node.ownerDocument.createRange();
    prefixRange.selectNodeContents(node);
    prefixRange.setEnd(range.startContainer, range.startOffset);
    const suffixRange = node.ownerDocument.createRange();
    suffixRange.selectNodeContents(node);
    suffixRange.setStart(range.endContainer, range.endOffset);

    const prefixFragment = prefixRange.cloneContents();
    const selectedFragment = range.cloneContents();
    const suffixFragment = suffixRange.cloneContents();
    const prefixHtml = previewFragmentHtml(prefixFragment);
    const selectedHtml = previewFragmentHtml(selectedFragment);
    const suffixHtml = previewFragmentHtml(suffixFragment);
    const surroundingTag = currentTag === "blockquote" ? "blockquote" : currentTag;
    const parts = [];
    const hasPrefixText = Boolean(previewFragmentText(prefixFragment));
    const hasSuffixText = Boolean(previewFragmentText(suffixFragment));
    if (hasPrefixText) {
      parts.push(previewSourceBlockHtml(surroundingTag, prefixHtml));
    }
    parts.push(previewSourceBlockHtml(targetTag, selectedHtml || escapeHtml(selectedText)));
    if (hasSuffixText) {
      parts.push(previewSourceBlockHtml(surroundingTag, suffixHtml));
    }
    const replacementHtml = parts.join("");
    const nextHtml = replaceHtmlSourceBlockAtIndex(stream.markdown, sourceIndex, replacementHtml);
    if (!nextHtml.trim() || nextHtml === stream.markdown) return false;
    rememberPreviewHistoryBaseline();
    lockInlineCommit();
    stream.markdown = nextHtml;
    const selectedBlockIndex = sourceIndex + (hasPrefixText ? 1 : 0);
    const nextTypingBlockIndex = hasSuffixText
      ? selectedBlockIndex + 1
      : hasPrefixText
        ? sourceIndex
        : selectedBlockIndex;
    setSplitActivePreviewBlock(nextTypingBlockIndex);
    clearInlinePreviewEditing();
    schedulePreviewRefreshAfterInlineCommit();
    nextTick(() => syncPreviewToEditorPosition(getStreamEditorScrollMetrics(), { immediate: true }));
    return true;
  }

  function replaceEditingNode(nextTagName: string, replaceOptions: ReplaceEditingNodeOptions = {}) {
    const current = getInlineEditNode();
    if (!isDomElement(current) || !nextTagName) return false;
    const sourceRole = String(current.getAttribute("data-preview-source-role") || "").trim();
    if (sourceRole === "title" && nextTagName !== "h1") return false;
    const historyBaselineHtml = inlineState.originalHtml;
    const historyBaselineOuterHtml = inlineState.originalOuterHtml || serializePreviewEditedNode(current);
    const doc = current.ownerDocument;
    const replacement = doc.createElement(nextTagName);
    Array.from(current.attributes || []).forEach((attr) => {
      if (attr.name === "contenteditable" || attr.name === "spellcheck") return;
      replacement.setAttribute(attr.name, attr.value);
    });
    if (nextTagName !== "blockquote") {
      replacement.removeAttribute("data-quote-bg");
      replacement.removeAttribute("data-quote-accent");
      replacement.removeAttribute("data-quote-line");
      replacement.style.backgroundColor = "";
      replacement.style.borderLeft = "";
      replacement.style.borderLeftStyle = "";
      replacement.style.borderLeftWidth = "";
      replacement.style.borderLeftColor = "";
      replacement.style.borderRadius = "";
      replacement.style.padding = "";
    }
    if (nextTagName === "ul" || nextTagName === "ol") {
      const item = doc.createElement("li");
      item.innerHTML = current.innerHTML || "<br>";
      replacement.appendChild(item);
    } else if ((current.tagName || "").toLowerCase() === "ul" || (current.tagName || "").toLowerCase() === "ol") {
      const html = Array.from(current.querySelectorAll(":scope > li"))
        .map((item) => item.innerHTML.trim())
        .filter(Boolean)
        .join("<br>");
      replacement.innerHTML = html || "<br>";
    } else {
      replacement.innerHTML = current.innerHTML;
    }
    applyPreviewBlockTypography(replacement, nextTagName);
    preservePreviewAnnotationAttrs(current, replacement, { sourceKind: previewSourceKindForTag(nextTagName) });
    current.replaceWith(replacement);
    startInlinePreviewEditing(replacement, {
      placeCaret: false,
      commitExisting: false,
      historyBaselineHtml,
      historyBaselineOuterHtml,
      ...replaceOptions,
    });
    syncPreviewToolbarBlockValue(replacement);
    return true;
  }

  function toggleBlockTag(tagName: unknown) {
    const node = getInlineEditNode();
    if (!isDomElement(node)) return false;
    const currentTag = String(node.tagName || "").toLowerCase();
    const normalized = String(tagName || "").toLowerCase();
    if (!normalized) return false;
    return replaceEditingNode(currentTag === normalized ? "p" : normalized, { placeCaret: false });
  }

  function setBlockTag(tagName: unknown) {
    const node = getInlineEditNode();
    if (!isDomElement(node)) return false;
    const normalized = String(tagName || "").toLowerCase();
    if (!normalized) return false;
    return replaceEditingNode(normalized, { placeCaret: false });
  }

  function insertDividerAfterCurrent() {
    const node = getInlineEditNode();
    if (!isDomElement(node)) {
      return insertPreviewHtmlAtTargetIndex("<hr />", resolvePreviewInsertTargetIndex(), "分割线已插入");
    }
    const sourceIndex = Number(node.getAttribute("data-preview-source-index"));
    if (!Number.isFinite(sourceIndex) || stream.contentFormat !== "html") {
      return insertPreviewHtmlAtTargetIndex("<hr />", resolvePreviewInsertTargetIndex(), "分割线已插入");
    }
    const replacementHtml = `${serializePreviewEditedNode(node)}<hr />`;
    const nextHtml = replaceHtmlSourceBlockAtIndex(stream.markdown, sourceIndex, replacementHtml);
    clearInlinePreviewEditing();
    if (nextHtml !== stream.markdown) {
      rememberPreviewHistoryBaseline();
      stream.markdown = nextHtml;
    }
    schedulePreviewRefreshAfterInlineCommit();
    return true;
  }

  return {
    insertDividerAfterCurrent,
    replaceEditingNode,
    setBlockTag,
    splitSelectionIntoBlock,
    toggleBlockTag,
  };
}
