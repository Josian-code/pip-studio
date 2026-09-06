import { computed, ref } from 'vue';
import { useRoute, useRouter } from 'vue-router';

import {
  getAdminHotspot,
  listAdminHotspotSources,
  type AdminHotspot,
  type AdminHotspotSource,
} from '../../api';

export function useAdminHotspotDetailRuntime() {
  const route = useRoute();
  const router = useRouter();
  const hotspotId = computed(() => String(route.params['hotspotId'] || ''));
  const hotspot = ref<AdminHotspot | null>(null);
  const sources = ref<AdminHotspotSource[]>([]);
  const total = ref(0);
  const offset = ref(0);
  const limit = 30;
  const loading = ref(true);
  const error = ref('');
  let requestId = 0;

  async function load() {
    const request = ++requestId;
    loading.value = true;
    error.value = '';
    try {
      const [hotspotResult, sourceResult] = await Promise.all([
        getAdminHotspot(hotspotId.value),
        listAdminHotspotSources(hotspotId.value, {
          limit,
          offset: offset.value,
        }),
      ]);
      if (request !== requestId) return;
      hotspot.value = hotspotResult;
      sources.value = sourceResult.records || [];
      total.value = sourceResult.totalCount || 0;
    } catch (reason) {
      if (request === requestId)
        error.value =
          reason instanceof Error ? reason.message : '热点详情加载失败';
    } finally {
      if (request === requestId) loading.value = false;
    }
  }

  function changePage(nextOffset: number) {
    offset.value = nextOffset;
    void load();
  }

  function openSource(source: AdminHotspotSource) {
    if (source.sourceUrl)
      window.open(source.sourceUrl, '_blank', 'noopener,noreferrer');
  }

  function goBack() {
    const channelId = String(route.query.channelId || '');
    const recordId = String(route.query.recordId || '');
    void router.push(
      recordId
        ? `/admin/inspiration/news/runs/${encodeURIComponent(recordId)}`
        : channelId
          ? `/admin/inspiration/news/channels/${encodeURIComponent(channelId)}`
          : '/admin/inspiration/news/overview',
    );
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
    load,
    changePage,
    openSource,
    goBack,
  };
}
