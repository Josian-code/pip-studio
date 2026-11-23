import { isDomElement } from "../../lib/dom";
import { shortcutTargetElement } from "../../lib/previewEvents";
import {
  createNodeEndRange,
  createPreviewCaretRangeFromPoint,
  getPreviewInlineRange,
  placeCaretAtEnd,
  rangeBelongsToNode,
} from "../../lib/previewSelectionRange";
import { normalizePreviewTableHeaderTextStyles } from "../../lib/previewTableDom";
import {
  normalizePreviewFontSize,
  previewFontSizeForNode,
  previewToolbarBlockTypeForNode,
} from "../../lib/previewToolbarMarkup";
import type {
  PreviewCaretOptions,
  PreviewFocusOptions,
  PreviewInlineState,
  RefLike,
  ToolbarInteractionState,
} from "./previewInlineTypes";

export type PreviewInlineSelectionStateOptions = {
  state?: PreviewInlineState | undefined;
  toolbarInteraction?: ToolbarInteractionState | undefined;
  toolbarBlockValue?: RefLike<string> | undefined;
  toolbarFontSizeValue?: RefLike<string> | undefined;
  getHeadingTags?: (() => string[]) | undefined;
};

function asStyledElement(node: Element): HTMLElement {
  return node as HTMLElement;
}

function elementFromNode(node: unknown): Element | null {
  if (isDomElement(node)) return node;
  if (node && typeof node === "object" && (node as Node).nodeType === Node.TEXT_NODE) {
    return (node as Text).parentElement;
  }
  return null;
}

function closestWithinRoot(element: Element | null, root: Element, selector: string): Element | null {
  if (!isDomElement(element) || !selector) return null;
  const matched = element.closest?.(selector);
  return isDomElement(matched) && root.contains(matched) ? matched : null;
}

function selectionStyleAnchor(root: Element): Element | null {
  const selection = root.ownerDocument?.defaultView?.getSelection?.();
  if (!selection || !selection.rangeCount) return null;
  const range = selection.getRangeAt(0);
  const candidates = [range.startContainer, selection.anchorNode, selection.focusNode];
  for (const candidate of candidates) {
    const element = elementFromNode(candidate);
    if (isDomElement(element) && root.contains(element)) return element;
  }
  return null;
}

function inlineFontElement(element: Element | null, root: Element): Element | null {
  let current: Element | null = element;
  while (isDomElement(current) && root.contains(current)) {
    if (normalizePreviewFontSize((current as HTMLElement).style?.fontSize || "")) {
      return current;
    }
    if (current === root) break;
    current = current.parentElement;
  }
  return null;
}

function ensureSelectOption(select: HTMLSelectElement, value: string): void {
  if (!value || Array.from(select.options).some((option) => option.value === value)) return;
  const option = select.ownerDocument.createElement("option");
  option.value = value;
  option.textContent = value;
  select.appendChild(option);
}

function syncIframeToolbarSelects(root: Element | null, blockValue: string, fontSizeValue: string): void {
  const doc = root?.ownerDocument;
  if (!doc) return;
  const blockSelect = doc.querySelector<HTMLSelectElement>("[data-preview-command='heading']");
  if (blockSelect) {
    blockSelect.value = blockValue || "paragraph";
  }
  const fontSizeSelect = doc.querySelector<HTMLSelectElement>("[data-preview-command='font-size']");
  if (fontSizeSelect) {
    ensureSelectOption(fontSizeSelect, fontSizeValue);
    fontSizeSelect.value = fontSizeValue || "16px";
  }
}

export function usePreviewInlineSelectionState(options: PreviewInlineSelectionStateOptions = {}) {
  const state = options.state || {};
  const toolbarInteraction = options.toolbarInteraction;
  const toolbarBlockValue = options.toolbarBlockValue;
  const toolbarFontSizeValue = options.toolbarFontSizeValue;
  const getHeadingTags = options.getHeadingTags || (() => []);

  function applyPreviewTableCellEditStyle(cell: unknown) {
    if (!isDomElement(cell)) return;
    const target = asStyledElement(cell);
    target.style.setProperty("padding", "10px 14px");
    target.style.setProperty("min-height", "44px");
    target.style.setProperty("height", "44px");
    target.style.setProperty("vertical-align", "middle");
    target.style.setProperty("box-sizing", "border-box");
  }

  function applyPreviewTableParagraphEditStyle(paragraph: unknown) {
    if (!isDomElement(paragraph)) return;
    const target = asStyledElement(paragraph);
    target.style.setProperty("margin", "0");
    target.style.setProperty("min-height", "24px");
    target.style.setProperty("line-height", "24px");
  }

  function ensurePreviewTableCellParagraph(cell: unknown): Element | null {
    if (!isDomElement(cell)) return null;
    applyPreviewTableCellEditStyle(cell);
    const directParagraph = cell.querySelector?.(":scope > p");
    if (isDomElement(directParagraph)) {
      applyPreviewTableParagraphEditStyle(directParagraph);
      if (!String(directParagraph.innerHTML || "").trim()) {
        directParagraph.innerHTML = "<br>";
      }
      normalizePreviewTableHeaderTextStyles(cell);
      return directParagraph;
    }

    const doc = cell.ownerDocument;
    if (!doc) return cell;
    const paragraph = doc.createElement("p");
    applyPreviewTableParagraphEditStyle(paragraph);
    while (cell.firstChild) {
      paragraph.appendChild(cell.firstChild);
    }
    if (!String(paragraph.innerHTML || "").trim()) {
      paragraph.innerHTML = "<br>";
    }
    cell.appendChild(paragraph);
    normalizePreviewTableHeaderTextStyles(cell);
    return paragraph;
  }

  function applyPreviewSelectionRange(doc: Document | null | undefined, range: Range | null | undefined) {
    const selection = doc?.defaultView?.getSelection?.();
    if (!selection || !range) return false;
    selection.removeAllRanges();
    selection.addRange(range);
    toolbarInteraction?.setSavedRange?.(range);
    return true;
  }

  function placePreviewCaretFromPointer(node: unknown, pointerOptions: PreviewCaretOptions = {}) {
    if (!isDomElement(node)) return false;
    const doc = node.ownerDocument;
    const candidate = shortcutTargetElement(pointerOptions.caretTarget);
    const tagName = String(node.tagName || "").toLowerCase();

    if (tagName === "table" && isDomElement(candidate)) {
      const cell = candidate.closest?.("td, th");
      if (isDomElement(cell) && node.contains(cell)) {
        const paragraph = ensurePreviewTableCellParagraph(cell);
        const pointRange = createPreviewCaretRangeFromPoint(doc, pointerOptions.clientX, pointerOptions.clientY);
        const range =
          pointRange && rangeBelongsToNode(pointRange, paragraph || cell)
            ? pointRange
            : createNodeEndRange(paragraph || cell);
        if (applyPreviewSelectionRange(doc, range)) {
          state.activeCell = cell;
          return true;
        }
      }
    }

    const pointRange = createPreviewCaretRangeFromPoint(doc, pointerOptions.clientX, pointerOptions.clientY);
    if (pointRange && rangeBelongsToNode(pointRange, node)) {
      return applyPreviewSelectionRange(doc, pointRange);
    }
    return false;
  }

  function focusPreviewEditableNode(node: unknown, focusOptions: PreviewFocusOptions = {}) {
    if (!isDomElement(node)) return false;
    const { placeCaret = true } = focusOptions;
    try {
      (node as HTMLElement).focus();
    } catch {
      // Detached preview nodes can reject focus during iframe refresh.
    }
    if (placeCaret) {
      placeCaretAtEnd(node);
    }
    return true;
  }

  function resolvePreviewToolbarStyleNodes(node: unknown = state.node, target: unknown = null) {
    const root = isDomElement(node) ? node : isDomElement(state.node) ? state.node : null;
    if (!isDomElement(root)) {
      return { blockNode: null, fontNode: null };
    }
    const headingTags = getHeadingTags();
    const blockSelector = [...headingTags, "p", "pre", "blockquote", "li", "td", "th"].join(",");
    const targetElement = elementFromNode(target);
    const selectionElement = selectionStyleAnchor(root);
    const anchor = targetElement && root.contains(targetElement) ? targetElement : selectionElement;
    const blockNode = closestWithinRoot(anchor, root, blockSelector) || (root.matches?.(blockSelector) ? root : root);
    const fontNode = inlineFontElement(anchor, root) || blockNode || root;
    return { blockNode, fontNode };
  }

  function syncPreviewToolbarBlockValue(node: unknown = state.node, target: unknown = null) {
    const { blockNode, fontNode } = resolvePreviewToolbarStyleNodes(node, target);
    const nextBlockValue = previewToolbarBlockTypeForNode(blockNode || node, getHeadingTags());
    const nextFontSizeValue = previewFontSizeForNode(fontNode || blockNode || node);
    if (toolbarBlockValue) toolbarBlockValue.value = nextBlockValue;
    if (toolbarFontSizeValue) toolbarFontSizeValue.value = nextFontSizeValue;
    syncIframeToolbarSelects(
      isDomElement(node) ? node : isDomElement(state.node) ? state.node : null,
      nextBlockValue,
      nextFontSizeValue
    );
  }

  function resolvePreviewInlineActiveCell(node: unknown = state.node, target: unknown = null) {
    if (!isDomElement(node)) return null;
    const candidate = shortcutTargetElement(target);
    if (isDomElement(candidate)) {
      const cell = candidate.closest?.("td, th");
      if (isDomElement(cell) && node.contains(cell)) {
        return cell;
      }
    }
    const selection = node.ownerDocument?.defaultView?.getSelection?.();
    const activeNodes = [selection?.anchorNode, selection?.focusNode].filter(Boolean) as Node[];
    for (const current of activeNodes) {
      const element = current.nodeType === Node.TEXT_NODE ? current.parentElement : current;
      if (!isDomElement(element)) continue;
      const cell = element?.closest?.("td, th");
      if (isDomElement(cell) && node.contains(cell)) {
        return cell;
      }
    }
    return isDomElement(state.activeCell) && node.contains(state.activeCell) ? state.activeCell : null;
  }

  function rememberPreviewInlineSelection(node: unknown = state.node, target: unknown = null) {
    if (!isDomElement(node)) return false;
    const range = getPreviewInlineRange(node);
    if (range) {
      toolbarInteraction?.setSavedRange?.(range);
    }
    syncPreviewToolbarBlockValue(node, target);
    const cell = resolvePreviewInlineActiveCell(node, target);
    if (isDomElement(cell)) {
      state.activeCell = cell;
    }
    return Boolean(range || cell);
  }

  function restorePreviewToolbarSelection(node: unknown) {
    if (!isDomElement(node)) return;
    focusPreviewEditableNode(node, { placeCaret: false });
    const selection = node.ownerDocument?.defaultView?.getSelection?.();
    if (!selection) return;
    const savedRange = toolbarInteraction?.getSavedRange?.();
    if (savedRange && rangeBelongsToNode(savedRange, node)) {
      selection.removeAllRanges();
      selection.addRange(savedRange.cloneRange());
      return;
    }
    const activeCell = resolvePreviewInlineActiveCell(node);
    const fallbackTarget = activeCell?.querySelector?.("p") || activeCell || node;
    const fallbackRange = createNodeEndRange(fallbackTarget);
    if (!fallbackRange) return;
    selection.removeAllRanges();
    selection.addRange(fallbackRange);
    toolbarInteraction?.setSavedRange?.(fallbackRange);
  }

  return {
    focusPreviewEditableNode,
    placePreviewCaretFromPointer,
    rememberPreviewInlineSelection,
    resolvePreviewInlineActiveCell,
    restorePreviewToolbarSelection,
    syncPreviewToolbarBlockValue,
  };
}
