import { computed, onScopeDispose, ref, watch } from "vue";
import { pagePlatformAccounts, pageWorkspacePlatforms } from "../../api/account-directory.api";
import type { WorkspacePlatformSummary } from "../../api/account-directory.api";

/** 平台目录单次容量，单位：条；禁止扫描所有分页。 */
export const ACCOUNT_PLATFORM_PAGE_SIZE = 20;
/** 平台关键词输入防抖，单位：毫秒。 */
const PLATFORM_SEARCH_DELAY_MS = 300;

interface PlatformDirectoryTarget {
  workspaceId: string | number | null | undefined;
  visible: boolean;
  onlyMine: boolean;
  status?: "active" | "disabled";
  revision?: number;
  includeAccountCount?: boolean;
}

/** 按统一目录分页；停用/缺失的已有平台由 onlyMine 查询保留。 */
export function useAccountPlatformPicker(target: () => PlatformDirectoryTarget) {
  const records = ref<WorkspacePlatformSummary[]>([]);
  const query = ref("");
  const page = ref(1);
  const totalCount = ref(0);
  const accountCount = ref<number | null>(null);
  const loading = ref(false);
  const error = ref("");
  let revision = 0;
  let controller: AbortController | null = null;
  let timer: ReturnType<typeof setTimeout> | null = null;
  let disposed = false;

  const hasMore = computed(() => page.value * ACCOUNT_PLATFORM_PAGE_SIZE < totalCount.value);

  async function fetchPage(nextPage: number, append = false) {
    const current = target();
    const active = ++revision;
    controller?.abort();
    if (!current.visible || !current.workspaceId || disposed) {
      records.value = []; totalCount.value = 0; accountCount.value = null; loading.value = false; error.value = "";
      return;
    }
    controller = new AbortController();
    const signal = controller.signal;
    loading.value = true;
    error.value = "";
    // 总数是可选摘要，失败或慢响应不阻断平台目录；两种响应都验证当前请求。
    if (current.includeAccountCount && !append) {
      void pagePlatformAccounts({ workspaceId: String(current.workspaceId), page: 1, size: 1 }, signal).then(
        (accounts) => { if (active === revision && !disposed) accountCount.value = accounts.totalCount; },
        () => { if (active === revision && !disposed) accountCount.value = null; },
      );
    } else if (!current.includeAccountCount) accountCount.value = null;
    try {
      const result = await pageWorkspacePlatforms({
        workspaceId: String(current.workspaceId), onlyMine: current.onlyMine,
        page: nextPage, size: ACCOUNT_PLATFORM_PAGE_SIZE, query: query.value.trim(),
        ...(current.status ? { status: current.status } : {}),
      }, signal);
      if (active !== revision || disposed) return;
      if (!append && !result.records.length && result.totalCount > 0 && nextPage > 1) {
        page.value = Math.max(1, Math.ceil(result.totalCount / ACCOUNT_PLATFORM_PAGE_SIZE));
        void load(); return;
      }
      records.value = append
        ? [...new Map([...records.value, ...result.records].map((item) => [item.platformKey, item])).values()]
        : result.records;
      page.value = nextPage;
      totalCount.value = result.totalCount;
    } catch (cause) {
      if (active === revision && !signal.aborted && !disposed) {
        error.value = cause instanceof Error ? cause.message : "读取平台目录失败";
      }
    } finally {
      if (active === revision && !disposed) loading.value = false;
    }
  }

  function load() { return fetchPage(page.value); }
  function loadMore() {
    if (!loading.value && hasMore.value) return fetchPage(page.value + 1, true);
    return undefined;
  }

  function clearTimer() { if (timer) clearTimeout(timer); timer = null; }
  function search() { clearTimer(); page.value = 1; void load(); }
  function goTo(next: number) {
    if (loading.value || next < 1 || next > Math.max(1, Math.ceil(totalCount.value / ACCOUNT_PLATFORM_PAGE_SIZE))) return;
    clearTimer(); page.value = next; void load();
  }
  const targetKey = computed(() => {
    const current = target();
    return JSON.stringify([current.workspaceId, current.visible, current.onlyMine, current.status,
      current.revision, current.includeAccountCount]);
  });
  watch(targetKey, () => {
    clearTimer(); records.value = []; totalCount.value = 0; accountCount.value = null;
    page.value = 1; void load();
  }, { immediate: true, flush: "sync" });
  watch(query, () => {
    clearTimer(); controller?.abort(); revision += 1;
    loading.value = Boolean(target().visible && target().workspaceId && !disposed);
    records.value = []; totalCount.value = 0; error.value = ""; page.value = 1;
    timer = setTimeout(search, PLATFORM_SEARCH_DELAY_MS);
  }, { flush: "sync" });
  onScopeDispose(() => { disposed = true; revision += 1; controller?.abort(); clearTimer(); });
  return { records, query, page, totalCount, accountCount, loading, error, hasMore, load, loadMore, search, goTo };
}
