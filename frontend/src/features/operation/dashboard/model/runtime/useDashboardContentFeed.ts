import { computed, nextTick, ref, watch, type Ref } from "vue";
import type { RouteLocationRaw } from "vue-router";

import { getDashboardIdeas, getDashboardWorks } from "../../api";
import { IDEAS_PAGE_SIZE, WORKS_PAGE_SIZE } from "../../config";
import { defaultPagination, normalizePagination } from "../../lib/dashboardDisplay";
import type { DashboardState, HomeRecord } from "../state";

type HomeRouteQuery = HomeRecord;

interface PaginationState extends HomeRecord {
  total?: number | undefined;
  nextOffset?: number | null | undefined;
  hasMore?: boolean | undefined;
}

interface DashboardContentPayload extends HomeRecord {
  items?: unknown[] | undefined;
  ideas?: unknown[] | undefined;
  pagination?: PaginationState | undefined;
}

interface RouteLike {
  query?: HomeRouteQuery | undefined;
}

interface RouterLike {
  replace?: ((to: RouteLocationRaw) => unknown) | undefined;
}

interface NotifyLike {
  error?: ((message: string) => void) | undefined;
}

interface DashboardContentFeedOptions {
  state: DashboardState;
  route?: RouteLike | undefined;
  router?: RouterLike | undefined;
  additionalWorks?: Ref<HomeRecord[]> | undefined;
  notify?: NotifyLike | undefined;
  applyIdeasPayload?: ((payload: DashboardContentPayload, append: boolean) => void) | undefined;
  scheduleIdeasFillPoll?: ((append: boolean, offset: number) => void) | undefined;
}

function redirectTo(error: unknown) {
  return error && typeof error === "object" && "redirectTo" in error
    ? (error as { redirectTo?: unknown }).redirectTo
    : "";
}

function errorMessage(error: unknown, fallback: string) {
  if (!error || typeof error !== "object" || !("message" in error)) return fallback;
  return String((error as { message?: unknown }).message || fallback);
}

export function useDashboardContentFeed(options: DashboardContentFeedOptions) {
  const state = options.state;
  const route = options.route;
  const router = options.router;
  const additionalWorks = options.additionalWorks || ref([]);
  const notify = options.notify || {};
  const applyIdeasPayload = options.applyIdeasPayload || (() => {});
  const scheduleIdeasFillPoll = options.scheduleIdeasFillPoll || (() => {});

  const contentSectionRef: Ref<HTMLElement | null> = ref(null);
  const contentLoaderRef: Ref<HTMLElement | null> = ref(null);
  const contentMode = ref<"ideas" | "works">("ideas");
  let disposed = false;
  let contentObserver: IntersectionObserver | null = null;

  const displayWorks = computed(() =>
    [...additionalWorks.value, ...state.works].sort((left, right) =>
      String(right["updatedAt"] || "").localeCompare(String(left["updatedAt"] || ""))
    )
  );
  const activeItems = computed(() => (contentMode.value === "works" ? displayWorks.value : state.ideas));
  const activePagination = computed(() => {
    if (contentMode.value === "works") {
      return {
        ...state.pagination.works,
        total: Number(state.pagination.works.total || 0) + additionalWorks.value.length,
      };
    }
    return state.pagination.ideas || defaultPagination();
  });
  const activeLoading = computed(() => (contentMode.value === "works" ? state.loadingWorks : state.loadingIdeas));
  const activeEmptyTitle = computed(() => (contentMode.value === "works" ? "还没有作品" : "还没有灵感"));
  const activeEmptyDesc = computed(() =>
    contentMode.value === "works"
      ? "直接从上面的输入框开始创作第一篇。"
      : "进入首页会自动抓取热点，暂时没有结果可以稍后再看。"
  );

  async function observeContentLoader() {
    await nextTick();
    if (!contentObserver) return;
    contentObserver.disconnect();
    if (activePagination.value.hasMore && contentLoaderRef.value) {
      contentObserver.observe(contentLoaderRef.value);
    }
  }

  async function loadMoreWorks() {
    if (state.loadingWorks || !state.pagination.works.hasMore) return;
    state.loadingWorks = true;
    try {
      const offset = state.pagination.works.nextOffset ?? state.works.length;
      const result = await getDashboardWorks({ limit: WORKS_PAGE_SIZE, offset });
      if (disposed) return;
      const items = Array.isArray(result.items) ? (result.items as HomeRecord[]) : [];
      state.works = [...state.works, ...items];
      state.pagination.works = normalizePagination(result.pagination, state.works.length, WORKS_PAGE_SIZE);
    } catch (error) {
      if (disposed) return;
      const redirect = redirectTo(error);
      if (redirect) {
        router?.replace?.(redirect);
        return;
      }
      notify.error?.(errorMessage(error, "作品加载失败"));
    } finally {
      state.loadingWorks = false;
      observeContentLoader();
    }
  }

  async function loadMoreIdeas() {
    if (state.loadingIdeas || !state.pagination.ideas.hasMore) return;
    state.loadingIdeas = true;
    try {
      const offset = state.pagination.ideas.nextOffset ?? state.ideas.length;
      const result = await getDashboardIdeas({ limit: IDEAS_PAGE_SIZE, offset });
      if (disposed) return;
      applyIdeasPayload(result, true);
      scheduleIdeasFillPoll(true, offset);
    } catch (error) {
      if (disposed) return;
      const redirect = redirectTo(error);
      if (redirect) {
        router?.replace?.(redirect);
        return;
      }
      notify.error?.(errorMessage(error, "思路加载失败"));
    } finally {
      state.loadingIdeas = false;
      observeContentLoader();
    }
  }

  async function shuffleIdeas(initialOffset?: number) {
    if (state.loadingIdeas) return;
    state.loadingIdeas = true;
    try {
      const offset = typeof initialOffset === "number" ? initialOffset :
        state.pagination.ideas.hasMore ? (state.pagination.ideas.nextOffset ?? state.ideas.length) : 0;
      const result = await getDashboardIdeas({ limit: IDEAS_PAGE_SIZE, offset });
      if (disposed) return;
      applyIdeasPayload(result, false);
      scheduleIdeasFillPoll(false, offset);
    } catch (error) {
      if (disposed) return;
      const redirect = redirectTo(error);
      if (redirect) {
        router?.replace?.(redirect);
        return;
      }
      notify.error?.(errorMessage(error, "灵感换一批失败"));
    } finally {
      state.loadingIdeas = false;
      observeContentLoader();
    }
  }

  async function loadMoreActiveContent() {
    if (disposed) return;
    if (contentMode.value === "works") {
      await loadMoreWorks();
      return;
    }
    await loadMoreIdeas();
  }

  function setupContentObserver() {
    if (disposed || typeof IntersectionObserver === "undefined") return;
    contentObserver = new IntersectionObserver(
      (entries) => {
        for (const entry of entries) {
          if (!entry.isIntersecting) continue;
          loadMoreActiveContent();
        }
      },
      { rootMargin: "280px 0px" }
    );
    observeContentLoader();
  }

  function syncContentModeFromRoute() {
    if (route?.query?.["focus"] === "works") {
      contentMode.value = "works";
    } else if (route?.query?.["focus"] === "ideas") {
      contentMode.value = "ideas";
    }
  }

  function scrollToFocus() {
    syncContentModeFromRoute();
    if (route?.query?.["focus"] === "ideas" || route?.query?.["focus"] === "works") {
      nextTick(() => contentSectionRef.value?.scrollIntoView({ behavior: "smooth", block: "start" }));
    }
  }

  function dispose() {
    disposed = true;
    contentObserver?.disconnect();
    contentObserver = null;
  }

  watch(
    () => route?.query?.["focus"],
    () => scrollToFocus()
  );

  watch(contentMode, () => observeContentLoader());

  watch(
    () => [state.pagination.ideas.hasMore, state.pagination.works.hasMore, additionalWorks.value.length],
    () => observeContentLoader()
  );

  return {
    activeEmptyDesc,
    activeEmptyTitle,
    activeItems,
    activeLoading,
    activePagination,
    contentLoaderRef,
    contentMode,
    contentSectionRef,
    dispose,
    displayWorks,
    loadMoreActiveContent,
    loadMoreIdeas,
    loadMoreWorks,
    observeContentLoader,
    scrollToFocus,
    setupContentObserver,
    shuffleIdeas,
    syncContentModeFromRoute,
  };
}
