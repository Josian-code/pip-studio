import { computed, ref } from "vue";
import { useRoute, useRouter } from "vue-router";

import type { AppDataTableColumn } from "@/shared/ui";
import {
  getAdminHotspot,
  listAdminHotspotSources,
  type AdminHotspot,
  type AdminHotspotSource,
} from "../../api";

export function useAdminHotspotDetailRuntime() {
  const route = useRoute();
  const router = useRouter();
  const hotspotId = computed(() => String(route.params["hotspotId"] || ""));
  const hotspot = ref<AdminHotspot | null>(null);
  const sources = ref<AdminHotspotSource[]>([]);
  const total = ref(0);
  const offset = ref(0);
  const limit = 30;
  const loading = ref(true);
  const error = ref("");

  const columns: AppDataTableColumn[] = [
    { key: "platformName", title: "平台", minWidth: 140 },
    { key: "channelName", title: "渠道", minWidth: 180 },
    { key: "title", title: "来源条目", minWidth: 280 },
    { key: "currentRankNo", title: "原始排名", width: 90, align: "right" },
    { key: "currentRawHeatText", title: "原始热度", width: 120 },
    { key: "heatScore", title: "热度分", width: 90, align: "right" },
    { key: "lastSeenTime", title: "最近看到", width: 160 },
    { key: "sourceUrl", title: "原文", width: 80, align: "right" },
  ];

  async function load() {
    loading.value = true;
    error.value = "";
    try {
      const [hotspotResult, sourceResult] = await Promise.all([
        getAdminHotspot(hotspotId.value),
        listAdminHotspotSources(hotspotId.value, { limit, offset: offset.value }),
      ]);
      hotspot.value = hotspotResult;
      sources.value = sourceResult.records || [];
      total.value = sourceResult.totalCount || 0;
    } catch (reason) {
      error.value = reason instanceof Error ? reason.message : "热点详情加载失败";
    } finally {
      loading.value = false;
    }
  }

  function changePage(nextOffset: number) {
    offset.value = nextOffset;
    void load();
  }

  function openSource(source: AdminHotspotSource) {
    if (source.sourceUrl) window.open(source.sourceUrl, "_blank", "noopener,noreferrer");
  }

  function goBack() {
    void router.push("/admin/inspiration/news/overview");
  }

  return {
    hotspotId,
    hotspot,
    sources,
    total,
    offset,
    limit,
    loading,
    error,
    columns,
    load,
    changePage,
    openSource,
    goBack,
  };
}
