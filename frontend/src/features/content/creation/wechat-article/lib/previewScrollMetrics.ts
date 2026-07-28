type ScrollMetricsElement = {
  clientHeight: number;
  scrollHeight: number;
  scrollTop?: unknown | undefined;
};

export type PreviewScrollMetrics = {
  top: number;
  clientHeight: number;
  scrollHeight: number;
  maxScrollTop: number;
  ratio: number;
};

export function scrollMetricsForElement(scrollEl?: ScrollMetricsElement | null): PreviewScrollMetrics | null {
  if (!scrollEl) return null;
  const maxScrollTop = Math.max(0, scrollEl.scrollHeight - scrollEl.clientHeight);
  const top = Number(scrollEl.scrollTop || 0);
  return {
    top,
    clientHeight: scrollEl.clientHeight,
    scrollHeight: scrollEl.scrollHeight,
    maxScrollTop,
    ratio: maxScrollTop > 0 ? Math.min(1, Math.max(0, top / maxScrollTop)) : 0,
  };
}

export function isNearScrollStart(metrics?: Pick<PreviewScrollMetrics, "top"> | null, threshold = 12): boolean {
  return Boolean(metrics && Number(metrics.top || 0) <= threshold);
}

export function isNearScrollEnd(
  metrics?: Pick<PreviewScrollMetrics, "maxScrollTop" | "top"> | null | undefined,
  threshold = 24
): boolean {
  if (!metrics) return false;
  return Number(metrics.maxScrollTop || 0) - Number(metrics.top || 0) <= threshold;
}
