import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';

import {
  getAdminChannel,
  getAdminChannelItem,
  type AdminChannel,
  type AdminChannelItem,
} from '../../api';

export function useAdminChannelItemDetailRuntime() {
  const route = useRoute();
  const router = useRouter();
  const channelId = computed(() => String(route.params['channelId'] || ''));
  const itemId = computed(() => String(route.params['itemId'] || ''));
  const channel = ref<AdminChannel | null>(null);
  const item = ref<AdminChannelItem | null>(null);
  const loading = ref(true);
  const error = ref('');
  const originalUrl = computed(
    () =>
      [item.value?.canonicalUrl, item.value?.sourceUrl].find(
        (url) => url && /^https?:\/\//i.test(url) && !url.includes('[redacted'),
      ) || '',
  );
  let requestId = 0;

  async function load() {
    const currentRequest = ++requestId;
    loading.value = true;
    error.value = '';
    try {
      const [channelResult, itemResult] = await Promise.all([
        getAdminChannel(channelId.value),
        getAdminChannelItem(channelId.value, itemId.value),
      ]);
      if (currentRequest !== requestId) return;
      channel.value = channelResult;
      item.value = itemResult;
    } catch (reason) {
      if (currentRequest !== requestId) return;
      error.value =
        reason instanceof Error ? reason.message : '渠道内容详情加载失败';
    } finally {
      if (currentRequest === requestId) loading.value = false;
    }
  }

  function back() {
    const recordId = String(route.query.recordId || '');
    void router.push({
      path: recordId
        ? `/admin/inspiration/news/runs/${encodeURIComponent(recordId)}`
        : `/admin/inspiration/news/channels/${encodeURIComponent(channelId.value)}`,
      query: route.query,
    });
  }

  function openOriginal() {
    if (originalUrl.value)
      window.open(originalUrl.value, '_blank', 'noopener,noreferrer');
  }

  watch(
    () => [channelId.value, itemId.value],
    () => {
      channel.value = null;
      item.value = null;
      void load();
    },
  );
  onMounted(load);
  onBeforeUnmount(() => {
    requestId++;
  });

  return {
    channelId,
    itemId,
    channel,
    item,
    loading,
    error,
    originalUrl,
    load,
    back,
    openOriginal,
  };
}
