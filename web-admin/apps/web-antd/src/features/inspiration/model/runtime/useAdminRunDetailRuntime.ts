import { computed, ref } from "vue";
import { useRoute, useRouter } from "vue-router";

import {
  getAdminRun,
  getAdminRunEvidence,
  listAdminRunItems,
  type AdminRun,
  type AdminRunEvidence,
  type AdminRunItem,
} from "../../api";

export function useAdminRunDetailRuntime() {
  const route = useRoute();
  const router = useRouter();
  const recordId = computed(() => String(route.params["recordId"] || ""));
  const run = ref<AdminRun | null>(null);
  const evidence = ref<AdminRunEvidence | null>(null);
  const observations = ref<AdminRunItem[]>([]);
  const total = ref(0);
  const offset = ref(0);
  const limit = 30;
  const loading = ref(true);
  const error = ref("");

  async function load() {
    loading.value = true;
    error.value = "";
    try {
      const [runResult, itemResult, evidenceResult] = await Promise.all([
        getAdminRun(recordId.value),
        listAdminRunItems(recordId.value, { limit, offset: offset.value }),
        getAdminRunEvidence(recordId.value),
      ]);
      run.value = runResult;
      observations.value = itemResult.records || [];
      total.value = itemResult.totalCount || 0;
      evidence.value = evidenceResult;
    } catch (reason) {
      error.value = reason instanceof Error ? reason.message : "采集记录详情加载失败";
    } finally {
      loading.value = false;
    }
  }

  function goBack() {
    if (run.value?.channelId) {
      void router.push(`/admin/inspiration/news/channels/${run.value.channelId}`);
      return;
    }
    void router.push("/admin/inspiration/news/overview");
  }

  function changePage(nextOffset: number) {
    offset.value = nextOffset;
    void load();
  }

  function statusColor(status: unknown) {
    const value = String(status || "");
    if (value === "succeeded" || value === "partial_failed") return "green";
    if (value === "failed" || value === "timeout") return "red";
    return "orange";
  }

  function openHotspot(item: AdminRunItem) {
    if (item.hotspotItemId) void router.push(`/admin/inspiration/news/hotspots/${item.hotspotItemId}`);
  }

  return {
    recordId,
    run,
    evidence,
    observations,
    total,
    offset,
    limit,
    loading,
    error,
    load,
    goBack,
    changePage,
    statusColor,
    openHotspot,
  };
}
