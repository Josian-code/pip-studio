import { computed, ref } from "vue";
import { useRoute, useRouter } from "vue-router";

import type { AppDataTableColumn } from "@/shared/ui";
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

  const columns: AppDataTableColumn[] = [
    { key: "itemTitle", title: "条目", minWidth: 280 },
    { key: "capturedTime", title: "采集时间", width: 160 },
    { key: "hitInRecord", title: "本批次", width: 90 },
    { key: "rankNo", title: "原始排名", width: 90, align: "right" },
    { key: "heatRankNo", title: "热度排名", width: 90, align: "right" },
    { key: "heatScore", title: "热度分", width: 90, align: "right" },
    { key: "observationStatus", title: "状态", width: 110 },
    { key: "action", title: "下钻", width: 80, align: "right" },
  ];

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
    columns,
    load,
    goBack,
    changePage,
    statusColor,
    openHotspot,
  };
}
