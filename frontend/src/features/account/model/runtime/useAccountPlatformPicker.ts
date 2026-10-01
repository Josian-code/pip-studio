import { ref, watch } from "vue";
import { pageWorkspacePlatforms } from "../../api";
import type { WorkspacePlatformSummary } from "../../api";

/** 按目录分页选择平台，目录允许建档不等于具备发布能力。 */
export function useAccountPlatformPicker(workspaceId: () => string | number | null | undefined) {
  const records = ref<WorkspacePlatformSummary[]>([]);
  const query = ref("");
  const page = ref(1);
  const totalCount = ref(0);
  const loading = ref(false);
  const error = ref("");
  let revision = 0;

  async function load() {
    const current = workspaceId();
    const active = ++revision;
    if (!current) return;
    loading.value = true;
    error.value = "";
    try {
      const result = await pageWorkspacePlatforms({
        workspaceId: String(current), onlyMine: false, page: page.value, size: 20, query: query.value.trim(),
      });
      if (active !== revision) return;
      records.value = result.records;
      totalCount.value = result.totalCount;
    } catch (cause) {
      if (active === revision) error.value = cause instanceof Error ? cause.message : "读取平台目录失败";
    } finally {
      if (active === revision) loading.value = false;
    }
  }

  function search() { page.value = 1; void load(); }
  function goTo(next: number) { page.value = next; void load(); }
  watch(workspaceId, () => { revision += 1; records.value = []; page.value = 1; totalCount.value = 0; });
  return { records, query, page, totalCount, loading, error, load, search, goTo };
}
