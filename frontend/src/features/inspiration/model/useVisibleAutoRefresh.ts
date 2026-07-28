import { onBeforeUnmount, onMounted } from "vue";

interface VisibleAutoRefreshOptions {
  canRefresh?: (() => boolean) | undefined;
  delayMs: () => number;
  refresh: () => Promise<unknown> | unknown;
  resumeRefreshThresholdMs?: number | undefined;
}

const MIN_TIMER_DELAY_MS = 1_000;

/**
 * 在页面可见时调度局部数据刷新；页面隐藏时暂停，重新聚焦后按需立即检查。
 */
export function useVisibleAutoRefresh({
  canRefresh = () => true,
  delayMs,
  refresh,
  resumeRefreshThresholdMs = 5_000,
}: VisibleAutoRefreshOptions) {
  let mounted = false;
  let refreshRunning = false;
  let refreshTimer = 0;
  let lastRefreshAt = 0;

  function isPageVisible() {
    return typeof document === "undefined" || document.visibilityState !== "hidden";
  }

  function clear() {
    if (!refreshTimer) return;
    window.clearTimeout(refreshTimer);
    refreshTimer = 0;
  }

  function normalizedDelay(value: unknown) {
    const parsed = Number(value);
    return Number.isFinite(parsed) && parsed > 0
      ? Math.max(MIN_TIMER_DELAY_MS, Math.round(parsed))
      : MIN_TIMER_DELAY_MS;
  }

  function schedule(overrideDelayMs?: number) {
    clear();
    if (!mounted || !isPageVisible()) return;
    refreshTimer = window.setTimeout(() => {
      refreshTimer = 0;
      void runRefresh();
    }, normalizedDelay(overrideDelayMs ?? delayMs()));
  }

  async function runRefresh() {
    clear();
    if (!mounted || !isPageVisible()) return;
    if (refreshRunning || !canRefresh()) {
      schedule();
      return;
    }
    refreshRunning = true;
    try {
      await refresh();
      lastRefreshAt = Date.now();
    } catch {
      // 自动刷新失败时保留当前列表，下一轮继续检查。
    } finally {
      refreshRunning = false;
      schedule();
    }
  }

  function markRefreshed() {
    lastRefreshAt = Date.now();
    schedule();
  }

  function handlePageResume() {
    if (!isPageVisible()) {
      clear();
      return;
    }
    const elapsed = lastRefreshAt ? Date.now() - lastRefreshAt : Number.POSITIVE_INFINITY;
    if (elapsed >= resumeRefreshThresholdMs) {
      void runRefresh();
      return;
    }
    schedule();
  }

  onMounted(() => {
    mounted = true;
    document.addEventListener("visibilitychange", handlePageResume);
    window.addEventListener("focus", handlePageResume);
    schedule();
  });

  onBeforeUnmount(() => {
    mounted = false;
    clear();
    document.removeEventListener("visibilitychange", handlePageResume);
    window.removeEventListener("focus", handlePageResume);
  });

  return {
    clear,
    markRefreshed,
    refreshNow: runRefresh,
    schedule,
  };
}
