import type { PreviewRefreshOptions } from "./previewInlineTypes";

export type PreviewInlineRefreshStateOptions = {
  hasInlineEditNode?: (() => boolean) | undefined;
  isStreamingHtml?: (() => boolean) | undefined;
  schedulePreviewRefresh?: ((options?: PreviewRefreshOptions) => void) | undefined;
};

export function usePreviewInlineRefreshState(options: PreviewInlineRefreshStateOptions = {}) {
  const hasInlineEditNode = options.hasInlineEditNode || (() => false);
  const isStreamingHtml = options.isStreamingHtml || (() => false);
  const schedulePreviewRefresh = options.schedulePreviewRefresh || (() => {});

  let commitLockUntil = 0;
  let refreshTimer: number | null = null;

  function setCommitLockUntil(value: unknown) {
    commitLockUntil = Number(value) || 0;
  }

  function lockCommit(durationMs = 280) {
    setCommitLockUntil(Date.now() + Math.max(0, Number(durationMs) || 0));
  }

  function clearRefreshTimer() {
    if (refreshTimer) {
      window.clearTimeout(refreshTimer);
      refreshTimer = null;
    }
  }

  function scheduleAfterInlineCommit(refreshOptions: PreviewRefreshOptions = {}) {
    clearRefreshTimer();
    const refreshDelay = Math.max(0, commitLockUntil - Date.now()) + 16;
    refreshTimer = window.setTimeout(() => {
      refreshTimer = null;
      if (!hasInlineEditNode()) {
        schedulePreviewRefresh({
          force: Boolean(refreshOptions.force),
          delayMs: refreshOptions.delayMs,
        });
      }
    }, refreshDelay);
  }

  function shouldSkipLivePreviewRefresh() {
    return Boolean(hasInlineEditNode()) || Date.now() < commitLockUntil || isStreamingHtml();
  }

  function reset() {
    clearRefreshTimer();
    commitLockUntil = 0;
  }

  return {
    clearRefreshTimer,
    lockCommit,
    reset,
    scheduleAfterInlineCommit,
    setCommitLockUntil,
    shouldSkipLivePreviewRefresh,
  };
}
