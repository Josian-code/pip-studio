import { isDomElement } from "../../lib/dom";
import { previewNodeText } from "../../lib/previewAiContext";
import { getPreviewInlineRange } from "../../lib/previewSelectionRange";
import { normalizePreviewPlainTextHtml, unwrapPreviewAnchor } from "../../lib/previewTextEditing";
import type { NotifyLike, PreviewFocusOptions, RefLike } from "./previewInlineTypes";

export type PreviewInlineFormattingActionsOptions = {
  quoteAccentEnabled?: RefLike<boolean> | undefined;
  getInlineEditNode?: (() => unknown) | undefined;
  getHeadingTags?: (() => string[]) | undefined;
  clearTableFormatting?: ((node: Element) => boolean) | undefined;
  replacePreviewEditingNode?: ((tagName: string, options?: PreviewFocusOptions) => boolean) | undefined;
  restorePreviewToolbarSelection?: ((node: Element) => void) | undefined;
  rememberPreviewInlineSelection?: ((node?: unknown, target?: unknown) => boolean) | undefined;
  focusPreviewEditableNode?: ((node: unknown, options?: PreviewFocusOptions) => boolean) | undefined;
  notify?: NotifyLike | undefined;
};

function asStyledElement(node: Element): HTMLElement {
  return node as HTMLElement;
}

function closestElement(node: Node | null | undefined): Element | null {
  if (!node) return null;
  return node.nodeType === Node.TEXT_NODE ? node.parentElement : isDomElement(node) ? node : null;
}

function normalizePreviewLinkHref(value: unknown): string {
  const href = String(value || "").trim();
  if (!href || href === "https://" || href === "http://") return "";
  if (/^(?:https?:|mailto:|tel:|#)/i.test(href)) return href;
  return `https://${href}`;
}

function applyPreviewLinkStyle(anchor: HTMLAnchorElement): void {
  anchor.target = "_blank";
  anchor.rel = "noopener noreferrer";
  anchor.style.color = "#0066cc";
  anchor.style.textDecoration = "underline";
  anchor.style.textUnderlineOffset = "2px";
}

function applyInlineCodeStyle(code: HTMLElement): void {
  code.style.padding = "2px 5px";
  code.style.borderRadius = "5px";
  code.style.background = "rgba(27, 31, 35, 0.06)";
  code.style.color = "#d4380d";
  code.style.fontFamily = '"SF Mono", "JetBrains Mono", "Fira Code", Menlo, Consolas, monospace';
  code.style.fontSize = "0.88em";
  code.style.lineHeight = "1.45";
  code.style.whiteSpace = "break-spaces";
}

function unwrapElement(element: Element): boolean {
  if (!element.parentNode) return false;
  const parent = element.parentNode;
  while (element.firstChild) {
    parent.insertBefore(element.firstChild, element);
  }
  parent.removeChild(element);
  return true;
}

export function usePreviewInlineFormattingActions(options: PreviewInlineFormattingActionsOptions = {}) {
  const quoteAccentEnabled = options.quoteAccentEnabled;
  const getInlineEditNode = options.getInlineEditNode || (() => null);
  const getHeadingTags = options.getHeadingTags || (() => []);
  const clearTableFormatting = options.clearTableFormatting || (() => false);
  const replacePreviewEditingNode = options.replacePreviewEditingNode || (() => false);
  const restorePreviewToolbarSelection = options.restorePreviewToolbarSelection || (() => {});
  const rememberPreviewInlineSelection = options.rememberPreviewInlineSelection || (() => false);
  const focusPreviewEditableNode = options.focusPreviewEditableNode || (() => false);
  const notify = options.notify;

  function applyLinkToSelection(hrefValue: unknown) {
    const node = getInlineEditNode();
    if (!isDomElement(node)) return false;
    const href = normalizePreviewLinkHref(hrefValue);
    if (!href) return false;
    const doc = node.ownerDocument;
    restorePreviewToolbarSelection(node);
    const selection = doc.defaultView?.getSelection?.();
    const range = getPreviewInlineRange(node);
    if (!range) return false;

    const activeElement = closestElement(selection?.anchorNode);
    const activeAnchor = activeElement?.closest?.("a");
    if (range.collapsed && isDomElement(activeAnchor) && node.contains(activeAnchor)) {
      (activeAnchor as HTMLAnchorElement).href = href;
      applyPreviewLinkStyle(activeAnchor as HTMLAnchorElement);
      rememberPreviewInlineSelection(node);
      focusPreviewEditableNode(node, { placeCaret: false });
      return true;
    }

    const anchor = doc.createElement("a");
    anchor.href = href;
    applyPreviewLinkStyle(anchor);

    if (range.collapsed) {
      anchor.textContent = href;
    } else {
      const fragment = range.extractContents();
      fragment.querySelectorAll?.("a").forEach((childAnchor) => unwrapElement(childAnchor));
      anchor.appendChild(fragment);
    }

    range.deleteContents();
    range.insertNode(anchor);
    const nextRange = doc.createRange();
    nextRange.selectNodeContents(anchor);
    nextRange.collapse(false);
    selection?.removeAllRanges?.();
    selection?.addRange?.(nextRange);
    rememberPreviewInlineSelection(node, anchor);
    focusPreviewEditableNode(node, { placeCaret: false });
    return true;
  }

  function unlinkSelection() {
    const node = getInlineEditNode();
    if (!isDomElement(node)) return false;
    const doc = node.ownerDocument;
    restorePreviewToolbarSelection(node);
    const selection = doc.defaultView?.getSelection?.();
    const anchors = new Set<Element>();
    try {
      if (selection?.rangeCount) {
        const range = selection.getRangeAt(0);
        if (!range.collapsed) {
          node.querySelectorAll("a").forEach((anchor) => {
            try {
              if (range.intersectsNode(anchor)) anchors.add(anchor);
            } catch {
              // Some browsers reject intersectsNode for detached nodes.
            }
          });
        }
        const activeNodes = [selection?.anchorNode, selection?.focusNode].filter(Boolean) as Node[];
        activeNodes.forEach((current) => {
          const element = current.nodeType === Node.TEXT_NODE ? current.parentElement : current;
          if (!isDomElement(element)) return;
          const anchor = element?.closest?.("a");
          if (isDomElement(anchor) && node.contains(anchor)) {
            anchors.add(anchor);
          }
        });
      }
    } catch {
      // Ignore selection errors and use execCommand fallback.
    }
    let changed = false;
    anchors.forEach((anchor) => {
      changed = unwrapPreviewAnchor(anchor) || changed;
    });
    if (!changed) {
      try {
        doc.execCommand?.("unlink", false);
      } catch {
        return false;
      }
    }
    rememberPreviewInlineSelection(node);
    focusPreviewEditableNode(node, { placeCaret: false });
    return true;
  }

  function clearFormatting() {
    let node = getInlineEditNode();
    if (!isDomElement(node)) return false;
    const tagName = String(node.tagName || "").toLowerCase();
    if (tagName === "table") {
      return clearTableFormatting(node);
    }
    if (node.querySelector("img, video, svg")) {
      notify?.info?.("当前模块含有图片或图形，清除格式只对文字模块生效。");
      return false;
    }
    if (["blockquote", ...getHeadingTags(), "pre", "ul", "ol"].includes(tagName)) {
      replacePreviewEditingNode("p", { placeCaret: false });
      node = getInlineEditNode();
    }
    if (!isDomElement(node)) return false;
    const plainText = previewNodeText(node);
    node.innerHTML = normalizePreviewPlainTextHtml(plainText);
    asStyledElement(node).style.cssText = "";
    node.removeAttribute("data-quote-bg");
    node.removeAttribute("data-quote-accent");
    node.removeAttribute("data-quote-line");
    if (quoteAccentEnabled) quoteAccentEnabled.value = false;
    rememberPreviewInlineSelection(node);
    focusPreviewEditableNode(node, { placeCaret: false });
    return true;
  }

  function toggleInlineCode() {
    const node = getInlineEditNode();
    if (!isDomElement(node)) return false;
    const doc = node.ownerDocument;
    restorePreviewToolbarSelection(node);
    const selection = doc.defaultView?.getSelection?.();
    const range = getPreviewInlineRange(node);
    const activeElement = closestElement(selection?.anchorNode);
    const activeCode = activeElement?.closest?.("code");
    if (isDomElement(activeCode) && node.contains(activeCode)) {
      const lastChild = activeCode.lastChild;
      const parent = activeCode.parentNode;
      const nextRange = doc.createRange();
      unwrapElement(activeCode);
      if (lastChild?.parentNode) {
        nextRange.setStartAfter(lastChild);
        nextRange.collapse(true);
      } else if (parent) {
        nextRange.selectNodeContents(parent);
        nextRange.collapse(false);
      } else {
        nextRange.selectNodeContents(node);
        nextRange.collapse(false);
      }
      selection?.removeAllRanges?.();
      selection?.addRange?.(nextRange);
      rememberPreviewInlineSelection(node);
      focusPreviewEditableNode(node, { placeCaret: false });
      return true;
    }
    if (!range) return false;
    const code = doc.createElement("code");
    applyInlineCodeStyle(code);
    if (range.collapsed) {
      code.textContent = "代码";
    } else {
      code.appendChild(range.extractContents());
    }
    range.deleteContents();
    range.insertNode(code);
    const nextRange = doc.createRange();
    nextRange.selectNodeContents(code);
    nextRange.collapse(false);
    selection?.removeAllRanges?.();
    selection?.addRange?.(nextRange);
    rememberPreviewInlineSelection(node, code);
    focusPreviewEditableNode(node, { placeCaret: false });
    return true;
  }

  return {
    applyLinkToSelection,
    clearFormatting,
    toggleInlineCode,
    unlinkSelection,
  };
}
