import { isDomElement } from "../../lib/dom";
import { stripPreviewTransientState } from "@/features/content/rich-editor";
import { previewMoveBlockNodeFromTarget } from "../../lib/previewDragDrop";
import { clearPreviewInlineEditingState } from "../../lib/previewInlineEditing";
import {
  placeCaretAtEnd,
  placeCaretAtImageCaptionStart,
  placeCaretAtLastTextEnd,
} from "../../lib/previewSelectionRange";

type PreviewInteractionBindingState = {
  cleanup?: ((() => void) | null) | undefined;
  clickFocusTimer?: number | null | undefined;
  hoverNode?: Element | null | undefined;
  hoverNodeKey?: string | undefined;
  hoverPointerActive?: boolean | undefined;
};

type PreviewDropPlacement = "before" | "after";

type PreviewDropTargetInfo = {
  targetIndex?: unknown | undefined;
  targetBlockCount?: unknown | undefined;
  placement?: PreviewDropPlacement | string | undefined;
  targetNode?: unknown | undefined;
};

type PreviewMoveBlockPayload = {
  sourceIndex?: unknown | undefined;
};

type PreviewDragPayload = {
  html?: unknown | undefined;
  componentId?: unknown | undefined;
  componentOrigin?: unknown | undefined;
};

type StartInlinePreviewEditingOptions = {
  commitExisting?: boolean | undefined;
  placeCaret?: boolean | undefined;
  caretTarget?: EventTarget | null | undefined;
  clientX?: number | undefined;
  clientY?: number | undefined;
  preserveSelection?: boolean | undefined;
};

type InsertTemplateAssetOptions = {
  componentId?: unknown | undefined;
  componentOrigin?: unknown | undefined;
  targetIndex?: unknown | undefined;
  targetBlockCount?: unknown | undefined;
  placement?: unknown | undefined;
};

type SetActivePreviewBlockOptions = {
  nodeKey?: string | undefined;
  pointerActive?: boolean | undefined;
  apply?: boolean | undefined;
};

type WorkbenchShortcutOptions = {
  allowNativeTextField?: boolean | undefined;
};

export type PreviewInteractionBinderOptions = {
  state?: PreviewInteractionBindingState | undefined;
  getInlineEditNode?: (() => unknown) | undefined;
  getActiveBlockIndex?: (() => unknown) | undefined;
  getActiveNodeKey?: (() => unknown) | undefined;
  getSelectedImageOnlyIndex?: (() => unknown) | undefined;
  setSelectedImageOnlyIndex?: ((index: unknown) => void) | undefined;
  getInteractiveSelector?: (() => string) | undefined;
  getInlineEditableSelector?: (() => string) | undefined;
  isInlineEditEnabled?: (() => boolean) | undefined;
  isPreviewOnlyWorkbench?: (() => boolean) | undefined;
  isStreamEditorReady?: (() => boolean) | undefined;
  shouldShowTemplateAssetPalette?: (() => boolean) | undefined;
  closestTemplateAssetPreviewNode?: ((node: Element | null) => Element | null) | undefined;
  imagePlaceholderBlockFromTarget?: ((target: EventTarget | null) => unknown) | undefined;
  applyActivePreviewBlock?: (() => void) | undefined;
  applyHoverPreviewBlock?: (() => void) | undefined;
  applyPreviewDropIndicator?: ((targetNode: unknown, placement: unknown) => void) | undefined;
  clearHoverPreviewNode?: (() => void) | undefined;
  clearIdlePreviewInteractionFrames?: ((doc: Document) => void) | undefined;
  clearInlinePreviewEditing?: ((options?: { restore?: boolean }) => void) | undefined;
  clearPreviewContextMenu?: (() => void) | undefined;
  clearPreviewDropIndicator?: (() => void) | undefined;
  clearPreviewImageResizeControls?: (() => void) | undefined;
  clearPreviewInteractions?: (() => void) | undefined;
  clearPreviewMoveBlockState?: ((doc?: Document) => void) | undefined;
  clearPreviewSelectionState?: (() => void) | undefined;
  clearTemplateAssetDragState?: (() => void) | undefined;
  commitInlinePreviewEdit?: (() => boolean) | undefined;
  deleteActivePreviewBlock?: (() => boolean) | undefined;
  deletePreviewImageOnlyAtIndex?: ((index: unknown) => boolean) | undefined;
  ensureInlineImageRetryButtons?: ((doc: Document) => void) | undefined;
  ensurePreviewInteractionStyle?: ((doc: Document) => void) | undefined;
  ensurePreviewMovableImageBlocks?: ((doc: Document) => void) | undefined;
  focusEditorBlockFromPreview?: ((index: unknown) => void) | undefined;
  handleWorkbenchShortcut?: ((event: KeyboardEvent, options?: WorkbenchShortcutOptions) => boolean) | undefined;
  insertTemplateAssetHtmlIntoSource?: ((html: string, options?: InsertTemplateAssetOptions) => boolean) | undefined;
  movePreviewImageBlock?: ((sourceIndex: unknown, targetIndex: unknown, placement: unknown) => boolean) | undefined;
  openPreviewContextMenu?: ((doc: Document, target: Element, event: MouseEvent) => void) | undefined;
  openPreviewImagePlaceholderDialog?: ((block: Element) => boolean) | undefined;
  openPreviewLargeImageDialog?: ((image: unknown) => boolean) | undefined;
  previewDragPayload?: ((event: DragEvent) => PreviewDragPayload | null) | undefined;
  previewDropTargetInfo?: ((event: DragEvent) => PreviewDropTargetInfo) | undefined;
  previewMoveBlockPayload?: ((event: DragEvent) => PreviewMoveBlockPayload | null) | undefined;
  previewSourceTargetNode?: ((event: MouseEvent) => unknown) | undefined;
  rememberPreviewInlineSelection?: ((node: Element, target?: unknown) => boolean) | undefined;
  retryInlineImageGeneration?: ((slot: Element | null) => void | Promise<void>) | undefined;
  resetPreviewPointerState?: (() => void) | undefined;
  setActivePreviewBlockState?: ((index: unknown, options?: SetActivePreviewBlockOptions) => void) | undefined;
  setActivePreviewNode?: ((node: unknown) => void) | undefined;
  setHoverPreviewNode?: ((node: Element) => void) | undefined;
  startInlinePreviewEditing?: ((target: Element, options?: StartInlinePreviewEditingOptions) => void) | undefined;
  startPreviewMoveBlockDrag?: ((event: DragEvent, moveNode: Element) => void) | undefined;
  syncPreviewToolbarBlockValue?: ((node: Element, target?: unknown) => void) | undefined;
};

type ClosableEventTarget = EventTarget & {
  closest?: ((selector: string) => Element | null) | undefined;
};

const PREVIEW_CONTENT_HIT_SELECTOR =
  "img,svg,table,thead,tbody,tfoot,tr,td,th,li,a,button,input,textarea,select,video,canvas,[data-ai-inline-image-slot],[data-pip-image-placeholder]";
const PREVIEW_TEMPLATE_COMPONENT_ROOT_SELECTOR =
  "[data-template-component-root='1'], [data-ww-source='template-asset'], [data-template-asset-id]";
const PREVIEW_TRANSIENT_CLASS_SELECTOR = ".is-preview-active, .is-preview-hover, .is-preview-inline-editing";
const PREVIEW_IFRAME_TOOLBAR_SELECTOR = "#pip-preview-toolbar";

function closestFromTarget(target: EventTarget | null | undefined, selector: string): Element | null {
  const candidate = target as ClosableEventTarget | null | undefined;
  return typeof candidate?.closest === "function" ? candidate.closest(selector) : null;
}

function pointHitsTextContent(root: Element, event: MouseEvent): boolean {
  const doc = root.ownerDocument;
  const showText = doc.defaultView?.NodeFilter?.SHOW_TEXT || 4;
  const walker = doc.createTreeWalker(root, showText);
  const x = event.clientX;
  const y = event.clientY;
  let current = walker.nextNode();
  while (current) {
    if (String(current.textContent || "").trim()) {
      const range = doc.createRange();
      range.selectNodeContents(current);
      const getClientRects = (range as Range & { getClientRects?: () => DOMRectList }).getClientRects;
      if (typeof getClientRects !== "function") {
        range.detach?.();
        return root.contains(event.target as Node | null);
      }
      const rects = getClientRects.call(range) as DOMRectList;
      const hit = Array.from(rects).some(
        (rect) => x >= rect.left - 4 && x <= rect.right + 8 && y >= rect.top - 3 && y <= rect.bottom + 3
      );
      range.detach?.();
      if (hit) return true;
    }
    current = walker.nextNode();
  }
  return false;
}

function isPreviewContentHit(event: MouseEvent, target: Element): boolean {
  const directContent = closestFromTarget(event.target, PREVIEW_CONTENT_HIT_SELECTOR);
  if (directContent && target.contains(directContent)) return true;
  return pointHitsTextContent(target, event);
}

function hasNativePreviewTextSelection(doc: Document): boolean {
  const selection = doc.defaultView?.getSelection?.();
  return Boolean(
    selection && selection.rangeCount && !selection.isCollapsed && String(selection.toString() || "").trim()
  );
}

export function usePreviewInteractionBinder(options: PreviewInteractionBinderOptions = {}) {
  const state = options.state || {};
  const getInlineEditNode = options.getInlineEditNode || (() => null);
  const getActiveBlockIndex = options.getActiveBlockIndex || (() => null);
  const getActiveNodeKey = options.getActiveNodeKey || (() => "");
  const getSelectedImageOnlyIndex = options.getSelectedImageOnlyIndex || (() => null);
  const setSelectedImageOnlyIndex = options.setSelectedImageOnlyIndex || (() => {});
  const getInteractiveSelector = options.getInteractiveSelector || (() => "");
  const getInlineEditableSelector = options.getInlineEditableSelector || (() => "");
  const isInlineEditEnabled = options.isInlineEditEnabled || (() => false);
  const isPreviewOnlyWorkbench = options.isPreviewOnlyWorkbench || (() => false);
  const isStreamEditorReady = options.isStreamEditorReady || (() => false);
  const shouldShowTemplateAssetPalette = options.shouldShowTemplateAssetPalette || (() => false);
  const closestTemplateAssetPreviewNode = options.closestTemplateAssetPreviewNode || ((node) => node);

  const callbacks = {
    applyActivePreviewBlock: options.applyActivePreviewBlock || (() => {}),
    applyHoverPreviewBlock: options.applyHoverPreviewBlock || (() => {}),
    applyPreviewDropIndicator: options.applyPreviewDropIndicator || (() => {}),
    clearHoverPreviewNode: options.clearHoverPreviewNode || (() => {}),
    clearInlinePreviewEditing: options.clearInlinePreviewEditing || (() => {}),
    clearPreviewContextMenu: options.clearPreviewContextMenu || (() => {}),
    clearPreviewDropIndicator: options.clearPreviewDropIndicator || (() => {}),
    clearPreviewImageResizeControls: options.clearPreviewImageResizeControls || (() => {}),
    clearPreviewInteractions: options.clearPreviewInteractions || (() => {}),
    clearPreviewMoveBlockState: options.clearPreviewMoveBlockState || (() => {}),
    clearPreviewSelectionState: options.clearPreviewSelectionState || (() => {}),
    clearTemplateAssetDragState: options.clearTemplateAssetDragState || (() => {}),
    commitInlinePreviewEdit: options.commitInlinePreviewEdit || (() => false),
    deleteActivePreviewBlock: options.deleteActivePreviewBlock || (() => false),
    deletePreviewImageOnlyAtIndex: options.deletePreviewImageOnlyAtIndex || (() => false),
    ensureInlineImageRetryButtons: options.ensureInlineImageRetryButtons || (() => {}),
    ensurePreviewInteractionStyle: options.ensurePreviewInteractionStyle || (() => {}),
    ensurePreviewMovableImageBlocks: options.ensurePreviewMovableImageBlocks || (() => {}),
    focusEditorBlockFromPreview: options.focusEditorBlockFromPreview || (() => {}),
    handleWorkbenchShortcut: options.handleWorkbenchShortcut || (() => false),
    insertTemplateAssetHtmlIntoSource: options.insertTemplateAssetHtmlIntoSource || (() => false),
    movePreviewImageBlock: options.movePreviewImageBlock || (() => false),
    openPreviewContextMenu: options.openPreviewContextMenu || (() => {}),
    openPreviewImagePlaceholderDialog: options.openPreviewImagePlaceholderDialog || (() => false),
    openPreviewLargeImageDialog: options.openPreviewLargeImageDialog || (() => false),
    previewDragPayload: options.previewDragPayload || (() => null),
    previewDropTargetInfo: options.previewDropTargetInfo || (() => ({}) as PreviewDropTargetInfo),
    previewMoveBlockPayload: options.previewMoveBlockPayload || (() => null),
    previewSourceTargetNode: options.previewSourceTargetNode || (() => null),
    rememberPreviewInlineSelection: options.rememberPreviewInlineSelection || (() => false),
    retryInlineImageGeneration: options.retryInlineImageGeneration || (() => {}),
    resetPreviewPointerState: options.resetPreviewPointerState || null,
    setActivePreviewBlockState: options.setActivePreviewBlockState || (() => {}),
    setActivePreviewNode: options.setActivePreviewNode || (() => {}),
    setHoverPreviewNode: options.setHoverPreviewNode || (() => {}),
    startInlinePreviewEditing: options.startInlinePreviewEditing || (() => {}),
    startPreviewMoveBlockDrag: options.startPreviewMoveBlockDrag || (() => {}),
    syncPreviewToolbarBlockValue: options.syncPreviewToolbarBlockValue || (() => {}),
  };

  function clearClickFocusTimer() {
    if (state.clickFocusTimer) {
      window.clearTimeout(state.clickFocusTimer);
      state.clickFocusTimer = null;
    }
  }

  function resetPointerState() {
    if (callbacks.resetPreviewPointerState) {
      callbacks.resetPreviewPointerState();
      return;
    }
    callbacks.setActivePreviewBlockState(null, {
      nodeKey: "",
      pointerActive: false,
    });
    setSelectedImageOnlyIndex(null);
    state.hoverNode = null;
    state.hoverNodeKey = "";
    state.hoverPointerActive = false;
  }

  function clearTransientPreviewClasses(doc: Document) {
    doc.querySelectorAll(PREVIEW_TRANSIENT_CLASS_SELECTOR).forEach((node) => {
      node.classList.remove("is-preview-active", "is-preview-hover", "is-preview-inline-editing");
    });
  }

  function clearNativePreviewSelection(doc: Document) {
    doc.defaultView?.getSelection?.()?.removeAllRanges();
    const activeElement = doc.activeElement;
    if (typeof (activeElement as { blur?: unknown } | null)?.blur === "function") {
      (activeElement as unknown as { blur: () => void }).blur();
    }
  }

  function forceClearPreviewSelection(doc: Document) {
    clearClickFocusTimer();
    callbacks.clearPreviewContextMenu();
    callbacks.clearPreviewImageResizeControls();
    callbacks.clearPreviewDropIndicator();
    callbacks.clearHoverPreviewNode();
    clearPreviewInlineEditingState(doc.body);
    callbacks.clearPreviewSelectionState();
    setSelectedImageOnlyIndex(null);
    clearTransientPreviewClasses(doc);
    clearNativePreviewSelection(doc);
  }

  function forceClearPreviewSelectionAfterFrame(doc: Document) {
    forceClearPreviewSelection(doc);
    doc.defaultView?.requestAnimationFrame?.(() => forceClearPreviewSelection(doc));
    doc.defaultView?.setTimeout?.(() => forceClearPreviewSelection(doc), 80);
  }

  function previewInteractionTargetFromEvent(event: Event): Element | null {
    const rawTarget = closestFromTarget(event.target, getInteractiveSelector());
    const templateRoot = closestFromTarget(event.target, PREVIEW_TEMPLATE_COMPONENT_ROOT_SELECTOR);
    return closestTemplateAssetPreviewNode(rawTarget || templateRoot) || templateRoot || rawTarget;
  }

  function applyDirectHoverFrame(doc: Document, target: Element) {
    doc.querySelectorAll(".is-preview-hover").forEach((node) => node.classList.remove("is-preview-hover"));
    target.classList.add("is-preview-hover");
    state.hoverNode = target;
  }

  function isTemplateComponentPreviewNode(node: unknown): node is Element {
    if (!isDomElement(node)) return false;
    return Boolean(node.closest?.(PREVIEW_TEMPLATE_COMPONENT_ROOT_SELECTOR));
  }

  function lastEditablePreviewNode(root: Element): Element | null {
    const selector = getInlineEditableSelector();
    if (!selector) return isDomElement(root) ? root : null;
    const candidates = [
      ...(root.matches?.(selector) ? [root] : []),
      ...Array.from(root.querySelectorAll?.(selector) || []),
    ].filter(isDomElement);
    for (let index = candidates.length - 1; index >= 0; index -= 1) {
      const candidate = candidates[index];
      if (!candidate) continue;
      if (String(candidate.textContent || "").trim()) return candidate;
    }
    return candidates[candidates.length - 1] || root;
  }

  function pointInsideElementBox(target: Element | null | undefined, event: MouseEvent) {
    if (!isDomElement(target)) return false;
    const rect = target.getBoundingClientRect();
    return (
      event.clientX >= rect.left - 3 &&
      event.clientX <= rect.right + 3 &&
      event.clientY >= rect.top - 3 &&
      event.clientY <= rect.bottom + 3
    );
  }

  function targetFromHoverFrame(event: MouseEvent) {
    const hovered = state.hoverNode;
    if (isDomElement(hovered) && pointInsideElementBox(hovered, event)) {
      return hovered;
    }
    return null;
  }

  function elementFromSelectionNode(node: Node | null | undefined): Element | null {
    if (isDomElement(node)) return node;
    return node?.parentElement || null;
  }

  function inlineEditableTargetFromSelectionNode(node: Node | null | undefined): Element | null {
    const selector = getInlineEditableSelector();
    if (!selector) return null;
    return elementFromSelectionNode(node)?.closest?.(selector) || null;
  }

  function selectedInlinePreviewRange(doc: Document): { range: Range; target: Element } | null {
    if (!isInlineEditEnabled()) return null;
    const selection = doc.defaultView?.getSelection?.();
    if (!selection || !selection.rangeCount || selection.isCollapsed) return null;
    const range = selection.getRangeAt(0);
    if (!String(range.toString() || "").trim()) return null;
    const startTarget = inlineEditableTargetFromSelectionNode(range.startContainer);
    const endTarget = inlineEditableTargetFromSelectionNode(range.endContainer);
    if (!isDomElement(startTarget) || startTarget !== endTarget) return null;
    return {
      range,
      target: startTarget,
    };
  }

  function eventTargetIntersectsRange(event: Event, range: Range): boolean {
    const targetElement = elementFromSelectionNode(event.target as Node | null | undefined);
    if (!isDomElement(targetElement)) return true;
    try {
      return range.intersectsNode(targetElement);
    } catch {
      return true;
    }
  }

  function rememberSelectedInlinePreviewRange(doc: Document, event: Event | null = null) {
    const selected = selectedInlinePreviewRange(doc);
    if (!selected) return false;
    if (event && !eventTargetIntersectsRange(event, selected.range)) return false;
    clearClickFocusTimer();
    callbacks.clearPreviewImageResizeControls();
    setSelectedImageOnlyIndex(null);
    callbacks.setActivePreviewNode(closestTemplateAssetPreviewNode(selected.target) || selected.target);
    callbacks.startInlinePreviewEditing(selected.target, {
      commitExisting: true,
      placeCaret: false,
      caretTarget: null,
      preserveSelection: true,
    });
    callbacks.rememberPreviewInlineSelection(selected.target);
    return true;
  }

  function scheduleRememberSelectedInlinePreviewRange(doc: Document) {
    doc.defaultView?.setTimeout?.(() => {
      rememberSelectedInlinePreviewRange(doc);
    }, 0);
  }

  function scheduleSyncPreviewToolbarBlockValue(doc: Document, node: Element, target: unknown = null) {
    doc.defaultView?.setTimeout?.(() => {
      callbacks.syncPreviewToolbarBlockValue(node, target);
    }, 0);
  }

  function syncToolbarFromSelection(doc: Document) {
    if (!isInlineEditEnabled()) return false;
    const selection = doc.defaultView?.getSelection?.();
    if (!selection || !selection.rangeCount) return false;
    const target =
      inlineEditableTargetFromSelectionNode(selection.anchorNode) ||
      inlineEditableTargetFromSelectionNode(selection.focusNode);
    if (!isDomElement(target)) return false;
    const anchor = selection.anchorNode || selection.focusNode || target;
    callbacks.syncPreviewToolbarBlockValue(target, anchor);
    return true;
  }

  function startEditingPreviewBlankArea(target: Element, event: MouseEvent) {
    const editTarget = lastEditablePreviewNode(target);
    if (!isDomElement(editTarget)) return false;
    event.preventDefault();
    event.stopPropagation();
    clearClickFocusTimer();
    setSelectedImageOnlyIndex(null);
    callbacks.setActivePreviewNode(target);
    callbacks.startInlinePreviewEditing(editTarget, {
      placeCaret: true,
      caretTarget: null,
    });
    if (!placeCaretAtLastTextEnd(editTarget)) {
      placeCaretAtEnd(editTarget);
    }
    callbacks.rememberPreviewInlineSelection(editTarget);
    return true;
  }

  function bindPreviewInteractions(doc?: Document | null) {
    if (!doc) return;
    callbacks.clearPreviewInteractions();
    callbacks.clearInlinePreviewEditing();
    resetPointerState();
    callbacks.ensurePreviewInteractionStyle(doc);
    callbacks.ensureInlineImageRetryButtons(doc);
    callbacks.ensurePreviewMovableImageBlocks(doc);
    stripPreviewTransientState(doc.body);

    const onClick = (event: MouseEvent) => {
      if (closestFromTarget(event.target, PREVIEW_IFRAME_TOOLBAR_SELECTOR)) {
        return;
      }
      const retryButton = closestFromTarget(event.target, "[data-inline-image-retry]");
      if (retryButton) {
        event.preventDefault();
        event.stopPropagation();
        const slot = retryButton.closest("[data-ai-inline-image-slot]");
        void callbacks.retryInlineImageGeneration(slot);
        return;
      }
      if (closestFromTarget(event.target, ".pip-preview-context-menu")) {
        return;
      }
      if (closestFromTarget(event.target, ".pip-preview-image-resize-popover")) {
        return;
      }
      callbacks.clearPreviewContextMenu();
      callbacks.clearPreviewImageResizeControls();
      if (hasNativePreviewTextSelection(doc) && rememberSelectedInlinePreviewRange(doc, event)) {
        event.preventDefault();
        event.stopPropagation();
        return;
      }
      const inlineEditNode = getInlineEditNode();
      if (isDomElement(inlineEditNode) && inlineEditNode.contains(event.target as Node | null)) {
        const clickedEditableTarget = isInlineEditEnabled()
          ? closestFromTarget(event.target, getInlineEditableSelector())
          : null;
        if (isDomElement(clickedEditableTarget)) {
          callbacks.syncPreviewToolbarBlockValue(clickedEditableTarget, event.target);
          scheduleSyncPreviewToolbarBlockValue(doc, clickedEditableTarget, event.target);
          callbacks.rememberPreviewInlineSelection(clickedEditableTarget, event.target);
        } else {
          callbacks.syncPreviewToolbarBlockValue(inlineEditNode, event.target);
          scheduleSyncPreviewToolbarBlockValue(doc, inlineEditNode, event.target);
        }
        if (isPreviewOnlyWorkbench() && !isPreviewContentHit(event, inlineEditNode)) {
          event.preventDefault();
          event.stopPropagation();
          if (!placeCaretAtLastTextEnd(inlineEditNode)) {
            placeCaretAtEnd(inlineEditNode);
          }
          callbacks.rememberPreviewInlineSelection(inlineEditNode, event.target);
        }
        return;
      }
      const target = previewInteractionTargetFromEvent(event) || targetFromHoverFrame(event);
      if (!isDomElement(target)) {
        clearClickFocusTimer();
        if (isDomElement(getInlineEditNode())) {
          callbacks.commitInlinePreviewEdit();
        } else {
          callbacks.clearInlinePreviewEditing({ restore: false });
        }
        forceClearPreviewSelectionAfterFrame(doc);
        return;
      }
      const rawEditableTarget = isInlineEditEnabled()
        ? closestFromTarget(event.target, getInlineEditableSelector())
        : null;
      const editableTarget = rawEditableTarget;
      if (isDomElement(editableTarget)) {
        callbacks.syncPreviewToolbarBlockValue(editableTarget, event.target);
        scheduleSyncPreviewToolbarBlockValue(doc, editableTarget, event.target);
      }
      const editableContentHit = isDomElement(editableTarget) && isPreviewContentHit(event, editableTarget);
      const imagePlaceholderBlock = options.imagePlaceholderBlockFromTarget?.(event.target);
      if (isDomElement(imagePlaceholderBlock)) {
        event.preventDefault();
        event.stopPropagation();
        callbacks.clearPreviewImageResizeControls();
        setSelectedImageOnlyIndex(null);
        callbacks.openPreviewImagePlaceholderDialog(imagePlaceholderBlock);
        return;
      }
      const movableImageBlock = previewMoveBlockNodeFromTarget(event.target);
      clearClickFocusTimer();
      if (isDomElement(movableImageBlock) && closestFromTarget(event.target, "img")) {
        event.preventDefault();
        event.stopPropagation();
        callbacks.clearInlinePreviewEditing();
        callbacks.setActivePreviewNode(movableImageBlock);
        setSelectedImageOnlyIndex(Number(getActiveBlockIndex()));
        callbacks.openPreviewLargeImageDialog(closestFromTarget(event.target, "img"));
        return;
      }
      setSelectedImageOnlyIndex(null);
      if (isPreviewOnlyWorkbench() && !isPreviewContentHit(event, target)) {
        if (startEditingPreviewBlankArea(target, event)) {
          return;
        }
        event.preventDefault();
        event.stopPropagation();
        if (isDomElement(getInlineEditNode())) {
          callbacks.commitInlinePreviewEdit();
        } else {
          callbacks.clearInlinePreviewEditing({ restore: false });
        }
        forceClearPreviewSelectionAfterFrame(doc);
        return;
      }
      if (isPreviewOnlyWorkbench() && isDomElement(editableTarget) && editableContentHit) {
        event.preventDefault();
        event.stopPropagation();
        callbacks.startInlinePreviewEditing(editableTarget, {
          placeCaret: false,
          caretTarget: event.target,
          clientX: event.clientX,
          clientY: event.clientY,
        });
        callbacks.syncPreviewToolbarBlockValue(editableTarget, event.target);
        scheduleSyncPreviewToolbarBlockValue(doc, editableTarget, event.target);
        callbacks.rememberPreviewInlineSelection(editableTarget, event.target);
        return;
      }
      if (isDomElement(editableTarget)) {
        state.clickFocusTimer = window.setTimeout(() => {
          state.clickFocusTimer = null;
          callbacks.setActivePreviewNode(target);
          if (Number.isFinite(Number(getActiveBlockIndex()))) {
            callbacks.focusEditorBlockFromPreview(getActiveBlockIndex());
          }
        }, 220);
        return;
      }
      event.preventDefault();
      event.stopPropagation();
      callbacks.setActivePreviewNode(target);
      if (Number.isFinite(Number(getActiveBlockIndex()))) {
        callbacks.focusEditorBlockFromPreview(getActiveBlockIndex());
      }
    };

    const onDoubleClick = (event: MouseEvent) => {
      if (!isInlineEditEnabled()) return;
      clearClickFocusTimer();
      const rawTarget = closestFromTarget(event.target, getInlineEditableSelector());
      const target = rawTarget;
      if (!isDomElement(target)) return;
      if (isPreviewOnlyWorkbench() && !isPreviewContentHit(event, target)) {
        const templateTarget = previewInteractionTargetFromEvent(event);
        if (isDomElement(templateTarget)) {
          startEditingPreviewBlankArea(templateTarget, event);
          return;
        }
        event.preventDefault();
        event.stopPropagation();
        if (isDomElement(getInlineEditNode())) {
          callbacks.commitInlinePreviewEdit();
        } else {
          callbacks.clearInlinePreviewEditing({ restore: false });
        }
        forceClearPreviewSelectionAfterFrame(doc);
        return;
      }
      const movableImageBlock = previewMoveBlockNodeFromTarget(event.target);
      if (isDomElement(movableImageBlock) && closestFromTarget(event.target, "img")) {
        event.preventDefault();
        event.stopPropagation();
        callbacks.clearPreviewImageResizeControls();
        setSelectedImageOnlyIndex(null);
        callbacks.startInlinePreviewEditing(movableImageBlock, { placeCaret: false });
        if (!placeCaretAtImageCaptionStart(movableImageBlock)) {
          placeCaretAtEnd(movableImageBlock);
        }
        callbacks.rememberPreviewInlineSelection(movableImageBlock);
        return;
      }
      setSelectedImageOnlyIndex(null);
      event.preventDefault();
      event.stopPropagation();
      callbacks.startInlinePreviewEditing(target, {
        caretTarget: event.target,
        clientX: event.clientX,
        clientY: event.clientY,
      });
    };

    const onContextMenu = (event: MouseEvent) => {
      if (!isInlineEditEnabled()) return;
      const target = callbacks.previewSourceTargetNode(event);
      if (!isDomElement(target)) return;
      event.preventDefault();
      event.stopPropagation();
      callbacks.clearPreviewImageResizeControls();
      setSelectedImageOnlyIndex(null);
      callbacks.setActivePreviewNode(target);
      callbacks.openPreviewContextMenu(doc, target, event);
    };

    const onMouseUp = (event: MouseEvent) => {
      if (event.button !== 0 || event.ctrlKey || closestFromTarget(event.target, ".pip-preview-context-menu")) return;
      scheduleRememberSelectedInlinePreviewRange(doc);
    };

    const onSelectionChange = () => {
      syncToolbarFromSelection(doc);
    };

    const syncHoverFromPointerEvent = (event: PointerEvent) => {
      if (event.buttons || hasNativePreviewTextSelection(doc)) {
        return;
      }
      const target = previewInteractionTargetFromEvent(event);
      if (isDomElement(target)) {
        callbacks.setHoverPreviewNode(target);
        applyDirectHoverFrame(doc, target);
      } else {
        state.hoverNode = null;
        callbacks.clearHoverPreviewNode();
      }
    };

    const onPointerOut = (event: PointerEvent) => {
      const related = event.relatedTarget;
      if (!related || !doc.contains(related as Node)) {
        state.hoverNode = null;
        callbacks.clearHoverPreviewNode();
      }
    };

    const onDragStart = (event: DragEvent) => {
      const moveNode = previewMoveBlockNodeFromTarget(event.target);
      if (!isDomElement(moveNode)) return;
      callbacks.setActivePreviewNode(moveNode);
      callbacks.startPreviewMoveBlockDrag(event, moveNode);
    };

    const onDragOver = (event: DragEvent) => {
      const movePayload = callbacks.previewMoveBlockPayload(event);
      if (movePayload && isStreamEditorReady()) {
        event.preventDefault();
        if (event.dataTransfer) event.dataTransfer.dropEffect = "move";
        const dropTarget = callbacks.previewDropTargetInfo(event);
        if (
          Number.isFinite(Number(dropTarget.targetIndex)) &&
          Number(dropTarget.targetIndex) !== Number(movePayload.sourceIndex)
        ) {
          callbacks.setActivePreviewBlockState(Number(movePayload.sourceIndex), {
            nodeKey: "",
            pointerActive: true,
          });
          callbacks.applyActivePreviewBlock();
          callbacks.applyPreviewDropIndicator(dropTarget.targetNode, dropTarget.placement);
        } else {
          callbacks.clearPreviewDropIndicator();
        }
        return;
      }
      if (!shouldShowTemplateAssetPalette() || !callbacks.previewDragPayload(event) || !isStreamEditorReady()) return;
      event.preventDefault();
      if (event.dataTransfer) event.dataTransfer.dropEffect = "copy";
      const dropTarget = callbacks.previewDropTargetInfo(event);
      if (Number.isFinite(Number(dropTarget.targetIndex))) {
        callbacks.setActivePreviewNode(dropTarget.targetNode);
        callbacks.applyPreviewDropIndicator(dropTarget.targetNode, dropTarget.placement);
      } else {
        callbacks.clearPreviewDropIndicator();
      }
    };

    const onDrop = (event: DragEvent) => {
      const movePayload = callbacks.previewMoveBlockPayload(event);
      if (movePayload && isStreamEditorReady()) {
        event.preventDefault();
        event.stopPropagation();
        const dropTarget = callbacks.previewDropTargetInfo(event);
        callbacks.movePreviewImageBlock(movePayload.sourceIndex, dropTarget.targetIndex, dropTarget.placement);
        callbacks.clearPreviewMoveBlockState(doc);
        return;
      }
      const payload = callbacks.previewDragPayload(event);
      if (!shouldShowTemplateAssetPalette() || !payload || !isStreamEditorReady()) return;
      event.preventDefault();
      event.stopPropagation();
      const dropTarget = callbacks.previewDropTargetInfo(event);
      callbacks.insertTemplateAssetHtmlIntoSource(String(payload.html || ""), {
        componentId: payload.componentId,
        componentOrigin: payload.componentOrigin,
        targetIndex: dropTarget.targetIndex,
        targetBlockCount: dropTarget.targetBlockCount,
        placement: dropTarget.placement,
      });
      callbacks.clearTemplateAssetDragState();
    };

    const onDragLeave = (event: DragEvent) => {
      if (!event.relatedTarget || !doc.contains(event.relatedTarget as Node)) {
        callbacks.clearPreviewDropIndicator();
      }
    };

    const onDragEnd = () => {
      callbacks.clearPreviewMoveBlockState(doc);
    };

    const onKeydown = (event: KeyboardEvent) => {
      if (getInlineEditNode()) return;
      if (callbacks.handleWorkbenchShortcut(event, { allowNativeTextField: true })) return;
      if (event.defaultPrevented || event.metaKey || event.ctrlKey || event.altKey) return;
      if (
        (event.key === "Delete" || event.key === "Backspace") &&
        (Number.isFinite(Number(getActiveBlockIndex())) || getActiveNodeKey())
      ) {
        event.preventDefault();
        event.stopPropagation();
        callbacks.clearPreviewContextMenu();
        callbacks.clearPreviewImageResizeControls();
        if (
          Number.isFinite(Number(getSelectedImageOnlyIndex())) &&
          Number(getSelectedImageOnlyIndex()) === Number(getActiveBlockIndex()) &&
          callbacks.deletePreviewImageOnlyAtIndex(getActiveBlockIndex())
        ) {
          return;
        }
        setSelectedImageOnlyIndex(null);
        callbacks.deleteActivePreviewBlock();
      }
      if (event.key === "Escape") {
        callbacks.clearPreviewContextMenu();
        callbacks.clearPreviewImageResizeControls();
      }
    };

    doc.addEventListener("click", onClick, true);
    doc.addEventListener("dblclick", onDoubleClick, true);
    doc.addEventListener("contextmenu", onContextMenu, true);
    doc.addEventListener("mouseup", onMouseUp, true);
    doc.addEventListener("selectionchange", onSelectionChange);
    doc.addEventListener("pointermove", syncHoverFromPointerEvent, true);
    doc.addEventListener("pointerout", onPointerOut, true);
    doc.addEventListener("dragstart", onDragStart, true);
    doc.addEventListener("dragover", onDragOver, true);
    doc.addEventListener("drop", onDrop, true);
    doc.addEventListener("dragleave", onDragLeave, true);
    doc.addEventListener("dragend", onDragEnd, true);
    doc.addEventListener("keydown", onKeydown, true);
    state.cleanup = () => {
      doc.removeEventListener("click", onClick, true);
      doc.removeEventListener("dblclick", onDoubleClick, true);
      doc.removeEventListener("contextmenu", onContextMenu, true);
      doc.removeEventListener("mouseup", onMouseUp, true);
      doc.removeEventListener("selectionchange", onSelectionChange);
      doc.removeEventListener("pointermove", syncHoverFromPointerEvent, true);
      doc.removeEventListener("pointerout", onPointerOut, true);
      doc.removeEventListener("dragstart", onDragStart, true);
      doc.removeEventListener("dragover", onDragOver, true);
      doc.removeEventListener("drop", onDrop, true);
      doc.removeEventListener("dragleave", onDragLeave, true);
      doc.removeEventListener("dragend", onDragEnd, true);
      doc.removeEventListener("keydown", onKeydown, true);
    };
    callbacks.applyActivePreviewBlock();
    callbacks.applyHoverPreviewBlock();
    doc.defaultView?.requestAnimationFrame?.(() => options.clearIdlePreviewInteractionFrames?.(doc));
  }

  return {
    bindPreviewInteractions,
  };
}
