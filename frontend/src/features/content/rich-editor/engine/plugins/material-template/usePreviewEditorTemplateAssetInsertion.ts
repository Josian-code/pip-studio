import { nextTick, ref } from "vue";

import { tagTemplateAssetHtml } from "./templateAssets";

type PreviewEditorSelectionRange = {
  from: number;
  to: number;
};

type PreviewEditorFocusPosition = "all" | "end" | "start" | boolean | number | null;
type PreviewEditorChain = {
  focus: (position?: PreviewEditorFocusPosition, options?: { scrollIntoView?: boolean }) => PreviewEditorChain;
  insertContent: (html: string) => PreviewEditorChain;
  run: () => unknown;
  setTextSelection: (range: PreviewEditorSelectionRange) => PreviewEditorChain;
};

type PreviewEditorLike = {
  chain: () => PreviewEditorChain;
  view?: {
    posAtCoords?: (coords: { left: number; top: number }) => { pos?: number } | null | undefined;
  };
};

type PreviewTemplateAssetInsertOptions = {
  componentId?: unknown | undefined;
  componentOrigin?: unknown | undefined;
};

type PreviewTemplateAssetDragPayload = {
  html?: unknown | undefined;
  componentId?: unknown | undefined;
  componentOrigin?: unknown | undefined;
};

type PreviewEditorTemplateAssetInsertionOptions = {
  getEditor?: (() => PreviewEditorLike | null) | undefined;
  getScrollHost?: (() => HTMLElement | null) | undefined;
  isReadOnly?: (() => boolean) | undefined;
  sanitizeHtml?: ((html: unknown) => string) | undefined;
  getScrollTop?: (() => number) | undefined;
  restoreScrollTop?: ((scrollTop: number) => void) | undefined;
  clampSelectionRange?: (() => PreviewEditorSelectionRange | null) | undefined;
  rememberSelection?: (() => void) | undefined;
  restoreSelectionRange?: ((range: PreviewEditorSelectionRange) => boolean) | undefined;
  bumpSelectionVersion?: (() => void) | undefined;
};

function parseTemplateAssetDragPayload(event: DragEvent): PreviewTemplateAssetDragPayload | null {
  const raw = event?.dataTransfer?.getData?.("application/x-pip-template-component") || "";
  if (!raw) return null;
  try {
    return JSON.parse(raw) as PreviewTemplateAssetDragPayload;
  } catch {
    return null;
  }
}

export function usePreviewEditorTemplateAssetInsertion(options: PreviewEditorTemplateAssetInsertionOptions = {}) {
  const getEditor = options.getEditor || (() => null);
  const getScrollHost = options.getScrollHost || (() => null);
  const isReadOnly = options.isReadOnly || (() => false);
  const sanitizeHtml = options.sanitizeHtml || ((html) => String(html || ""));
  const getScrollTop = options.getScrollTop || (() => 0);
  const restoreScrollTop = options.restoreScrollTop || (() => {});
  const clampSelectionRange = options.clampSelectionRange || (() => null);
  const rememberSelection = options.rememberSelection || (() => {});
  const restoreSelectionRange = options.restoreSelectionRange || (() => false);
  const bumpSelectionVersion = options.bumpSelectionVersion || (() => {});

  const assetDragActive = ref(false);

  function insertTemplateAssetHtml(html: unknown, insertOptions: PreviewTemplateAssetInsertOptions = {}) {
    const currentEditor = getEditor();
    if (isReadOnly() || !currentEditor) return false;
    const componentId = String(insertOptions.componentId || "").trim();
    const componentOrigin = String(insertOptions.componentOrigin || "").trim() === "system" ? "system" : "template";
    const taggedHtml = tagTemplateAssetHtml(html, componentId, componentOrigin);
    const safeHtml = sanitizeHtml(taggedHtml);
    if (!safeHtml.trim()) return false;
    const scrollTop = getScrollTop();
    const range = clampSelectionRange();
    let chain = currentEditor.chain().focus(null, { scrollIntoView: false });
    if (range) {
      chain = chain.setTextSelection(range);
    }
    chain.insertContent(safeHtml).run();
    rememberSelection();
    bumpSelectionVersion();
    nextTick(() => restoreScrollTop(scrollTop));
    return true;
  }

  function handleAssetDragOver(event: DragEvent) {
    if (!parseTemplateAssetDragPayload(event) || isReadOnly()) return;
    event.preventDefault();
    if (event.dataTransfer) event.dataTransfer.dropEffect = "copy";
    assetDragActive.value = true;
  }

  function handleAssetDragLeave(event: DragEvent) {
    const nextTarget = event.relatedTarget;
    if (nextTarget && getScrollHost()?.contains?.(nextTarget as Node)) return;
    assetDragActive.value = false;
  }

  function handleAssetDrop(event: DragEvent) {
    const payload = parseTemplateAssetDragPayload(event);
    assetDragActive.value = false;
    if (!payload || isReadOnly()) return;
    event.preventDefault();
    const pos = getEditor()?.view?.posAtCoords?.({ left: event.clientX, top: event.clientY });
    const dropPosition = pos?.pos;
    if (typeof dropPosition === "number" && Number.isFinite(dropPosition)) {
      restoreSelectionRange({ from: dropPosition, to: dropPosition });
    }
    insertTemplateAssetHtml(payload.html, {
      componentId: payload.componentId,
      componentOrigin: payload.componentOrigin,
    });
  }

  return {
    assetDragActive,
    handleAssetDragLeave,
    handleAssetDragOver,
    handleAssetDrop,
    insertTemplateAssetHtml,
  };
}
