import { computed, onScopeDispose, ref, watch } from "vue";
import { pagePlatformAccounts } from "../../api";
import type { PlatformAccountSummary } from "../../api";

/** 设置页账号目录只读数据库分页，不保存账号全集到页面或 Pinia。 */
export function useSettingsAccountDirectory(target: () => {
  workspaceId: string | number | null | undefined;
  platformKey: string;
  visible: boolean;
  revision: number;
}) {
  const records = ref<PlatformAccountSummary[]>([]);
  const totalCount = ref(0);
  const page = ref(1);
  const query = ref("");
  const loading = ref(false);
  const error = ref("");
  let request = 0;
  let timer: ReturnType<typeof setTimeout> | null = null;
  let controller: AbortController | null = null;

  async function load() {
    const current = target();
    const generation = ++request;
    controller?.abort();
    if (!current.visible || !current.workspaceId) {
      records.value = [];
      totalCount.value = 0;
      loading.value = false;
      return;
    }
    controller = new AbortController();
    loading.value = true;
    error.value = "";
    try {
      const result = await pagePlatformAccounts({
        workspaceId: String(current.workspaceId),
        ...(current.platformKey === "all" ? {} : {
          platformKey: current.platformKey === "wechat-official" ? "wechat_mp" : current.platformKey,
        }),
        query: query.value.trim(),
        page: page.value,
        size: 20,
      }, controller.signal);
      if (generation !== request) return;
      if (!result.records.length && result.totalCount > 0 && page.value > 1) {
        page.value -= 1;
        void load();
        return;
      }
      records.value = result.records;
      totalCount.value = result.totalCount;
    } catch (cause) {
      if (generation === request && !controller?.signal.aborted) {
        error.value = cause instanceof Error ? cause.message : "账号列表加载失败";
      }
    } finally {
      if (generation === request) loading.value = false;
    }
  }

  const targetKey = computed(() => {
    const current = target();
    return [current.workspaceId, current.platformKey, current.visible, current.revision].join(":");
  });
  watch(targetKey, () => { page.value = 1; void load(); }, { immediate: true });
  watch(query, () => {
    if (timer) clearTimeout(timer);
    timer = setTimeout(() => { page.value = 1; void load(); }, 300);
  });
  function goTo(nextPage: number) { page.value = nextPage; void load(); }
  onScopeDispose(() => { request += 1; controller?.abort(); if (timer) clearTimeout(timer); });
  return { records, totalCount, page, query, loading, error, goTo };
}
