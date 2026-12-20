import { computed, nextTick, onBeforeUnmount, ref, shallowRef, watch } from "vue";
import { useRoute, useRouter } from "vue-router";
import { getTaskPage, type TaskFilters, type WorkspaceTaskPage } from "../../api/task-feed.api";
import { TASK_BUCKETS, TASK_CATEGORIES } from "../../lib/taskLinks";
import { isTaskAccessError, useTaskFeedStore } from "../state/taskFeed.store";

/** 输入停止后再请求，中文输入法组合期间以最终输入为准。 */
const SEARCH_DELAY_MS = 320;

/** 过滤条件在路由中，任务事实只保留在本页。摘要版本变化时按当前游标回查。 */
export function useTasksPageRuntime() {
  const feed = useTaskFeedStore();
  const router = useRouter();
  const route = useRoute();
  const page = shallowRef<WorkspaceTaskPage | null>(null);
  const loading = ref(false);
  const error = ref("");
  const requested = ref(0);
  const filters = computed<TaskFilters>(() => ({
    bucket: TASK_BUCKETS.find((entry) => entry.value === route.query["bucket"])?.value ?? "",
    category: TASK_CATEGORIES.find((entry) => entry.value === route.query["category"])?.value ?? "",
    keyword: String(route.query["keyword"] ?? "").slice(0, 100),
    cursor: /^\d{1,19}$/.test(String(route.query["cursor"])) ? String(route.query["cursor"]) : "",
  }));
  const search = ref(filters.value.keyword);
  const scroller = () => document.querySelector<HTMLElement>(".studio-content");
  let timer: ReturnType<typeof setTimeout> | undefined;
  let lastPath = route.fullPath;
  const filterKey = computed(() => JSON.stringify(filters.value));

  watch(
    [
      filterKey,
      () => feed.memberKey,
      () => feed.denied,
      () => feed.visible,
      () => feed.revision,
      () => feed.refreshKey,
      requested,
    ],
    async ([key, scope, denied, visible], old, onCleanup) => {
      if (route.path !== "/tasks") return;
      lastPath = route.fullPath;
      const changed = key !== old[0] || scope !== old[1];
      if (changed || denied) {
        page.value = null;
        error.value = "";
        search.value = filters.value.keyword;
      }
      loading.value = false;
      if (!scope || denied || !visible) return;
      const workspace = feed.workspaceId;
      const controller = new AbortController();
      onCleanup(() => controller.abort());
      loading.value = true;
      try {
        const data = await getTaskPage(workspace, filters.value, controller.signal);
        if (controller.signal.aborted) return;
        if (data.workspaceId !== workspace) throw new Error("任务空间已变化");
        const firstLoad = page.value === null;
        page.value = data;
        error.value = "";
        if (firstLoad) {
          await nextTick();
          const viewport = scroller();
          if (viewport && !controller.signal.aborted)
            viewport.scrollTop = feed.historyPath === lastPath ? feed.historyScroll : 0;
        }
      } catch (cause) {
        if (controller.signal.aborted) return;
        if (isTaskAccessError(cause)) page.value = null;
        error.value = isTaskAccessError(cause) ? "任务已不可访问" : "暂时无法更新任务列表";
      } finally {
        if (!controller.signal.aborted) loading.value = false;
      }
    },
    { immediate: true }
  );

  function change(patch: Partial<TaskFilters>) {
    clearTimeout(timer);
    if (patch.cursor === undefined) feed.cursors = [];
    const next = { ...filters.value, keyword: search.value.trim(), cursor: "", ...patch };
    const query = Object.fromEntries(Object.entries(next).filter(([, value]) => value));
    void router.replace({ path: "/tasks", query });
  }

  function setSearch(value: string) {
    search.value = value;
    clearTimeout(timer);
    timer = setTimeout(() => change({}), SEARCH_DELAY_MS);
  }

  function paginate(forward: boolean) {
    const current = filters.value.cursor;
    if (forward) {
      const cursor = page.value?.nextCursor;
      if (!cursor) return;
      feed.cursors.push(current);
      change({ cursor });
    } else change({ cursor: feed.cursors.pop() ?? "" });
  }

  function refresh() {
    requested.value++;
    void feed.refresh();
  }

  onBeforeUnmount(() => {
    clearTimeout(timer);
    feed.historyPath = lastPath;
    feed.historyScroll = scroller()?.scrollTop ?? 0;
  });

  return { feed, page, filters, search, loading, error, change, setSearch, paginate, refresh };
}
