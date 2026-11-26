import { computed, ref, watch } from "vue";
import type { RouteLocationNormalizedLoaded, Router } from "vue-router";

import type {
  InspirationContentType,
  InspirationDiscoveryMode,
  InspirationDiscoveryPlatform,
} from "../../api";
import { useInspirationDiscoveryStore } from "../inspiration.discovery.store";
import {
  inspirationDiscoverPath,
  normalizeInspirationRoute,
  routeTypeForSubscription,
  subscriptionTypeForRoute,
} from "../route-state";
import { useInfiniteScrollLoader } from "../useInfiniteScrollLoader";
import {
  normalizeSubscriptionType,
  subscriptionTypeLabel,
} from "../../ui/subscription-type-options";

interface SubscriptionDiscoveryCatalogRuntimeOptions {
  discoveryStore: ReturnType<typeof useInspirationDiscoveryStore>;
  route: RouteLocationNormalizedLoaded;
  router: Router;
}

/** 订阅发现页的目录查询、分页、筛选和路由导航。 */
export function useSubscriptionDiscoveryCatalogRuntime(
  options: SubscriptionDiscoveryCatalogRuntimeOptions
) {
  const { discoveryStore, route, router } = options;
  const routeState = computed(() => normalizeInspirationRoute(route.query, route.path));
  const discoveryMode = computed<InspirationDiscoveryMode>(() => routeState.value.discoverMode || "popular");
  const subscriptionType = computed(() => subscriptionTypeForRoute(routeState.value.type));
  const searchKeyword = ref("");

  const selectedPlatform = computed(() =>
    discoveryStore.platforms.find(
      (item) => String(item.platformId) === String(routeState.value.platformId || "")
    )
  );
  const showCategoryDirectory = computed(
    () => discoveryMode.value === "category" && (
      !routeState.value.subscriptionTypeKey ||
      discoveryStore.platformsCategoryKey !== routeState.value.subscriptionTypeKey
    )
  );
  const showPlatforms = computed(
    () => discoveryMode.value !== "platform" && discoveryMode.value !== "popular" && !showCategoryDirectory.value
  );
  const discoveryHasMore = computed(() =>
    showPlatforms.value ? discoveryStore.platformsHasMore : discoveryStore.channelsHasMore
  );
  const discoveryHasItems = computed(() =>
    showPlatforms.value ? discoveryStore.platforms.length > 0 : discoveryStore.channels.length > 0
  );
  const activeDiscoveryType = computed<InspirationContentType>(() => subscriptionType.value || "article");
  const platformFiltersByType = computed(
    () => !routeState.value.allChannels && !routeState.value.subscriptionTypeKey
  );
  const pageHeading = computed(() => {
    if (discoveryMode.value === "platform") {
      return selectedPlatform.value?.platformName || discoveryStore.channelsPlatformName || "平台 RSS 频道";
    }
    if (discoveryMode.value === "search") {
      return `搜索平台：${routeState.value.keyword || ""}`;
    }
    if (discoveryMode.value === "popular" && routeState.value.keyword) {
      return `搜索频道：${routeState.value.keyword}`;
    }
    if (!showCategoryDirectory.value && routeState.value.subscriptionTypeKey) {
      return (
        discoveryStore.categories.find((item) => item.key === routeState.value.subscriptionTypeKey)?.label ||
        "分类平台"
      );
    }
    return discoveryMode.value === "popular" ? "高热 RSS 频道" : "订阅类型";
  });
  const discoverySearchPlaceholder = computed(() => {
    const label = subscriptionTypeLabel(activeDiscoveryType.value);
    if (discoveryMode.value === "popular") return "搜索全部 RSS 频道";
    if (discoveryMode.value === "platform") {
      if (routeState.value.subscriptionTypeKey) return "搜索该平台在本分类下的频道";
      return platformFiltersByType.value ? `搜索当前平台的${label}频道` : "搜索当前平台的全部频道";
    }
    return "搜索全部 RSS 平台";
  });

  function defaultContentType() {
    return subscriptionType.value || "article";
  }

  async function loadCurrentDiscovery(refreshCategories = false, append = false) {
    if (refreshCategories || !discoveryStore.categories.length) {
      await discoveryStore.loadCategories().catch(() => undefined);
    }
    const { subscriptionTypeKey, platformId, type, keyword } = routeState.value;
    if (
      (discoveryMode.value === "category" || discoveryMode.value === "platform") &&
      subscriptionTypeKey && discoveryStore.categories.length &&
      !discoveryStore.categories.some((category) => category.key === subscriptionTypeKey)
    ) {
      // 旧书签中的分类已经合并时，仍可浏览原平台或重新选择分类。
      await router.replace(inspirationDiscoverPath(type, discoveryMode.value === "platform" && platformId
        ? { mode: "platform", platformId, allChannels: true, keyword }
        : { mode: "category" }));
      return;
    }
    if (discoveryMode.value === "category" && !subscriptionTypeKey) {
      await refreshDiscoveryObserver();
      return;
    }
    if (discoveryMode.value === "popular") {
      const keyword = (routeState.value.keyword || "").trim();
      await discoveryStore
        .loadPopularChannels(
          {
            ...(!keyword && subscriptionType.value ? { inspirationType: subscriptionType.value } : {}),
            keyword,
            pageNo: append ? discoveryStore.channelsPageNo + 1 : 1,
            pageSize: 20,
            sort: "hot",
          },
          { append }
        )
        .catch(() => undefined);
      await refreshDiscoveryObserver();
      return;
    }
    if (discoveryMode.value === "platform" && routeState.value.platformId) {
      await discoveryStore
        .loadChannels(
          {
            ...(routeState.value.subscriptionTypeKey ? { subscriptionTypeKey: routeState.value.subscriptionTypeKey } : {}),
            ...(platformFiltersByType.value ? { inspirationType: activeDiscoveryType.value } : {}),
            keyword: searchKeyword.value.trim(),
            pageNo: append ? discoveryStore.channelsPageNo + 1 : 1,
            pageSize: 20,
            platformId: routeState.value.platformId,
            sort: "hot",
          },
          { append }
        )
        .catch(() => undefined);
      await refreshDiscoveryObserver();
      return;
    }

    const mode: Extract<InspirationDiscoveryMode, "category" | "search"> =
      discoveryMode.value === "search" ? "search" : "category";
    const searchesAllPlatforms = mode === "search";
    await discoveryStore
      .loadPlatforms(
        mode,
        {
          keyword: routeState.value.keyword || "",
          pageNo: append ? discoveryStore.platformsPageNo + 1 : 1,
          pageSize: 20,
          sort: mode === "category" ? "catalog" : "hot",
          ...(!searchesAllPlatforms ? { subscriptionTypeKey: routeState.value.subscriptionTypeKey || "" } : {}),
        },
        { append }
      )
      .catch(() => undefined);
    await refreshDiscoveryObserver();
  }

  async function loadMoreDiscovery() {
    if (discoveryStore.loading || !discoveryHasMore.value) return;
    await loadCurrentDiscovery(false, true);
  }

  const {
    loaderRef: discoveryLoaderRef,
    refreshObserver: refreshDiscoveryObserver,
    resetScrollIntent: resetDiscoveryScrollIntent,
  } = useInfiniteScrollLoader({
    canLoadMore: () => discoveryHasMore.value,
    isLoading: () => discoveryStore.loading,
    loadMore: loadMoreDiscovery,
  });

  function switchDiscoveryMode(value: unknown) {
    const mode = value === "category" ? "category" : "popular";
    void router.push(inspirationDiscoverPath(routeState.value.type, { mode }));
  }

  function switchPopularType(value: unknown) {
    const type = value === "all" ? "hotlist" : routeTypeForSubscription(normalizeSubscriptionType(value));
    void router.push(
      inspirationDiscoverPath(type, {
        keyword: searchKeyword.value.trim(),
        mode: "popular",
      })
    );
  }

  function selectCategory(subscriptionTypeKey: string) {
    void router.push(
      inspirationDiscoverPath(routeState.value.type, {
        mode: "category",
        subscriptionTypeKey,
      })
    );
  }

  function openPlatform(platform: InspirationDiscoveryPlatform) {
    const fromGlobalSearch = discoveryMode.value === "search";
    void router.push(
      inspirationDiscoverPath(routeState.value.type, {
        allChannels: fromGlobalSearch,
        mode: "platform",
        originKeyword: fromGlobalSearch ? routeState.value.keyword : undefined,
        platformId: platform.platformId,
        subscriptionTypeKey: fromGlobalSearch ? undefined : routeState.value.subscriptionTypeKey,
      })
    );
  }

  function backToPlatforms() {
    if (routeState.value.allChannels) {
      void router.push(
        inspirationDiscoverPath(routeState.value.type, {
          keyword: routeState.value.originKeyword,
          mode: "search",
        })
      );
      return;
    }
    void router.push(
      inspirationDiscoverPath(routeState.value.type, {
        mode: routeState.value.subscriptionTypeKey ? "category" : "popular",
        subscriptionTypeKey: routeState.value.subscriptionTypeKey,
      })
    );
  }

  function submitSearch() {
    const keyword = searchKeyword.value.trim();
    if (discoveryMode.value === "popular") {
      void router.push(
        inspirationDiscoverPath(routeState.value.type, {
          keyword,
          mode: "popular",
        })
      );
      return;
    }
    if (discoveryMode.value === "platform" && routeState.value.platformId) {
      void router.push(
        inspirationDiscoverPath(routeState.value.type, {
          allChannels: routeState.value.allChannels,
          keyword,
          mode: "platform",
          originKeyword: routeState.value.originKeyword,
          platformId: routeState.value.platformId,
          subscriptionTypeKey: routeState.value.subscriptionTypeKey,
        })
      );
      return;
    }
    if (!keyword) return;
    void router.push(
      inspirationDiscoverPath(routeState.value.type, {
        keyword,
        mode: "search",
      })
    );
  }

  async function initializeCatalog() {
    searchKeyword.value = routeState.value.keyword || "";
    await loadCurrentDiscovery(true);
  }

  watch(
    () => [
      routeState.value.allChannels,
      routeState.value.type,
      routeState.value.view,
      routeState.value.discoverMode,
      routeState.value.keyword,
      routeState.value.originKeyword,
      routeState.value.platformId,
      routeState.value.subscriptionTypeKey,
    ],
    async () => {
      resetDiscoveryScrollIntent();
      searchKeyword.value = routeState.value.keyword || "";
      await loadCurrentDiscovery();
    }
  );

  return {
    popularType: computed(() => subscriptionType.value || "all"),
    backToPlatforms,
    defaultContentType,
    discoveryHasItems,
    discoveryHasMore,
    discoveryLoaderRef,
    discoveryMode,
    discoverySearchPlaceholder,
    initializeCatalog,
    loadCurrentDiscovery,
    openPlatform,
    pageHeading,
    routeState,
    searchKeyword,
    selectCategory,
    selectedPlatform,
    showCategoryDirectory,
    showPlatforms,
    submitSearch,
    switchDiscoveryMode,
    switchPopularType,
  };
}
