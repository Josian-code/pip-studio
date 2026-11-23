import { isDomElement } from "../../lib/dom";
import { streamEditorScrollMetrics as resolveStreamEditorScrollMetrics } from "../../lib/previewEditorScroll";
import {
  findPreviewNodeForPlanSection,
  previewIntroParagraphNode,
  visiblePreviewSectionHeadingNodes,
} from "../../lib/previewPlanNavigation";
import { isNearScrollEnd, isNearScrollStart, scrollMetricsForElement } from "../../lib/previewScrollMetrics";

const DEFAULT_STREAM_EDITOR_HOST_SELECTORS = [
  ".article-preview-scroll",
  ".article-preview-editor-prose",
  ".writer-preview-workspace .composed-editor-pane .article-preview-scroll",
  ".writer-preview-workspace .composed-editor-pane .article-preview-editor-prose",
  ".composed-editor-pane .article-preview-scroll",
  ".composed-editor-pane .article-preview-editor-prose",
];

type ScrollHostElement = Element & {
  clientHeight: number;
  scrollHeight: number;
  scrollTop: number;
  scrollTo: (options: ScrollToOptions) => void;
};

export type StreamEditorMetrics = {
  top: number;
  clientHeight?: number | undefined;
  scrollHeight?: number | undefined;
  maxScrollTop: number;
  ratio: number;
  blockIndex: number;
  blockProgress: number;
};

type StreamEditorInstance = {
  $el?: Element | null | undefined;
  getScrollMetrics?: (() => StreamEditorMetrics | null) | undefined;
  scrollLogicalBlock?: (
    index: unknown,
    options?: { progress?: unknown; behavior?: ScrollBehavior }
  ) => boolean | undefined;
  scrollToBottom?: (() => void) | undefined;
  setScrollRatio?: ((ratio: number) => void) | undefined;
};

type StreamEditorRef = {
  value?: StreamEditorInstance | null | undefined;
};

type PreviewIndexedNode = {
  node: Element;
  index: number;
};

type PreviewBlockMetrics = {
  index: number;
  progress: number;
};

export type PreviewScrollSyncOptions = {
  behavior?: ScrollBehavior | undefined;
  immediate?: boolean | undefined;
  progress?: unknown | undefined;
};

type PreviewElementScrollOptions = {
  align?: "start" | "center" | "end" | string | undefined;
  offset?: unknown | undefined;
};

export type PreviewScrollSyncRuntimeOptions = {
  streamEditorRef?: StreamEditorRef | undefined;
  getPreviewDocument?: (() => Document | null) | undefined;
  getUseComposedTemplatePreview?: (() => boolean) | undefined;
  getPreviewNodeIndex?: ((node: Element) => number | null) | undefined;
  isTemplateAssetSourceElement?: ((node: unknown) => boolean) | undefined;
  getHeadingTags?: (() => string[]) | undefined;
  getInlineBlockTags?: (() => string[]) | undefined;
  streamEditorHostSelectors?: string[] | undefined;
};

interface PreviewPlanSection {
  [key: string]: unknown;
  sourceIndex?: number | undefined;
  componentId?: unknown | undefined;
  imageId?: unknown | undefined;
  image_id?: unknown | undefined;
  planSectionId?: unknown | undefined;
  plan_section_id?: unknown | undefined;
  sectionIndex?: unknown | undefined;
  section_index?: unknown | undefined;
  sectionRole?: unknown | undefined;
  section_role?: unknown | undefined;
}

export type PreviewPlanNavigationOptions = {
  getPreviewDocument?: (() => Document | null) | undefined;
  getPreviewSourceNodes?: (() => Element[]) | undefined;
  getPreviewNodeKey?: ((node: Element) => string) | undefined;
  isGeneratedCover?: ((node: Element) => boolean) | undefined;
  setActivePreviewNode?: ((node: Element) => void) | undefined;
  scrollPreviewElementIntoView?: ((target: Element) => boolean) | undefined;
  syncPreviewScrollToBlock?: ((index: unknown, options?: PreviewScrollSyncOptions) => boolean) | undefined;
  getPlanSections?: (() => PreviewPlanSection[]) | undefined;
};

type PreviewPlanTarget = PreviewPlanSection | null | undefined;

export type PreviewScrollRestoreOptions = {
  getPreviewScrollElement?: (() => ScrollHostElement | null) | undefined;
  cancelPreviewSmoothScroll?: (() => void) | undefined;
  setPreviewScrollLockUntil?: ((value: unknown) => void) | undefined;
  setPreviewScrollRatio?: ((value: unknown) => void) | undefined;
};

type PreviewPendingRestore = {
  previewTop: number;
  pageTop: number;
  expiresAt: number;
  attempts: number;
};

function asElementList(nodes: ArrayLike<Element>): Element[] {
  return Array.from(nodes).filter(isDomElement);
}

export function usePreviewScrollSync(options: PreviewScrollSyncRuntimeOptions = {}) {
  const streamEditorRef = options.streamEditorRef || { value: null };
  const getPreviewDocument = options.getPreviewDocument || (() => null);
  const getUseComposedTemplatePreview = options.getUseComposedTemplatePreview || (() => false);
  const getPreviewNodeIndex = options.getPreviewNodeIndex || (() => null);
  const isTemplateAssetSourceElement = options.isTemplateAssetSourceElement || (() => false);
  const getHeadingTags = options.getHeadingTags || (() => []);
  const getInlineBlockTags = options.getInlineBlockTags || (() => []);
  const streamEditorHostSelectors = options.streamEditorHostSelectors || DEFAULT_STREAM_EDITOR_HOST_SELECTORS;

  let previewScrollRatio = 0;
  let previewSyncFrame: number | null = null;
  let previewSmoothFrame: number | null = null;
  let previewSmoothTargetRatio = 0;
  let previewSmoothTargetTop: number | null = null;
  let previewEditorSyncFrame: number | null = null;
  let previewScrollLockUntil = 0;
  let editorScrollLockUntil = 0;
  let streamEditorScrollHost: ScrollHostElement | null = null;
  let streamEditorScrollCleanup: (() => void) | null = null;
  let streamEditorScrollPollFrame: number | null = null;
  let lastStreamEditorScrollTop = -1;

  function isComposedTemplatePreview() {
    return Boolean(getUseComposedTemplatePreview());
  }

  function getPreviewScrollElement(): ScrollHostElement | null {
    const doc = getPreviewDocument();
    return (doc?.scrollingElement || doc?.documentElement || doc?.body || null) as ScrollHostElement | null;
  }

  function getPreviewScrollMetrics() {
    return scrollMetricsForElement(getPreviewScrollElement());
  }

  function resolveStreamEditorScrollHost(): ScrollHostElement | null {
    if (streamEditorScrollHost) return streamEditorScrollHost;
    const editorRoot = streamEditorRef.value?.$el || null;
    const fromEditorRoot = streamEditorHostSelectors
      .map((selector) => editorRoot?.querySelector?.(selector))
      .find(Boolean);
    if (fromEditorRoot) return fromEditorRoot as ScrollHostElement;
    return (
      (streamEditorHostSelectors.map((selector) => document.querySelector?.(selector)).find(Boolean) as
        | ScrollHostElement
        | undefined) || null
    );
  }

  function getStreamEditorScrollMetrics(metrics: StreamEditorMetrics | null = null): StreamEditorMetrics | null {
    return resolveStreamEditorScrollMetrics(resolveStreamEditorScrollHost(), metrics, {
      isTemplateAssetSourceElement,
      headingTags: getHeadingTags(),
      inlineBlockTags: getInlineBlockTags(),
    }) as StreamEditorMetrics | null;
  }

  function previewSourceNodes(): Element[] {
    const doc = getPreviewDocument();
    if (!doc) return [];
    const nodes = asElementList(doc.querySelectorAll("[data-preview-source-index]"));
    if (nodes.length) return nodes;
    return asElementList(doc.querySelectorAll("[data-preview-block-index]"));
  }

  function getPreviewViewportBlockMetrics(): PreviewBlockMetrics | null {
    const doc = getPreviewDocument();
    const scrollEl = getPreviewScrollElement();
    if (!doc || !scrollEl) return null;
    const nodes = previewSourceNodes();
    if (!nodes.length) return null;
    const viewportTop = 24;
    let fallback: PreviewBlockMetrics | null = null;
    for (let nodeIndex = 0; nodeIndex < nodes.length; nodeIndex += 1) {
      const node = nodes[nodeIndex];
      if (!node) continue;
      const rect = node.getBoundingClientRect();
      const index = getPreviewNodeIndex(node);
      if (index === null) continue;
      if (rect.bottom >= viewportTop) {
        const nextRect = nodes[nodeIndex + 1]?.getBoundingClientRect?.();
        const distance = nextRect ? Math.max(1, nextRect.top - rect.top) : Math.max(1, rect.height);
        return { index, progress: Math.min(1, Math.max(0, (viewportTop - rect.top) / distance)) };
      }
      fallback = { index, progress: 1 };
    }
    return fallback;
  }

  function findPreviewNodeForBlock(index: unknown): Element | null {
    const numericIndex = Number(index);
    if (!Number.isFinite(numericIndex)) return null;
    const nodes = previewSourceNodes()
      .map((node) => ({ node, index: getPreviewNodeIndex(node) }))
      .filter((item): item is PreviewIndexedNode => item.index !== null)
      .sort((a, b) => a.index - b.index);
    if (!nodes.length) return null;
    return (
      nodes.find((item) => item.index === numericIndex)?.node ||
      nodes.find((item) => item.index > numericIndex)?.node ||
      nodes[nodes.length - 1]?.node ||
      null
    );
  }

  function previewIndexedNodes(): PreviewIndexedNode[] {
    return previewSourceNodes()
      .map((node) => ({ node, index: getPreviewNodeIndex(node) }))
      .filter((item): item is PreviewIndexedNode => item.index !== null)
      .sort((a, b) => a.index - b.index);
  }

  function previewScrollTopForBlock(index: unknown, progress: unknown = 0) {
    const scrollEl = getPreviewScrollElement();
    const numericIndex = Number(index);
    if (!scrollEl || !Number.isFinite(numericIndex)) return null;
    const nodes = previewIndexedNodes();
    if (!nodes.length) return null;
    const targetItem =
      nodes.find((item) => item.index === numericIndex) ||
      nodes.find((item) => item.index > numericIndex) ||
      nodes[nodes.length - 1];
    if (!targetItem?.node) return null;
    const targetIndex = nodes.findIndex((item) => item.node === targetItem.node);
    const nextNode = nodes[targetIndex + 1]?.node || null;
    const rect = targetItem.node.getBoundingClientRect();
    const nextRect = nextNode ? nextNode.getBoundingClientRect() : null;
    const safeProgress = Number.isFinite(Number(progress)) ? Math.min(1, Math.max(0, Number(progress))) : 0;
    const progressOffset = nextRect
      ? Math.max(0, nextRect.top - rect.top) * safeProgress
      : Math.max(0, rect.height) * safeProgress;
    return Math.max(0, Number(scrollEl.scrollTop || 0) + rect.top + progressOffset - 24);
  }

  function syncPreviewScrollToBlock(index: unknown, syncOptions: PreviewScrollSyncOptions = {}) {
    const scrollEl = getPreviewScrollElement();
    const target = findPreviewNodeForBlock(index);
    if (!scrollEl || !target) return false;
    cancelPreviewSmoothScroll();
    const rect = target.getBoundingClientRect();
    const nextNode = findPreviewNodeForBlock(Number(index) + 1);
    const nextRect = nextNode && nextNode !== target ? nextNode.getBoundingClientRect() : null;
    const progress = Number.isFinite(Number(syncOptions.progress))
      ? Math.min(1, Math.max(0, Number(syncOptions.progress)))
      : 0;
    const progressOffset = nextRect
      ? Math.max(0, nextRect.top - rect.top) * progress
      : Math.max(0, rect.height) * progress;
    const targetTop = Math.max(0, Number(scrollEl.scrollTop || 0) + rect.top + progressOffset - 24);
    previewScrollLockUntil = Date.now() + 80;
    scrollEl.scrollTo({ top: targetTop, behavior: syncOptions.behavior || "auto" });
    return true;
  }

  function scrollPreviewElementIntoView(
    target: Element | null | undefined,
    scrollOptions: PreviewElementScrollOptions = {}
  ) {
    const scrollEl = getPreviewScrollElement();
    if (!scrollEl || !target?.getBoundingClientRect) return false;
    const rect = target.getBoundingClientRect();
    const metrics = getPreviewScrollMetrics();
    const maxScrollTop = metrics?.maxScrollTop ?? Math.max(0, scrollEl.scrollHeight - scrollEl.clientHeight);
    const viewportHeight = metrics?.clientHeight || scrollEl.clientHeight || 0;
    const currentTop = metrics?.top ?? Number(scrollEl.scrollTop || 0);
    const offset = Number.isFinite(Number(scrollOptions.offset)) ? Number(scrollOptions.offset) : 0;
    const align = scrollOptions.align || "center";
    let nextTop = currentTop + rect.top + rect.height / 2 - viewportHeight / 2 + offset;

    if (align === "start") {
      nextTop = currentTop + rect.top + offset;
    } else if (align === "end") {
      nextTop = currentTop + rect.bottom - viewportHeight + offset;
    }

    const targetTop = Math.max(0, Math.min(maxScrollTop, nextTop));
    return syncPreviewScrollToTop(targetTop, { immediate: false });
  }

  function cancelPreviewSmoothScroll() {
    if (!previewSmoothFrame) return;
    window.cancelAnimationFrame(previewSmoothFrame);
    previewSmoothFrame = null;
  }

  function syncEditorScrollToPreview() {
    if (Date.now() < previewScrollLockUntil) return;
    if (previewEditorSyncFrame) return;
    previewEditorSyncFrame = window.requestAnimationFrame(() => {
      previewEditorSyncFrame = null;
      if (Date.now() < previewScrollLockUntil) return;
      const metrics = getPreviewScrollMetrics();
      if (!metrics) return;
      previewScrollRatio = metrics.ratio;
      editorScrollLockUntil = Date.now() + 120;
      if (isComposedTemplatePreview()) {
        if (isNearScrollStart(metrics)) {
          streamEditorRef.value?.setScrollRatio?.(0);
          return;
        }
        if (isNearScrollEnd(metrics)) {
          streamEditorRef.value?.setScrollRatio?.(1);
          return;
        }
      }
      const blockMetrics = isComposedTemplatePreview() ? getPreviewViewportBlockMetrics() : null;
      const didScroll =
        blockMetrics && Number.isFinite(blockMetrics.index)
          ? streamEditorRef.value?.scrollLogicalBlock?.(blockMetrics.index, {
              progress: blockMetrics.progress,
              behavior: "auto",
            })
          : false;
      if (!didScroll) {
        streamEditorRef.value?.setScrollRatio?.(previewScrollRatio);
      }
    });
  }

  function writePreviewScrollTop(scrollEl: ScrollHostElement, top: unknown) {
    const nextTop = Math.max(0, Number(top || 0));
    scrollEl.scrollTop = nextTop;
  }

  function runPreviewSmoothScroll() {
    if (previewSmoothFrame) return;
    const step = () => {
      const scrollEl = getPreviewScrollElement();
      if (!scrollEl) {
        previewSmoothFrame = null;
        return;
      }
      const maxScrollTop = Math.max(0, scrollEl.scrollHeight - scrollEl.clientHeight);
      const hasExplicitTargetTop = previewSmoothTargetTop !== null && Number.isFinite(Number(previewSmoothTargetTop));
      const rawTargetTop = hasExplicitTargetTop
        ? Number(previewSmoothTargetTop)
        : maxScrollTop * previewSmoothTargetRatio;
      const targetTop = Math.max(0, Math.min(maxScrollTop, rawTargetTop));
      const currentTop = Number(scrollEl.scrollTop || 0);
      const distance = targetTop - currentTop;
      const absDistance = Math.abs(distance);
      const isEdgeTarget = targetTop <= 2 || maxScrollTop - targetTop <= 2;

      previewScrollLockUntil = Date.now() + 180;
      if (maxScrollTop <= 0 || absDistance <= (isEdgeTarget ? 2 : 1)) {
        writePreviewScrollTop(scrollEl, targetTop);
        previewSmoothFrame = null;
        return;
      }

      const followFactor = isEdgeTarget ? 0.42 : absDistance > 720 ? 0.34 : absDistance > 180 ? 0.28 : 0.22;
      writePreviewScrollTop(scrollEl, currentTop + distance * followFactor);
      previewSmoothFrame = window.requestAnimationFrame(step);
    };
    previewSmoothFrame = window.requestAnimationFrame(step);
  }

  function syncPreviewScrollToRatio(ratio: unknown, syncOptions: PreviewScrollSyncOptions = {}) {
    previewScrollRatio = typeof ratio === "number" && Number.isFinite(ratio) ? Math.min(1, Math.max(0, ratio)) : 0;
    previewSmoothTargetRatio = previewScrollRatio;
    previewSmoothTargetTop = null;
    if (previewSyncFrame) {
      window.cancelAnimationFrame(previewSyncFrame);
      previewSyncFrame = null;
    }
    if (!syncOptions.immediate) {
      runPreviewSmoothScroll();
      return;
    }
    cancelPreviewSmoothScroll();
    previewSyncFrame = window.requestAnimationFrame(() => {
      previewSyncFrame = null;
      const scrollEl = getPreviewScrollElement();
      if (!scrollEl) return;
      const maxScrollTop = Math.max(0, scrollEl.scrollHeight - scrollEl.clientHeight);
      const targetTop = maxScrollTop * previewScrollRatio;
      previewScrollLockUntil = Date.now() + 120;
      writePreviewScrollTop(scrollEl, targetTop);
    });
  }

  function syncPreviewScrollToTop(top: unknown, syncOptions: PreviewScrollSyncOptions = {}) {
    const targetTop = Number(top);
    if (!Number.isFinite(targetTop)) return false;
    previewSmoothTargetTop = Math.max(0, targetTop);
    if (previewSyncFrame) {
      window.cancelAnimationFrame(previewSyncFrame);
      previewSyncFrame = null;
    }
    if (!syncOptions.immediate) {
      runPreviewSmoothScroll();
      return true;
    }
    cancelPreviewSmoothScroll();
    previewSyncFrame = window.requestAnimationFrame(() => {
      previewSyncFrame = null;
      const scrollEl = getPreviewScrollElement();
      if (!scrollEl) return;
      const maxScrollTop = Math.max(0, scrollEl.scrollHeight - scrollEl.clientHeight);
      previewScrollLockUntil = Date.now() + 120;
      writePreviewScrollTop(scrollEl, Math.min(maxScrollTop, previewSmoothTargetTop || 0));
    });
    return true;
  }

  function scrollStreamingOutputToBottom() {
    streamEditorRef.value?.scrollToBottom?.();
    const previewScrollEl = getPreviewScrollElement();
    if (!previewScrollEl) return;
    previewScrollLockUntil = Date.now() + 120;
    previewScrollEl.scrollTop = previewScrollEl.scrollHeight;
    window.requestAnimationFrame(() => {
      const nextScrollEl = getPreviewScrollElement();
      if (!nextScrollEl) return;
      previewScrollLockUntil = Date.now() + 120;
      nextScrollEl.scrollTop = nextScrollEl.scrollHeight;
    });
  }

  function syncPreviewToEditorPosition(
    metrics?: StreamEditorMetrics | null | undefined,
    syncOptions: PreviewScrollSyncOptions = {}
  ) {
    const currentMetrics = getStreamEditorScrollMetrics(metrics || streamEditorRef.value?.getScrollMetrics?.());
    if (!currentMetrics) return false;
    previewScrollRatio = Number.isFinite(currentMetrics.ratio) ? currentMetrics.ratio : previewScrollRatio;
    if (isComposedTemplatePreview()) {
      if (isNearScrollStart(currentMetrics)) {
        syncPreviewScrollToRatio(0, syncOptions);
        return true;
      }
      if (isNearScrollEnd(currentMetrics)) {
        syncPreviewScrollToRatio(1, syncOptions);
        return true;
      }
      const blockTargetTop = previewScrollTopForBlock(currentMetrics.blockIndex, currentMetrics.blockProgress);
      if (blockTargetTop !== null) {
        syncPreviewScrollToTop(blockTargetTop, syncOptions);
        return true;
      }
    }
    syncPreviewScrollToRatio(previewScrollRatio, syncOptions);
    return true;
  }

  function handleStreamEditorScroll(metrics: StreamEditorMetrics | null = null) {
    const currentMetrics = getStreamEditorScrollMetrics(metrics);
    if (!currentMetrics) return;
    if (Date.now() < editorScrollLockUntil) return;
    syncPreviewToEditorPosition(currentMetrics);
  }

  function bindStreamEditorScrollBridge() {
    const host = resolveStreamEditorScrollHost();
    if (!host) {
      if (streamEditorScrollCleanup) {
        streamEditorScrollCleanup();
      }
      return;
    }
    if (host === streamEditorScrollHost) return;
    if (streamEditorScrollCleanup) {
      streamEditorScrollCleanup();
    }
    const onScroll = () => {
      if (!isComposedTemplatePreview()) return;
      lastStreamEditorScrollTop = Number(host.scrollTop || 0);
      handleStreamEditorScroll();
    };
    host.addEventListener("scroll", onScroll, { passive: true });
    streamEditorScrollHost = host;
    streamEditorScrollCleanup = () => {
      host.removeEventListener("scroll", onScroll);
      if (streamEditorScrollHost === host) {
        streamEditorScrollHost = null;
      }
      streamEditorScrollCleanup = null;
    };
  }

  function startStreamEditorScrollPolling() {
    if (streamEditorScrollPollFrame) return;
    const tick = () => {
      streamEditorScrollPollFrame = window.requestAnimationFrame(tick);
      if (!isComposedTemplatePreview()) return;
      const metrics = getStreamEditorScrollMetrics();
      const top = Number(metrics?.top);
      if (!Number.isFinite(top)) return;
      if (Math.abs(top - lastStreamEditorScrollTop) < 1) return;
      lastStreamEditorScrollTop = top;
      handleStreamEditorScroll(metrics);
    };
    streamEditorScrollPollFrame = window.requestAnimationFrame(tick);
  }

  function setPreviewScrollLockUntil(value: unknown) {
    previewScrollLockUntil = Number(value) || 0;
  }

  function setPreviewScrollRatio(value: unknown) {
    previewScrollRatio = Number.isFinite(Number(value)) ? Number(value) : 0;
  }

  function getPreviewScrollRatio() {
    return previewScrollRatio;
  }

  function resetScrollSyncState() {
    previewScrollRatio = 0;
    lastStreamEditorScrollTop = -1;
  }

  function dispose() {
    if (streamEditorScrollCleanup) {
      streamEditorScrollCleanup();
    }
    if (previewSyncFrame) {
      window.cancelAnimationFrame(previewSyncFrame);
      previewSyncFrame = null;
    }
    if (previewSmoothFrame) {
      window.cancelAnimationFrame(previewSmoothFrame);
      previewSmoothFrame = null;
    }
    if (previewEditorSyncFrame) {
      window.cancelAnimationFrame(previewEditorSyncFrame);
      previewEditorSyncFrame = null;
    }
    if (streamEditorScrollPollFrame) {
      window.cancelAnimationFrame(streamEditorScrollPollFrame);
      streamEditorScrollPollFrame = null;
    }
  }

  return {
    bindStreamEditorScrollBridge,
    cancelPreviewSmoothScroll,
    dispose,
    findPreviewNodeForBlock,
    getPreviewScrollElement,
    getPreviewScrollMetrics,
    getPreviewScrollRatio,
    getPreviewViewportBlockMetrics,
    getStreamEditorScrollMetrics,
    handleStreamEditorScroll,
    previewIndexedNodes,
    previewScrollTopForBlock,
    previewSourceNodes,
    resetScrollSyncState,
    scrollPreviewElementIntoView,
    scrollStreamingOutputToBottom,
    setPreviewScrollLockUntil,
    setPreviewScrollRatio,
    startStreamEditorScrollPolling,
    syncEditorScrollToPreview,
    syncPreviewScrollToBlock,
    syncPreviewScrollToRatio,
    syncPreviewScrollToTop,
    syncPreviewToEditorPosition,
  };
}

export function usePreviewPlanNavigationActions(options: PreviewPlanNavigationOptions = {}) {
  const getPreviewDocument = options.getPreviewDocument || (() => null);
  const getPreviewSourceNodes = options.getPreviewSourceNodes || (() => []);
  const getPreviewNodeKey = options.getPreviewNodeKey || (() => "");
  const isGeneratedCover = options.isGeneratedCover || (() => false);
  const setActivePreviewNode = options.setActivePreviewNode || (() => {});
  const scrollPreviewElementIntoView = options.scrollPreviewElementIntoView || (() => false);
  const syncPreviewScrollToBlock = options.syncPreviewScrollToBlock || (() => false);
  const getPlanSections = options.getPlanSections || (() => []);

  function findPreviewNodeByImageId(imageId: unknown) {
    const doc = getPreviewDocument();
    const targetId = String(imageId || "").trim();
    if (!doc || !targetId) return null;
    const matched = asElementList(doc.querySelectorAll("[data-image-id]")).find(
      (node) => String(node.getAttribute("data-image-id") || "").trim() === targetId
    );
    if (!isDomElement(matched)) return null;
    return matched.closest?.("[data-generated-inline-image],figure,p,section,div") || matched;
  }

  function findPreviewNodeByPlanComponentId(componentId: unknown) {
    const doc = getPreviewDocument();
    const targetId = String(componentId || "").trim();
    if (!doc || !targetId) return null;
    const matched = asElementList(doc.querySelectorAll("[data-plan-component-id]")).find(
      (node) => String(node.getAttribute("data-plan-component-id") || "").trim() === targetId
    );
    if (!isDomElement(matched)) return null;
    return matched.closest?.("[data-plan-anchor-role='component'],blockquote,table,section,div") || matched;
  }

  function previewSectionHeadingNodes() {
    return visiblePreviewSectionHeadingNodes(getPreviewDocument());
  }

  function findPlanSectionNode(section: unknown, navOptions: { exactOnly?: boolean } = {}) {
    return findPreviewNodeForPlanSection(section, {
      doc: getPreviewDocument(),
      sourceNodes: getPreviewSourceNodes(),
      nodeKey: getPreviewNodeKey,
      ...navOptions,
    });
  }

  function previewIntroNode() {
    return previewIntroParagraphNode(getPreviewDocument(), {
      sourceNodes: getPreviewSourceNodes(),
      isGeneratedCover,
    });
  }

  function scrollPreviewToPlanSection(sectionOrIndex: unknown, fallbackIndex: unknown = null) {
    const section = typeof sectionOrIndex === "object" ? (sectionOrIndex as PreviewPlanTarget) : null;
    const sourceIndex = section?.sourceIndex;
    if (typeof sourceIndex === "number") {
      if (!Number.isInteger(sourceIndex) || sourceIndex < 0) return false;
      const doc = getPreviewDocument();
      const target = doc?.querySelector(`[data-preview-source-index="${sourceIndex}"]`)
        ?? doc?.querySelector(`[data-preview-block-index="${sourceIndex}"]`);
      if (!target) return false;
      setActivePreviewNode(target);
      return scrollPreviewElementIntoView(target);
    }
    if (
      section?.sectionRole === "lead" ||
      section?.section_role === "lead" ||
      sectionOrIndex === "lead" ||
      Number(fallbackIndex) < 0
    ) {
      const introTarget = previewIntroNode();
      if (introTarget) {
        setActivePreviewNode(introTarget);
        return scrollPreviewElementIntoView(introTarget);
      }
      return syncPreviewScrollToBlock(0, { behavior: "smooth" });
    }
    const numericIndex = Math.max(0, Number(section ? fallbackIndex : sectionOrIndex) || 0);
    const exactTarget = findPlanSectionNode(section, { exactOnly: true });
    const normalTarget = previewSectionHeadingNodes()[numericIndex] || null;
    const target = exactTarget || normalTarget || findPlanSectionNode(section) || previewIntroNode();
    if (target) {
      setActivePreviewNode(target);
      return scrollPreviewElementIntoView(target);
    }
    return syncPreviewScrollToBlock(numericIndex, { behavior: "smooth" });
  }

  function scrollPreviewToPlanImage(image: PreviewPlanTarget) {
    const target = findPreviewNodeByImageId(image?.imageId || image?.image_id);
    if (target) {
      setActivePreviewNode(target);
      return scrollPreviewElementIntoView(target);
    }
    const sectionIndex = Number(image?.sectionIndex || image?.section_index || 0);
    if (Number.isFinite(sectionIndex) && sectionIndex > 0) {
      const matchedSection =
        getPlanSections().find(
          (section) =>
            String(section?.planSectionId || section?.plan_section_id || "").trim() ===
            String(image?.planSectionId || image?.plan_section_id || "").trim()
        ) ||
        getPlanSections()[sectionIndex - 1] ||
        null;
      return scrollPreviewToPlanSection(matchedSection, Math.max(0, sectionIndex - 1));
    }
    return false;
  }

  function scrollPreviewToPlanComponent(component: PreviewPlanTarget) {
    const target = findPreviewNodeByPlanComponentId(component?.componentId);
    if (target) {
      setActivePreviewNode(target);
      return scrollPreviewElementIntoView(target);
    }
    const sectionIndex = Number(component?.sectionIndex || component?.section_index || 0);
    if (Number.isFinite(sectionIndex) && sectionIndex > 0) {
      const matchedSection =
        getPlanSections().find(
          (section) =>
            String(section?.planSectionId || section?.plan_section_id || "").trim() ===
            String(component?.planSectionId || component?.plan_section_id || "").trim()
        ) ||
        getPlanSections()[sectionIndex - 1] ||
        null;
      return scrollPreviewToPlanSection(matchedSection, Math.max(0, sectionIndex - 1));
    }
    return false;
  }

  return {
    scrollPreviewToPlanComponent,
    scrollPreviewToPlanImage,
    scrollPreviewToPlanSection,
  };
}

export function usePreviewScrollRestore(options: PreviewScrollRestoreOptions = {}) {
  const getPreviewScrollElement = options.getPreviewScrollElement || (() => null);
  const cancelPreviewSmoothScroll = options.cancelPreviewSmoothScroll || (() => {});
  const setPreviewScrollLockUntil = options.setPreviewScrollLockUntil || (() => {});
  const setPreviewScrollRatio = options.setPreviewScrollRatio || (() => {});

  let pendingRestore: PreviewPendingRestore | null = null;

  function restore(previewTop: unknown, pageTop: unknown) {
    const previewScrollEl = getPreviewScrollElement();
    if (previewScrollEl && Number.isFinite(Number(previewTop))) {
      const maxPreviewTop = Math.max(0, previewScrollEl.scrollHeight - previewScrollEl.clientHeight);
      const nextPreviewTop = Math.min(maxPreviewTop, Math.max(0, Number(previewTop)));
      cancelPreviewSmoothScroll();
      setPreviewScrollLockUntil(Date.now() + 700);
      previewScrollEl.scrollTop = nextPreviewTop;
      setPreviewScrollRatio(maxPreviewTop > 0 ? nextPreviewTop / maxPreviewTop : 0);
    }
    if (Number.isFinite(Number(pageTop))) {
      window.scrollTo({ top: Number(pageTop), behavior: "auto" });
    }
  }

  function queue(previewTop: unknown, pageTop: unknown, durationMs = 4200) {
    pendingRestore = {
      previewTop: Number(previewTop || 0),
      pageTop: Number(pageTop || 0),
      expiresAt: Date.now() + Math.max(800, Number(durationMs) || 4200),
      attempts: 0,
    };
    restore(previewTop, pageTop);
  }

  function apply() {
    if (!pendingRestore) return false;
    if (Date.now() > pendingRestore.expiresAt) {
      pendingRestore = null;
      return false;
    }
    const restoreRequest = pendingRestore;
    restore(restoreRequest.previewTop, restoreRequest.pageTop);
    restoreRequest.attempts = Number(restoreRequest.attempts || 0) + 1;
    if (restoreRequest.attempts >= 8) {
      pendingRestore = null;
    }
    return true;
  }

  function reset() {
    pendingRestore = null;
  }

  return {
    apply,
    queue,
    reset,
    restore,
  };
}
