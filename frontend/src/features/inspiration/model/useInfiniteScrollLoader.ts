import { nextTick, onBeforeUnmount, onMounted, ref } from "vue";

interface InfiniteScrollLoaderOptions {
  canLoadMore: () => boolean;
  isLoading: () => boolean;
  loadMore: () => Promise<unknown> | void;
  rootMargin?: number | undefined;
}

/**
 * 为灵感列表提供用户滚动后触底加载能力，统一处理观察器、滚动兜底和卸载清理。
 */
export function useInfiniteScrollLoader({
  canLoadMore,
  isLoading,
  loadMore,
  rootMargin = 360,
}: InfiniteScrollLoaderOptions) {
  const loaderRef = ref<HTMLElement | null>(null);
  let observer: IntersectionObserver | null = null;
  let observerRoot: HTMLElement | null = null;
  let scrollCheckFrame = 0;
  let hasUserScrolled = false;
  let loadPending = false;

  function resolveScrollRoot() {
    return loaderRef.value?.closest<HTMLElement>(".studio-content") || null;
  }

  function ensureObserver() {
    if (typeof IntersectionObserver === "undefined") return;
    const nextRoot = resolveScrollRoot();
    if (observer && observerRoot === nextRoot) return;
    observer?.disconnect();
    observerRoot = nextRoot;
    observer = new IntersectionObserver(
      (entries) => {
        if (hasUserScrolled && entries.some((entry) => entry.isIntersecting)) {
          void triggerLoadMore();
        }
      },
      {
        root: observerRoot,
        rootMargin: `${rootMargin}px`,
      }
    );
  }

  async function refreshObserver() {
    await nextTick();
    ensureObserver();
    if (!observer) return;
    observer.disconnect();
    if (canLoadMore() && loaderRef.value) {
      observer.observe(loaderRef.value);
    }
  }

  async function triggerLoadMore() {
    if (!hasUserScrolled || loadPending || isLoading() || !canLoadMore()) return;
    loadPending = true;
    try {
      await loadMore();
    } finally {
      loadPending = false;
      await refreshObserver();
    }
  }

  function checkScrollLoader() {
    scrollCheckFrame = 0;
    if (
      !hasUserScrolled
      || loadPending
      || isLoading()
      || !canLoadMore()
      || !loaderRef.value
    ) {
      return;
    }
    const scrollRoot = resolveScrollRoot();
    const viewportBottom = scrollRoot
      ? scrollRoot.getBoundingClientRect().bottom
      : window.innerHeight;
    if (loaderRef.value.getBoundingClientRect().top <= viewportBottom + rootMargin) {
      void triggerLoadMore();
    }
  }

  function scheduleScrollLoader() {
    if (scrollCheckFrame) return;
    scrollCheckFrame = window.requestAnimationFrame(checkScrollLoader);
  }

  function markScrollIntent() {
    hasUserScrolled = true;
    scheduleScrollLoader();
  }

  function handleScroll() {
    if (!hasUserScrolled) return;
    scheduleScrollLoader();
  }

  function resetScrollIntent() {
    hasUserScrolled = false;
  }

  onMounted(() => {
    window.addEventListener("wheel", markScrollIntent, { passive: true });
    window.addEventListener("touchmove", markScrollIntent, { passive: true });
    window.addEventListener("scroll", handleScroll, { passive: true });
    document.addEventListener("scroll", handleScroll, { passive: true, capture: true });
    void refreshObserver();
  });

  onBeforeUnmount(() => {
    observer?.disconnect();
    window.removeEventListener("wheel", markScrollIntent);
    window.removeEventListener("touchmove", markScrollIntent);
    window.removeEventListener("scroll", handleScroll);
    document.removeEventListener("scroll", handleScroll, { capture: true });
    if (scrollCheckFrame) {
      window.cancelAnimationFrame(scrollCheckFrame);
      scrollCheckFrame = 0;
    }
  });

  return {
    loaderRef,
    refreshObserver,
    resetScrollIntent,
  };
}
