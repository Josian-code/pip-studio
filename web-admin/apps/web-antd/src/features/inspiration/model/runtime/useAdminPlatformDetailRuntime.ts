import { computed, onMounted, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import {
  getAdminPlatform,
  listAdminChannels,
  updateAdminPlatform,
  type AdminChannel,
  type AdminPlatform,
  type AdminPlatformCreatePayload,
  type AdminPlatformUpdatePayload,
} from '../../api';

export function useAdminPlatformDetailRuntime() {
  const route = useRoute();
  const router = useRouter();
  const platformKey = computed(() =>
    decodeURIComponent(String(route.params['platformKey'] || '')),
  );
  const platform = ref<AdminPlatform | null>(null);
  const loading = ref(true);
  const error = ref('');
  const editorOpen = ref(false);
  const editorError = ref('');
  const editorLoading = ref(false);
  let requestId = 0;

  function capability(channel: AdminChannel) {
    if (channel.hotlistEnabled && channel.subscriptionEnabled) return '双能力';
    if (channel.hotlistEnabled) return '仅热榜';
    if (channel.subscriptionEnabled) return '仅订阅';
    return '未启用';
  }

  function openChannel(channel: AdminChannel) {
    void router.push({
      path: `/admin/inspiration/news/channels/${channel.channelId}`,
      query: route.query,
    });
  }

  function openEdit() {
    editorError.value = '';
    editorOpen.value = true;
  }

  async function submitPlatform(
    payload: AdminPlatformCreatePayload | AdminPlatformUpdatePayload,
  ) {
    editorError.value = '';
    editorLoading.value = true;
    try {
      platform.value = await updateAdminPlatform(
        payload as AdminPlatformUpdatePayload,
      );
      editorOpen.value = false;
      await load();
    } catch (reason) {
      editorError.value =
        reason instanceof Error ? reason.message : '平台保存失败';
    } finally {
      editorLoading.value = false;
    }
  }

  async function queryChannels(currentPage: number, pageSize: number) {
    const page = await listAdminChannels({
      platformKey: platformKey.value,
      limit: pageSize,
      offset: (Math.max(1, currentPage) - 1) * pageSize,
    });
    return {
      items: page.records || [],
      total: page.totalCount || 0,
    };
  }

  async function load() {
    const currentRequest = ++requestId;
    const key = platformKey.value;
    loading.value = true;
    error.value = '';
    try {
      const platformResult = await getAdminPlatform(key);
      if (currentRequest !== requestId) return;
      platform.value = platformResult;
    } catch (reason) {
      if (currentRequest !== requestId) return;
      error.value =
        reason instanceof Error ? reason.message : '平台详情加载失败';
    } finally {
      if (currentRequest === requestId) loading.value = false;
    }
  }

  watch(platformKey, () => {
    platform.value = null;
    editorOpen.value = false;
    void load();
  });

  onMounted(load);

  return {
    route,
    router,
    platformKey,
    platform,
    loading,
    error,
    editorOpen,
    editorError,
    editorLoading,
    capability,
    openChannel,
    openEdit,
    submitPlatform,
    queryChannels,
    load,
  };
}
