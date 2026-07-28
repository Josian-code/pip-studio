const logicalBlockSelector =
  "[data-ww-source='template-asset'],[data-template-asset-id],p,blockquote,h1,h2,h3,h4,h5,h6,h7,pre,hr,ul,ol,table";

type PreviewEditorLike = {
  commands: {
    focus: {
      bivarianceHack(position?: unknown, options?: { scrollIntoView?: boolean }): unknown;
    }["bivarianceHack"];
  };
};

type PreviewEditorScrollSyncOptions = {
  getEditor: () => PreviewEditorLike | null | undefined;
  getScrollHost: () => HTMLElement | null | undefined;
  emitScroll: (metrics: PreviewEditorScrollMetrics) => void;
};

type ViewportBlockMetrics = {
  index: number;
  progress: number;
};

export type PreviewEditorScrollMetrics = {
  top: number;
  clientHeight: number;
  scrollHeight: number;
  maxScrollTop: number;
  ratio: number;
  blockIndex: number;
  blockProgress: number;
};

type ScrollLogicalBlockOptions = {
  behavior?: ScrollBehavior | undefined;
  progress?: unknown | undefined;
};

function isTemplateAssetSourceElement(node: unknown): node is HTMLElement {
  if (!(node instanceof HTMLElement)) return false;
  return node.getAttribute("data-ww-source") === "template-asset" || node.hasAttribute("data-template-asset-id");
}

function isLogicalBlockElement(node: Element) {
  if (isTemplateAssetSourceElement(node)) return true;
  const tagName = node?.tagName?.toLowerCase?.() || "";
  if (!tagName) return false;
  if (tagName === "hr") return true;
  if (tagName === "ul" || tagName === "ol") return Boolean(node.querySelector(":scope > li"));
  if (tagName === "table") return Boolean(node.querySelector("tr"));
  return ["p", "blockquote", "h1", "h2", "h3", "h4", "h5", "h6", "h7", "pre"].includes(tagName);
}

export function usePreviewEditorScrollSync(
  options: PreviewEditorScrollSyncOptions = {} as PreviewEditorScrollSyncOptions
) {
  const { getEditor, getScrollHost, emitScroll } = options;

  let scrollEmitQueued = false;
  let scrollRestoreToken = 0;

  function getScrollTop() {
    return getScrollHost()?.scrollTop || 0;
  }

  function logicalBlockElements(): Element[] {
    const root = getScrollHost()?.querySelector?.(".article-preview-editor-prose");
    if (!root) return [];
    return Array.from(root.querySelectorAll(logicalBlockSelector)).filter((node) => {
      if (!isLogicalBlockElement(node)) return false;
      const parentLogical = node.parentElement?.closest?.(logicalBlockSelector);
      return !parentLogical || !root.contains(parentLogical);
    });
  }

  function getViewportBlockMetrics(): ViewportBlockMetrics {
    const node = getScrollHost();
    if (!node) return { index: 0, progress: 0 };
    const blocks = logicalBlockElements();
    if (!blocks.length) return { index: 0, progress: 0 };
    const hostRect = node.getBoundingClientRect();
    const targetY = hostRect.top + 24;
    const index = blocks.findIndex((block) => block.getBoundingClientRect().bottom >= targetY);
    const safeIndex = index >= 0 ? index : blocks.length - 1;
    const currentBlock = blocks[safeIndex];
    if (!currentBlock) return { index: 0, progress: 0 };
    const currentRect = currentBlock.getBoundingClientRect();
    const nextRect = blocks[safeIndex + 1]?.getBoundingClientRect?.();
    const distance = nextRect ? Math.max(1, nextRect.top - currentRect.top) : Math.max(1, currentRect.height);
    const progress = Math.min(1, Math.max(0, (targetY - currentRect.top) / distance));
    return { index: safeIndex, progress };
  }

  function getScrollMetrics(): PreviewEditorScrollMetrics | null {
    const node = getScrollHost();
    if (!node) return null;
    const maxScrollTop = Math.max(0, node.scrollHeight - node.clientHeight);
    const top = Number(node.scrollTop || 0);
    const blockMetrics = getViewportBlockMetrics();
    return {
      top,
      clientHeight: node.clientHeight,
      scrollHeight: node.scrollHeight,
      maxScrollTop,
      ratio: maxScrollTop > 0 ? Math.min(1, Math.max(0, top / maxScrollTop)) : 0,
      blockIndex: blockMetrics.index,
      blockProgress: blockMetrics.progress,
    };
  }

  function queueScrollMetrics() {
    if (scrollEmitQueued) return;
    scrollEmitQueued = true;
    window.requestAnimationFrame(() => {
      scrollEmitQueued = false;
      const metrics = getScrollMetrics();
      if (metrics) emitScroll(metrics);
    });
  }

  function restoreScrollTop(scrollTop: number) {
    const node = getScrollHost();
    if (!node || !Number.isFinite(scrollTop)) return;
    node.scrollTop = scrollTop;
    window.requestAnimationFrame(() => {
      node.scrollTop = scrollTop;
    });
  }

  function guardScrollTop(scrollTop: number, threshold = 96) {
    if (!Number.isFinite(scrollTop)) return;
    const token = ++scrollRestoreToken;
    const restoreIfJumped = () => {
      if (token !== scrollRestoreToken) return;
      const node = getScrollHost();
      if (!node) return;
      if (Math.abs(Number(node.scrollTop || 0) - scrollTop) > threshold) {
        node.scrollTop = scrollTop;
      }
    };
    window.setTimeout(restoreIfJumped, 0);
    window.requestAnimationFrame(restoreIfJumped);
    window.setTimeout(restoreIfJumped, 60);
    window.setTimeout(restoreIfJumped, 140);
  }

  function setScrollRatio(ratio: unknown) {
    const node = getScrollHost();
    if (!node) return;
    const safeRatio = Number.isFinite(Number(ratio)) ? Math.min(1, Math.max(0, Number(ratio))) : 0;
    node.scrollTop = Math.max(0, node.scrollHeight - node.clientHeight) * safeRatio;
  }

  function scrollToBottom() {
    const node = getScrollHost();
    if (node) node.scrollTop = node.scrollHeight;
  }

  function getViewportBlockIndex() {
    return getViewportBlockMetrics().index;
  }

  function scrollLogicalBlock(index: unknown, options: ScrollLogicalBlockOptions = {}) {
    const node = getScrollHost();
    if (!node) return false;
    const blocks = logicalBlockElements();
    const numericIndex = Number(index);
    if (!blocks.length || !Number.isFinite(numericIndex)) return false;
    const safeIndex = Math.max(0, Math.min(blocks.length - 1, Math.round(numericIndex)));
    const target = blocks[safeIndex];
    if (!target) return false;
    const hostRect = node.getBoundingClientRect();
    const targetRect = target.getBoundingClientRect();
    const nextRect = blocks[safeIndex + 1]?.getBoundingClientRect?.();
    const progress = Number.isFinite(Number(options.progress)) ? Math.min(1, Math.max(0, Number(options.progress))) : 0;
    const progressOffset = nextRect
      ? Math.max(0, nextRect.top - targetRect.top) * progress
      : Math.max(0, targetRect.height) * progress;
    const nextTop = Math.max(0, node.scrollTop + targetRect.top - hostRect.top + progressOffset - 18);
    node.scrollTo({ top: nextTop, behavior: options.behavior || "auto" });
    return true;
  }

  function focusLogicalBlock(index: unknown, options: ScrollLogicalBlockOptions = {}) {
    const didScroll = scrollLogicalBlock(index, options);
    getEditor()?.commands.focus(undefined, { scrollIntoView: false });
    return didScroll;
  }

  return {
    focusLogicalBlock,
    getScrollMetrics,
    getScrollTop,
    getViewportBlockIndex,
    guardScrollTop,
    queueScrollMetrics,
    restoreScrollTop,
    scrollLogicalBlock,
    scrollToBottom,
    setScrollRatio,
  };
}
