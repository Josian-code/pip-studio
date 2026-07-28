import { nextTick, ref, watch, type WatchSource } from "vue";

import { syncElementAttrs } from "../../lib/previewEditedNode";
import { forwardWheelAtScrollableBoundary } from "../../lib/scrollBoundary";
import { normalizePreviewTableGrid } from "../../lib/previewTableDom";

type PreviewFrameRenderOptions = {
  force?: unknown | undefined;
};

type PreviewFrameSyncOptions = {
  immediate?: unknown | undefined;
  shouldSkip?: (() => unknown) | undefined;
};

interface PreviewScrollSyncBridgeOptions {
  [key: string]: unknown;
  behavior?: ScrollBehavior | undefined;
  immediate?: boolean | undefined;
  progress?: unknown | undefined;
}

export type PreviewFrameRendererOptions = {
  applyPendingPreviewScrollRestore?: (() => unknown) | undefined;
  applyPreviewQualityMarks?: (() => unknown) | undefined;
  bindPreviewInteractions?: ((doc: Document) => unknown) | undefined;
  bindStreamEditorScrollBridge?: (() => unknown) | undefined;
  cancelPreviewSmoothScroll?: (() => unknown) | undefined;
  clearPreviewToolbar?: (() => unknown) | undefined;
  ensureInlineImageRetryButtons?: ((doc: Document) => unknown) | undefined;
  ensurePreviewMovableImageBlocks?: ((doc: Document) => unknown) | undefined;
  fallbackHtmlDocument?: ((html: unknown) => string) | undefined;
  getBlankPreviewDoc?: (() => string) | undefined;
  getCurrentSrcdoc?: (() => unknown) | undefined;
  getPreviewDocument?: (() => Document | null) | undefined;
  getPreviewFrame?: (() => unknown) | undefined;
  getPreviewScrollRatio?: (() => unknown) | undefined;
  getStreamEditorScrollMetrics?: (() => unknown) | undefined;
  isStreamingHtml?: (() => unknown) | undefined;
  normalizePreviewDocument?: ((html: unknown) => string) | undefined;
  setPreviewScrollLockUntil?: ((value: unknown) => unknown) | undefined;
  shouldSkipSyncSource?: (() => unknown) | undefined;
  syncEditorScrollToPreview?: (() => unknown) | undefined;
  syncPreviewScrollToRatio?: ((ratio: unknown, options?: PreviewScrollSyncBridgeOptions) => unknown) | undefined;
  syncPreviewToEditorPosition?: ((metrics: unknown, options?: PreviewScrollSyncBridgeOptions) => unknown) | undefined;
  syncSource?: WatchSource<unknown> | null | undefined;
};

export function usePreviewFrameRenderer(options: PreviewFrameRendererOptions = {}) {
  const PREVIEW_VIEWPORT_STYLE_ID = "pip-studio-preview-viewport-style";
  const previewFrameBootDoc = ref("");
  let previewFrameReady = false;
  let previewRenderedSrcdoc = "";
  let streamingPreviewFrameHydrated = false;
  let previewFrameCleanup: (() => void) | null = null;

  const getPreviewDocument = options.getPreviewDocument || (() => null);
  const getPreviewFrame = options.getPreviewFrame || (() => null);
  const getCurrentSrcdoc = options.getCurrentSrcdoc || (() => "");
  const getBlankPreviewDoc = options.getBlankPreviewDoc || (() => "");
  const isStreamingHtml = options.isStreamingHtml || (() => false);
  const fallbackHtmlDocument = options.fallbackHtmlDocument || ((html) => String(html || ""));
  const normalizePreviewDocument = options.normalizePreviewDocument || ((html) => String(html || ""));
  const clearPreviewToolbar = options.clearPreviewToolbar || (() => {});
  const cancelPreviewSmoothScroll = options.cancelPreviewSmoothScroll || (() => {});
  const setPreviewScrollLockUntil = options.setPreviewScrollLockUntil || (() => {});
  const syncEditorScrollToPreview = options.syncEditorScrollToPreview || (() => {});
  const applyPendingPreviewScrollRestore = options.applyPendingPreviewScrollRestore || (() => false);
  const syncPreviewToEditorPosition = options.syncPreviewToEditorPosition || (() => false);
  const getStreamEditorScrollMetrics = options.getStreamEditorScrollMetrics || (() => null);
  const syncPreviewScrollToRatio = options.syncPreviewScrollToRatio || (() => {});
  const getPreviewScrollRatio = options.getPreviewScrollRatio || (() => 0);
  const bindStreamEditorScrollBridge = options.bindStreamEditorScrollBridge || (() => {});
  const bindPreviewInteractions = options.bindPreviewInteractions || (() => {});
  const applyPreviewQualityMarks = options.applyPreviewQualityMarks || (() => {});
  const ensureInlineImageRetryButtons = options.ensureInlineImageRetryButtons || (() => {});
  const ensurePreviewMovableImageBlocks = options.ensurePreviewMovableImageBlocks || (() => {});
  const syncSource = options.syncSource || null;

  function resetPreviewFrameState() {
    previewFrameReady = false;
    previewRenderedSrcdoc = "";
    streamingPreviewFrameHydrated = false;
    previewFrameBootDoc.value = "";
  }

  function ensurePreviewViewportStyle(doc: Document | null | undefined) {
    if (!doc?.head) return;
    if (doc.getElementById(PREVIEW_VIEWPORT_STYLE_ID)) return;
    const style = doc.createElement("style");
    style.id = PREVIEW_VIEWPORT_STYLE_ID;
    style.textContent = `
      html,
      body {
        scrollbar-width: none !important;
        -ms-overflow-style: none !important;
      }

      html::-webkit-scrollbar,
      body::-webkit-scrollbar,
      *::-webkit-scrollbar {
        width: 0 !important;
        height: 0 !important;
        display: none !important;
      }

      table {
        width: 100%;
        border-collapse: separate !important;
        border-spacing: 0 !important;
        table-layout: fixed;
        margin: 20px 0;
        border: 1px solid #d0d5dd !important;
        border-radius: 10px;
        overflow: hidden;
      }

      th,
      td {
        min-height: 44px;
        padding: 10px 14px;
        border: 0 !important;
        border-right: 1px solid #d0d5dd !important;
        border-bottom: 1px solid #d0d5dd !important;
        vertical-align: middle;
        line-height: 1.7;
        box-sizing: border-box;
      }

      tr > :last-child {
        border-right: 0 !important;
      }

      table > :last-child > tr:last-child > :is(th, td) {
        border-bottom: 0 !important;
      }

      th > p,
      td > p {
        margin: 0;
      }

      [data-preview-source-role='title'],
      [data-preview-target='title'],
      [data-template-cover-meta],
      [data-template-cover-hidden],
      [data-template-cover-subtitle],
      [data-preview-source-role='meta'],
      [data-preview-target='meta'],
      .rich_media_title,
      .rich_media_meta_list,
      .rich_media_meta,
      .rich_media_meta_text,
      .profile_container,
      .article-title,
      .article-meta,
      .wechat-article-title,
      .wechat-article-meta,
      .wx-article-title,
      .wx-article-meta,
      #activity-name,
      #meta_content,
      body > h1:first-child,
      article > h1:first-child,
      body > h1:first-child + :is(.rich_media_meta_list, .article-meta, .wechat-article-meta, .wx-article-meta, [data-template-cover-meta]),
      article > h1:first-child + :is(.rich_media_meta_list, .article-meta, .wechat-article-meta, .wx-article-meta, [data-template-cover-meta]) {
        display: none !important;
      }
    `;
    doc.head.appendChild(style);
  }

  function disposePreviewFrameRenderer() {
    if (previewFrameCleanup) {
      previewFrameCleanup();
    }
    resetPreviewFrameState();
  }

  function hydratePreviewFrameDocument(doc: Document | null | undefined) {
    if (!doc) return;
    const scrollEl = doc?.scrollingElement || doc?.documentElement || doc?.body || null;
    if (!scrollEl) return;
    ensurePreviewViewportStyle(doc);
    normalizePreviewTableGrid(doc);
    clearPreviewToolbar();
    if (previewFrameCleanup) {
      previewFrameCleanup();
    }
    const forwardPreviewWheelAtBoundary: EventListener = (event) => {
      forwardWheelAtScrollableBoundary(event, scrollEl);
    };
    const listenerTargets = Array.from(
      new Set([scrollEl, doc, doc.defaultView, doc.documentElement, doc.body].filter(Boolean))
    ) as EventTarget[];
    const onScroll: EventListener = (event) => {
      if (event?.type === "wheel" || event?.type === "touchmove") {
        cancelPreviewSmoothScroll();
        setPreviewScrollLockUntil(0);
      }
      syncEditorScrollToPreview();
    };
    const listenerConfigs: Array<{ options: AddEventListenerOptions; type: string }> = [
      { type: "scroll", options: { passive: true, capture: true } },
      { type: "wheel", options: { passive: true, capture: true } },
      { type: "touchmove", options: { passive: true, capture: true } },
    ];
    listenerTargets.forEach((target) => {
      listenerConfigs.forEach(({ type, options: listenerOptions }) => {
        target.addEventListener(type, onScroll, listenerOptions);
      });
    });
    doc.addEventListener("wheel", forwardPreviewWheelAtBoundary, { passive: false, capture: true });
    previewFrameCleanup = () => {
      doc.removeEventListener("wheel", forwardPreviewWheelAtBoundary, { capture: true });
      listenerTargets.forEach((target) => {
        listenerConfigs.forEach(({ type, options: listenerOptions }) => {
          target.removeEventListener(type, onScroll, listenerOptions);
        });
      });
      previewFrameCleanup = null;
    };
    const alignPreviewToEditor = () => {
      if (applyPendingPreviewScrollRestore()) {
        return;
      }
      if (!syncPreviewToEditorPosition(getStreamEditorScrollMetrics(), { immediate: true })) {
        syncPreviewScrollToRatio(getPreviewScrollRatio(), { immediate: true });
      }
    };
    alignPreviewToEditor();
    window.requestAnimationFrame(alignPreviewToEditor);
    nextTick(() => bindStreamEditorScrollBridge());
    bindPreviewInteractions(doc);
    nextTick(() => applyPreviewQualityMarks());
  }

  function renderPreviewDocIntoFrame(source: unknown, renderOptions: PreviewFrameRenderOptions = {}) {
    const doc = getPreviewDocument();
    if (!doc?.documentElement) return false;
    const nextSrcdoc = normalizePreviewDocument(String(source || "").trim() || getBlankPreviewDoc());
    if (!renderOptions.force && nextSrcdoc === previewRenderedSrcdoc) return true;
    const parsed = new window.DOMParser().parseFromString(nextSrcdoc, "text/html");
    if (!parsed?.documentElement || !parsed.head || !parsed.body) return false;
    try {
      syncElementAttrs(doc.documentElement, parsed.documentElement);
      syncElementAttrs(doc.head, parsed.head);
      syncElementAttrs(doc.body, parsed.body);
      doc.head.innerHTML = parsed.head.innerHTML;
      doc.body.innerHTML = parsed.body.innerHTML;
    } catch {
      return false;
    }
    previewRenderedSrcdoc = nextSrcdoc;
    hydratePreviewFrameDocument(doc);
    applyPendingPreviewScrollRestore();
    window.requestAnimationFrame(() => applyPendingPreviewScrollRestore());
    return true;
  }

  function renderStreamingHtmlFragmentIntoFrame(fragment: unknown) {
    if (!isStreamingHtml()) return false;
    const nextSrcdoc = normalizePreviewDocument(fallbackHtmlDocument(fragment));
    if (!getPreviewFrame() || !previewFrameReady) {
      previewFrameBootDoc.value = nextSrcdoc;
      previewRenderedSrcdoc = "";
      return false;
    }
    const doc = getPreviewDocument();
    if (!doc?.documentElement || !doc.head || !doc.body) return false;
    const parsed = new window.DOMParser().parseFromString(nextSrcdoc, "text/html");
    if (!parsed?.documentElement || !parsed.head || !parsed.body) return false;
    try {
      if (!streamingPreviewFrameHydrated) {
        syncElementAttrs(doc.documentElement, parsed.documentElement);
        syncElementAttrs(doc.head, parsed.head);
        syncElementAttrs(doc.body, parsed.body);
        doc.head.innerHTML = parsed.head.innerHTML;
        hydratePreviewFrameDocument(doc);
        streamingPreviewFrameHydrated = true;
      }
      doc.body.innerHTML = parsed.body.innerHTML;
      normalizePreviewTableGrid(doc);
      ensureInlineImageRetryButtons(doc);
      ensurePreviewMovableImageBlocks(doc);
      previewRenderedSrcdoc = nextSrcdoc;
      return true;
    } catch {
      return false;
    }
  }

  function handlePreviewFrameLoad() {
    previewFrameReady = true;
    streamingPreviewFrameHydrated = false;
    previewRenderedSrcdoc = "";
    renderPreviewDocIntoFrame(getCurrentSrcdoc(), { force: true });
  }

  function syncPreviewSrcdoc(value: unknown) {
    const nextDoc = String(value || "").trim();
    if (!getPreviewFrame() || !previewFrameReady) {
      previewFrameBootDoc.value = nextDoc;
      previewRenderedSrcdoc = "";
      return false;
    }
    return renderPreviewDocIntoFrame(nextDoc);
  }

  function bindPreviewSrcdocSync(source: WatchSource<unknown>, syncOptions: PreviewFrameSyncOptions = {}) {
    const shouldSkip = syncOptions.shouldSkip || (() => false);
    return watch(
      source,
      (value) => {
        if (shouldSkip()) {
          return;
        }
        syncPreviewSrcdoc(value);
      },
      { immediate: syncOptions.immediate !== false }
    );
  }

  if (syncSource) {
    bindPreviewSrcdocSync(syncSource, {
      shouldSkip: options.shouldSkipSyncSource || (() => false),
    });
  }

  return {
    bindPreviewSrcdocSync,
    disposePreviewFrameRenderer,
    handlePreviewFrameLoad,
    previewFrameBootDoc,
    renderPreviewDocIntoFrame,
    renderStreamingHtmlFragmentIntoFrame,
    resetPreviewFrameState,
    syncPreviewSrcdoc,
  };
}
