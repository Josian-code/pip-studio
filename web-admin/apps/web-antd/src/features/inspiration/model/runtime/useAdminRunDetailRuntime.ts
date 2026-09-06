import { computed, onBeforeUnmount, ref } from 'vue';
import { useRoute, useRouter } from 'vue-router';

import {
  getAdminRun,
  type AdminRun,
  type AdminRunItem,
} from '../../api';

export function useAdminRunDetailRuntime() {
  const route = useRoute();
  const router = useRouter();
  const recordId = computed(() => String(route.params['recordId'] || ''));
  const run = ref<AdminRun | null>(null);
  const loading = ref(true);
  const error = ref('');
  let requestId = 0;

  async function load() {
    const request = ++requestId;
    loading.value = true;
    error.value = '';
    if (String(run.value?.recordId || '') !== recordId.value) {
      run.value = null;
    }
    try {
      const runResult = await getAdminRun(recordId.value);
      if (request !== requestId) return;
      run.value = runResult;
    } catch (reason) {
      if (request === requestId)
        error.value =
          reason instanceof Error ? reason.message : '采集记录详情加载失败';
    } finally {
      if (request === requestId) loading.value = false;
    }
  }

  function goBack() {
    if (run.value?.channelId) {
      void router.push({
        path: `/admin/inspiration/news/channels/${run.value.channelId}`,
        query: route.query,
      });
      return;
    }
    void router.push('/admin/inspiration/news/overview');
  }

  function statusColor(status: unknown) {
    const value = String(status || '');
    if (value === 'succeeded') return 'green';
    if (value === 'failed' || value === 'timeout') return 'red';
    return 'orange';
  }

  function openHotspot(item: AdminRunItem) {
    if (item.hotspotItemId)
      void router.push({
        path: `/admin/inspiration/news/hotspots/${item.hotspotItemId}`,
        query: { recordId: recordId.value, channelId: run.value?.channelId },
      });
  }

  function openItem(item: AdminRunItem) {
    if (item.channelItemId && run.value?.channelId)
      void router.push({
        path: `/admin/inspiration/news/channels/${run.value.channelId}/items/${item.channelItemId}`,
        query: { ...route.query, recordId: recordId.value },
      });
  }

  onBeforeUnmount(() => {
    requestId++;
  });
  return {
    recordId,
    run,
    loading,
    error,
    load,
    goBack,
    statusColor,
    openHotspot,
    openItem,
  };
}
