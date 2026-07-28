import { onBeforeUnmount, onMounted, ref } from "vue";

import { mountPortalAbilityRuntime } from "./usePortalAbilityRuntime";
import { mountPortalHeroRuntime } from "./usePortalHeroRuntime";
import { mountPortalNavRuntime } from "./usePortalNavRuntime";
import { mountPortalRevealRuntime } from "./usePortalRevealRuntime";

const PORTAL_PAGE_CLASS = "portal-page-scrollbar-hidden";

export function usePortalHomeRuntime() {
  const portalRoot = ref<HTMLElement | null>(null);
  const cleanupCallbacks: Array<() => void> = [];

  onMounted(() => {
    const root = portalRoot.value;
    if (!root) return;

    document.documentElement.classList.add(PORTAL_PAGE_CLASS);

    const reduceMotionQuery = window.matchMedia("(prefers-reduced-motion: reduce)");
    const syncReducedMotion = () => {
      root.classList.toggle("reduce-motion", reduceMotionQuery.matches);
    };
    syncReducedMotion();
    reduceMotionQuery.addEventListener("change", syncReducedMotion);

    const heroNavState = {
      progress: 0,
      inHeroRange: false,
    };
    const navRuntime = mountPortalNavRuntime(root, () => heroNavState);

    cleanupCallbacks.push(
      () => document.documentElement.classList.remove(PORTAL_PAGE_CLASS),
      () => reduceMotionQuery.removeEventListener("change", syncReducedMotion),
      navRuntime.cleanup,
      mountPortalHeroRuntime(root, reduceMotionQuery, {
        onNavUpdate: ({ progress, inHeroRange, skipSectionRead }) => {
          heroNavState.progress = progress;
          heroNavState.inHeroRange = inHeroRange;
          navRuntime.update(skipSectionRead === undefined ? undefined : { skipSectionRead });
        },
      }),
      mountPortalAbilityRuntime(root),
      mountPortalRevealRuntime(root)
    );
  });

  onBeforeUnmount(() => {
    cleanupCallbacks.splice(0).forEach((cleanup) => cleanup());
  });

  return { portalRoot };
}
