import { isDomElement } from "../../lib/dom";
import { applyPreviewDropIndicatorState, clearPreviewDropIndicatorState } from "../../lib/previewDragDrop";
import { isNativeTextFieldTarget, normalizedShortcutKey, usesPrimaryShortcutModifier } from "../../lib/previewEvents";
import {
  getPreviewInlineRange,
  previewRangeEndpointSnapshot,
  rangeBelongsToNode,
} from "../../lib/previewSelectionRange";
import { mountPreviewIframeToolbar } from "../../lib/previewToolbarMarkup";
import { forwardWheelAtScrollableBoundary } from "../../lib/scrollBoundary";

type Cleanup = () => void;

type RefLike<T = unknown> = {
  value: T;
};

type InlineInsertSnapshot = {
  end: unknown;
  sourceIndex: number;
  start: unknown;
};

type PreviewStreamState = {
  articleId?: unknown | undefined;
  contentFormat?: unknown | undefined;
  markdown: string;
};

export type PreviewToolbarInteractionStateOptions = {
  getInlineEditNode?: (() => unknown) | undefined;
  palette?: RefLike<string> | undefined;
  rememberInlineSelection?: ((node: unknown) => void) | undefined;
  restoreSelection?: ((node: Element) => void) | undefined;
};

type PreviewSelectInteractionEndOptions = {
  restore?: boolean | undefined;
};

export type PreviewInsertTargetCaptureOptions = {
  getActiveBlockIndex?: (() => unknown) | undefined;
  getInlineEditNode?: (() => Element | null) | undefined;
  stream?: PreviewStreamState | undefined;
  toolbarInteraction?: {
    getSavedRange?: (() => Range | null) | undefined;
  };
};

export type PreviewInsertTargetStateOptions = {
  captureInlineInsertSnapshot?: (() => InlineInsertSnapshot | null) | undefined;
  captureInsertTargetIndex?: (() => number | null) | undefined;
};

type PreviewDropIndicatorPlacement = "before" | "after";

type PreviewIframeToolbarMountOptions = {
  onCommand?: ((command: string, value?: string) => void) | undefined;
};

export type PreviewWorkbenchGlobalEventsOptions = {
  clearPreviewSelectionFromOutside?: ((event: MouseEvent) => void) | undefined;
  clearTemplateAssetDragState?: (() => void) | undefined;
  handleAccountSwitched?: (() => void) | undefined;
  handleWorkbenchShortcut?: ((event: KeyboardEvent, options: { allowNativeTextField: boolean }) => void) | undefined;
};

export type PreviewWorkbenchShortcutOptions = {
  commitInlinePreviewEdit?: (() => unknown) | undefined;
  deleteCurrentBlock?: (() => unknown) | undefined;
  getActiveBlockIndex?: (() => unknown) | undefined;
  getInlineEditNode?: (() => unknown) | undefined;
  hasRedo?: (() => boolean) | undefined;
  hasUndo?: (() => boolean) | undefined;
  isInlineEditEnabled?: (() => boolean) | undefined;
  isStreamEditorReady?: (() => boolean) | undefined;
  notify?: {
    info?: ((message: string) => unknown) | undefined;
  };
  runRedo?: (() => unknown) | undefined;
  runUndo?: (() => unknown) | undefined;
  saveDraft?: (() => unknown) | undefined;
  shouldShowStream?: (() => boolean) | undefined;
  stream?: PreviewStreamState | undefined;
};

type PreviewShortcutHandleOptions = {
  allowNativeTextField?: boolean | undefined;
};

type WriterResultWheelBridgeOptions = {
  selector?: string | undefined;
};

type ClosestTarget = EventTarget & {
  closest?: ((selector: string) => Element | null) | undefined;
};

export function usePreviewToolbarInteractionState(options: PreviewToolbarInteractionStateOptions = {}) {
  const palette = options.palette;
  const rememberInlineSelection = options.rememberInlineSelection || (() => {});
  const restoreSelection = options.restoreSelection || (() => {});
  const getInlineEditNode = options.getInlineEditNode || (() => null);

  let interactionUntil = 0;
  let savedRange: Range | null = null;
  let selectActive = false;

  function getInteractionUntil(): number {
    return interactionUntil;
  }

  function isSelectActive(): boolean {
    return selectActive;
  }

  function getSavedRange(): Range | null {
    return savedRange;
  }

  function setSavedRange(range: Range | null | undefined) {
    savedRange = range?.cloneRange ? range.cloneRange() : range || null;
  }

  function clearSavedRange() {
    savedRange = null;
  }

  function holdFocus() {
    interactionUntil = Date.now() + 900;
    rememberInlineSelection(getInlineEditNode());
  }

  function beginSelectInteraction() {
    selectActive = true;
    holdFocus();
  }

  function endSelectInteraction(endOptions: PreviewSelectInteractionEndOptions = {}) {
    const { restore = true } = endOptions;
    selectActive = false;
    interactionUntil = Date.now() + 120;
    if (!restore) return;
    window.setTimeout(() => {
      const node = getInlineEditNode();
      if (!selectActive && isDomElement(node)) {
        restoreSelection(node);
      }
    }, 0);
  }

  function openPalette(name: string) {
    holdFocus();
    if (palette) {
      palette.value = palette.value === name ? "" : name;
    }
  }

  function closePalette() {
    if (palette) {
      palette.value = "";
    }
  }

  function reset() {
    clearSavedRange();
    selectActive = false;
    interactionUntil = 0;
  }

  return {
    beginSelectInteraction,
    clearSavedRange,
    closePalette,
    endSelectInteraction,
    getInteractionUntil,
    getSavedRange,
    holdFocus,
    isSelectActive,
    openPalette,
    reset,
    setSavedRange,
  };
}

export function usePreviewInsertTargetCaptureActions(options: PreviewInsertTargetCaptureOptions = {}) {
  const stream = options.stream as PreviewStreamState;
  const toolbarInteraction = options.toolbarInteraction;
  const getInlineEditNode = options.getInlineEditNode || (() => null);
  const getActiveBlockIndex = options.getActiveBlockIndex || (() => null);

  function captureInlineInsertSnapshot(): InlineInsertSnapshot | null {
    const node = getInlineEditNode();
    if (!isDomElement(node) || stream.contentFormat !== "html") return null;
    if (String(node.getAttribute("data-preview-source-role") || "").trim() === "title") return null;
    const sourceIndex = Number(node.getAttribute("data-preview-source-index"));
    if (!Number.isFinite(sourceIndex)) return null;
    const savedRange = toolbarInteraction?.getSavedRange?.();
    const range =
      savedRange && rangeBelongsToNode(savedRange, node) ? savedRange.cloneRange() : getPreviewInlineRange(node);
    if (!range) return null;
    const start = previewRangeEndpointSnapshot(node, range.startContainer, range.startOffset);
    const end = previewRangeEndpointSnapshot(node, range.endContainer, range.endOffset);
    if (!start || !end) return null;
    return {
      sourceIndex,
      start,
      end,
    };
  }

  function captureInsertTargetIndex(): number | null {
    const sourceIndex = Number(getInlineEditNode()?.getAttribute?.("data-preview-source-index"));
    if (Number.isFinite(sourceIndex)) return sourceIndex;
    const activeIndex = getActiveBlockIndex();
    return Number.isFinite(Number(activeIndex)) ? Number(activeIndex) : null;
  }

  return {
    captureInlineInsertSnapshot,
    captureInsertTargetIndex,
  };
}

export function usePreviewInsertTargetState(options: PreviewInsertTargetStateOptions = {}) {
  const captureInsertTargetIndex = options.captureInsertTargetIndex || (() => null);
  const captureInlineInsertSnapshot = options.captureInlineInsertSnapshot || (() => null);

  let pendingInsertTargetIndex: number | null = null;
  let pendingInlineInsertSnapshot: InlineInsertSnapshot | null = null;
  let pendingImagePlaceholderTarget: unknown = null;

  function rememberInsertTargetIndex(): number | null {
    pendingInsertTargetIndex = captureInsertTargetIndex();
    return pendingInsertTargetIndex;
  }

  function resolveInsertTargetIndex(): number | null {
    return Number.isFinite(pendingInsertTargetIndex) ? pendingInsertTargetIndex : captureInsertTargetIndex();
  }

  function capturePendingInlineInsertSnapshot(): InlineInsertSnapshot | null {
    pendingInlineInsertSnapshot = captureInlineInsertSnapshot();
    return pendingInlineInsertSnapshot;
  }

  function getPendingInlineInsertSnapshot(): InlineInsertSnapshot | null {
    return pendingInlineInsertSnapshot;
  }

  function clearPendingInlineInsertSnapshot() {
    pendingInlineInsertSnapshot = null;
  }

  function getPendingImagePlaceholderTarget(): unknown {
    return pendingImagePlaceholderTarget;
  }

  function setPendingImagePlaceholderTarget(target: unknown) {
    pendingImagePlaceholderTarget = target || null;
  }

  function clearPendingImagePlaceholderTarget() {
    pendingImagePlaceholderTarget = null;
  }

  function setPendingInsertTargetIndex(index: unknown): number | null {
    pendingInsertTargetIndex = Number.isFinite(Number(index)) ? Number(index) : null;
    return pendingInsertTargetIndex;
  }

  function clearPendingInsertTargetIndex() {
    pendingInsertTargetIndex = null;
  }

  function clearPendingInsertTargetState() {
    clearPendingInlineInsertSnapshot();
    clearPendingInsertTargetIndex();
  }

  function clearAllPendingInsertState() {
    clearPendingImagePlaceholderTarget();
    clearPendingInsertTargetState();
  }

  return {
    capturePendingInlineInsertSnapshot,
    clearAllPendingInsertState,
    clearPendingImagePlaceholderTarget,
    clearPendingInlineInsertSnapshot,
    clearPendingInsertTargetIndex,
    clearPendingInsertTargetState,
    getPendingImagePlaceholderTarget,
    getPendingInlineInsertSnapshot,
    rememberInsertTargetIndex,
    resolveInsertTargetIndex,
    setPendingImagePlaceholderTarget,
    setPendingInsertTargetIndex,
  };
}

export function usePreviewDropIndicatorState() {
  let state: ReturnType<typeof applyPreviewDropIndicatorState> | null = null;

  function clear() {
    state = clearPreviewDropIndicatorState(state);
    return state;
  }

  function apply(targetNode: unknown, placement: PreviewDropIndicatorPlacement = "after") {
    state = applyPreviewDropIndicatorState(state, targetNode, placement);
    return state;
  }

  return {
    apply,
    clear,
  };
}

export function usePreviewIframeToolbarMount(options: PreviewIframeToolbarMountOptions = {}) {
  const onCommand = options.onCommand || (() => {});
  let cleanup: Cleanup | null = null;

  function clear() {
    if (cleanup) {
      cleanup();
    }
    cleanup = null;
  }

  function ensure(doc: Document | null | undefined): Cleanup | null {
    if (!doc?.body) return null;
    clear();
    cleanup = mountPreviewIframeToolbar(doc, {
      onCommand,
    });
    return cleanup;
  }

  return {
    clear,
    ensure,
  };
}

export function usePreviewWorkbenchGlobalEvents(options: PreviewWorkbenchGlobalEventsOptions = {}) {
  let cleanup: Cleanup | null = null;

  function dispose() {
    if (cleanup) {
      cleanup();
    }
    cleanup = null;
  }

  function bind() {
    dispose();

    const clearDrag = () => options.clearTemplateAssetDragState?.();
    const onAccountSwitched = () => options.handleAccountSwitched?.();
    const onGlobalKeydown = (event: KeyboardEvent) => {
      options.handleWorkbenchShortcut?.(event, { allowNativeTextField: false });
    };
    const onOutsideClick = (event: MouseEvent) => {
      options.clearPreviewSelectionFromOutside?.(event);
    };

    window.addEventListener("pip-studio-account-switched", onAccountSwitched);
    window.addEventListener("dragend", clearDrag, true);
    window.addEventListener("drop", clearDrag, true);
    window.addEventListener("keydown", onGlobalKeydown, true);
    window.addEventListener("click", onOutsideClick, true);

    cleanup = () => {
      window.removeEventListener("pip-studio-account-switched", onAccountSwitched);
      window.removeEventListener("dragend", clearDrag, true);
      window.removeEventListener("drop", clearDrag, true);
      window.removeEventListener("keydown", onGlobalKeydown, true);
      window.removeEventListener("click", onOutsideClick, true);
    };

    return cleanup;
  }

  return {
    bind,
    dispose,
  };
}

export function usePreviewWorkbenchShortcuts(options: PreviewWorkbenchShortcutOptions = {}) {
  const stream = options.stream as PreviewStreamState;
  const notify = options.notify;

  const getInlineEditNode = options.getInlineEditNode || (() => null);
  const getActiveBlockIndex = options.getActiveBlockIndex || (() => null);
  const isInlineEditEnabled = options.isInlineEditEnabled || (() => false);
  const isStreamEditorReady = options.isStreamEditorReady || (() => false);
  const shouldShowStream = options.shouldShowStream || (() => false);
  const hasUndo = options.hasUndo || (() => false);
  const hasRedo = options.hasRedo || (() => false);
  const commitInlinePreviewEdit = options.commitInlinePreviewEdit || (() => false);
  const saveDraft = options.saveDraft || (() => false);
  const runUndo = options.runUndo || (() => false);
  const runRedo = options.runRedo || (() => false);
  const deleteCurrentBlock = options.deleteCurrentBlock || (() => false);

  async function triggerSaveShortcut() {
    if (isDomElement(getInlineEditNode())) {
      commitInlinePreviewEdit();
    }
    if (!shouldShowStream() || (!isStreamEditorReady() && !stream.markdown.trim() && !stream.articleId)) {
      notify?.info?.("先生成或打开一篇正文再保存");
      return false;
    }
    return saveDraft();
  }

  function hasPreviewContext(): boolean {
    return (
      isInlineEditEnabled() &&
      (isDomElement(getInlineEditNode()) || Number.isFinite(Number(getActiveBlockIndex())) || hasUndo() || hasRedo())
    );
  }

  function handle(event: KeyboardEvent | null | undefined, handleOptions: PreviewShortcutHandleOptions = {}) {
    const { allowNativeTextField = false } = handleOptions;
    if (!event || event.defaultPrevented) return false;

    const key = normalizedShortcutKey(event);
    const hasPrimaryModifier = usesPrimaryShortcutModifier(event);
    const nativeTextField = isNativeTextFieldTarget(event.target, { inlineEditNode: getInlineEditNode() });

    if (hasPrimaryModifier && key === "s") {
      if (!shouldShowStream()) return false;
      event.preventDefault();
      event.stopPropagation();
      void triggerSaveShortcut();
      return true;
    }

    if (!hasPrimaryModifier || !hasPreviewContext()) return false;
    if (nativeTextField && !allowNativeTextField) return false;

    if (key === "z" && !event.shiftKey) {
      event.preventDefault();
      event.stopPropagation();
      runUndo();
      return true;
    }

    if (key === "z" && event.shiftKey) {
      event.preventDefault();
      event.stopPropagation();
      runRedo();
      return true;
    }

    if (key === "d" && !event.shiftKey) {
      event.preventDefault();
      event.stopPropagation();
      deleteCurrentBlock();
      return true;
    }

    return false;
  }

  return {
    handle,
    triggerSaveShortcut,
  };
}

const WRITER_RESULT_SCROLL_SELECTOR =
  ".writer-plan-result-panel .writer-result-panel-body, .writer-components-result-panel .writer-result-panel-body";

export function useWriterResultWheelBridge(options: WriterResultWheelBridgeOptions = {}) {
  const selector = options.selector || WRITER_RESULT_SCROLL_SELECTOR;

  let cleanup: Cleanup | null = null;

  function dispose() {
    if (cleanup) {
      cleanup();
    }
  }

  function bind() {
    dispose();
    const onWheel = (event: WheelEvent) => {
      const target = event.target as ClosestTarget | null;
      if (typeof target?.closest !== "function") return;
      const scrollEl = target.closest(selector);
      if (!scrollEl) return;
      forwardWheelAtScrollableBoundary(event, scrollEl);
    };
    window.addEventListener("wheel", onWheel, { passive: false, capture: true });
    cleanup = () => {
      window.removeEventListener("wheel", onWheel, { capture: true });
      cleanup = null;
    };
  }

  return {
    bind,
    dispose,
  };
}
