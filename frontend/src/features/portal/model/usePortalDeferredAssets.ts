import { computed, ref } from "vue";
import { useIntersectionObserver } from "@vueuse/core";

/** 门户图片提前进入下载区后保留，避免滚动回来重新切换背景。 */
export function usePortalDeferredAssets() {
  const assetTarget = ref<HTMLElement | null>(null);
  const reachedViewport = ref(false);
  const { isSupported, stop } = useIntersectionObserver(
    assetTarget,
    ([entry]) => {
      if (!entry?.isIntersecting) return;
      reachedViewport.value = true;
      stop();
    },
    { rootMargin: "400px" }
  );

  return {
    assetTarget,
    assetsReady: computed(() => reachedViewport.value || !isSupported.value),
  };
}
