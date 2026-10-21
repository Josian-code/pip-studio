import { computed, onScopeDispose, reactive, ref, watch } from "vue";
import { pagePlatformAccounts } from "../../api";
import type { PlatformAccountSummary } from "../../api";
import { accountPlatformKey } from "../../lib/platformDirectory";

/** 设置页账号单次容量，单位：条；禁止读取全量后内存分页。 */
export const ACCOUNT_DIRECTORY_PAGE_SIZE = 20;
/** 账号关键词输入防抖，单位：毫秒。 */
const ACCOUNT_SEARCH_DELAY_MS = 300;

/** 设置页账号目录只读数据库分页，不保存账号全集到页面或 Pinia。 */
export function useSettingsAccountDirectory(target: () => {
  workspaceId: string | number | null | undefined;
  platformKey: string;
  visible: boolean;
  revision: number;
}) {
  const records = ref<PlatformAccountSummary[]>([]);
  const totalCount = ref(0);
  const workspaceHasAccounts = ref<boolean | null>(null);
  const page = ref(1);
  const query = ref("");
  const filters = reactive({ domain: "", audience: "", authStatus: "" });
  const loading = ref(false);
  const error = ref("");
  let request = 0;
  let timer: ReturnType<typeof setTimeout> | null = null;
  let controller: AbortController | null = null;
  let disposed = false;

  async function load() {
    const current = target();
    const generation = ++request;
    controller?.abort();
    if (!current.visible || !current.workspaceId || disposed) {
      records.value = [];
      totalCount.value = 0;
      workspaceHasAccounts.value = null;
      loading.value = false;
      error.value = "";
      return;
    }
    controller = new AbortController();
    const signal = controller.signal;
    loading.value = true;
    error.value = "";
    try {
      const result = await pagePlatformAccounts({
        workspaceId: String(current.workspaceId),
        ...(current.platformKey === "all" ? {} : {
          platformKey: accountPlatformKey(current.platformKey),
        }),
        query: query.value.trim(),
        domain: filters.domain.trim(),
        audience: filters.audience.trim(),
        authStatus: filters.authStatus,
        page: page.value,
        size: ACCOUNT_DIRECTORY_PAGE_SIZE,
      }, signal);
      if (generation !== request || disposed) return;
      let hasAccounts = result.totalCount > 0;
      // 筛选无结果不能视为空空间；只查询一条以取得空间总数，不读取账号全集。
      if (!hasAccounts && (current.platformKey !== "all" || query.value.trim()
        || filters.domain.trim() || filters.audience.trim() || filters.authStatus)) {
        const workspacePage = await pagePlatformAccounts({
          workspaceId: String(current.workspaceId), page: 1, size: 1,
        }, signal);
        if (generation !== request || disposed) return;
        hasAccounts = workspacePage.totalCount > 0;
      }
      workspaceHasAccounts.value = hasAccounts;
      if (!result.records.length && result.totalCount > 0 && page.value > 1) {
        page.value = Math.max(1, Math.ceil(result.totalCount / ACCOUNT_DIRECTORY_PAGE_SIZE));
        void load();
        return;
      }
      records.value = result.records;
      totalCount.value = result.totalCount;
    } catch (cause) {
      if (generation === request && !signal.aborted && !disposed) {
        error.value = cause instanceof Error ? cause.message : "账号列表加载失败";
      }
    } finally {
      if (generation === request && !disposed) loading.value = false;
    }
  }

  const targetKey = computed(() => {
    const current = target();
    return JSON.stringify([current.workspaceId, current.platformKey, current.visible, current.revision]);
  });
  function clearTimer() { if (timer) clearTimeout(timer); timer = null; }
  function search() { clearTimer(); page.value = 1; void load(); }
  watch(targetKey, () => {
    clearTimer(); page.value = 1; records.value = []; totalCount.value = 0;
    workspaceHasAccounts.value = null;
    void load();
  }, { immediate: true, flush: "sync" });
  watch([query, () => filters.domain, () => filters.audience, () => filters.authStatus], () => {
    clearTimer(); controller?.abort(); request += 1;
    loading.value = Boolean(target().visible && target().workspaceId && !disposed);
    records.value = []; totalCount.value = 0; error.value = ""; page.value = 1;
    timer = setTimeout(() => { void load(); }, ACCOUNT_SEARCH_DELAY_MS);
  }, { flush: "sync" });
  function goTo(nextPage: number) {
    if (loading.value || !Number.isInteger(nextPage) || nextPage < 1
      || nextPage > Math.max(1, Math.ceil(totalCount.value / ACCOUNT_DIRECTORY_PAGE_SIZE))) return;
    clearTimer(); page.value = nextPage; void load();
  }
  onScopeDispose(() => { disposed = true; request += 1; controller?.abort(); clearTimer(); });
  function clearFilters() {
    query.value = "";
    Object.assign(filters, { domain: "", audience: "", authStatus: "" });
  }
  return { records, totalCount, workspaceHasAccounts, page, query, filters, clearFilters, loading, error, load, search, goTo };
}
