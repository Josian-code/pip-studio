import { ref } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import type { AdminChannel, AdminChannelUpdatePayload } from '../../api';
import { listAdminChannels, updateAdminChannel } from '../../api';
import { channelOperationStates } from '../channel-diagnosis';
import { channelCapabilityOptions } from '../channel-presentation';
import { collectModeOptions } from '../labels';

export const channelConditionOptions = channelOperationStates.map(
  ({ label, value }) => ({ label, value }),
);

export function channelConditionQuery(condition: string) {
  if (channelConditionOptions.some(({ value }) => value === condition))
    return { issueStatus: `display_${condition}` };
  return {};
}

export function useAdminChannelListRuntime() {
  const route = useRoute();
  const router = useRouter();
  const rows = ref<AdminChannel[]>([]);
  const total = ref(0);
  const loading = ref(false);
  const error = ref('');
  const editorOpen = ref(false);
  const editorError = ref('');
  const editorLoading = ref(false);
  const editorChannel = ref<AdminChannel | null>(null);
  const keyword = ref(String(route.query.keyword || ''));
  const platformKey = ref(String(route.query.platformKey || ''));
  const collectMode = ref(
    collectModeOptions.some(({ value }) => value === route.query.collectMode)
      ? String(route.query.collectMode)
      : '',
  );
  const capabilityFilter = ref(String(route.query.capability || ''));
  const oldCondition = String(
    route.query.condition ||
      route.query.issueStatus ||
      route.query.status ||
      '',
  );
  const condition = ref(
    channelConditionOptions.some(({ value }) => value === oldCondition)
      ? oldCondition
      : '',
  );
  const limit = ref(
    [10, 20, 30, 50, 100].includes(Number(route.query.limit))
      ? Number(route.query.limit)
      : 10,
  );
  const offset = ref(Math.max(0, Number(route.query.offset) || 0));
  let requestId = 0;
  const capabilityOptions = channelCapabilityOptions;

  function updateUrl() {
    // 只保留可见筛选，旧链接中的隐藏条件不继续影响查询。
    void router.replace({
      query: {
        ...(keyword.value ? { keyword: keyword.value } : {}),
        ...(platformKey.value ? { platformKey: platformKey.value } : {}),
        ...(collectMode.value ? { collectMode: collectMode.value } : {}),
        ...(capabilityFilter.value
          ? { capability: capabilityFilter.value }
          : {}),
        ...(condition.value ? { condition: condition.value } : {}),
        limit: String(limit.value),
        ...(offset.value ? { offset: String(offset.value) } : {}),
      },
    });
  }

  async function load() {
    const request = ++requestId;
    loading.value = true;
    error.value = '';
    try {
      const page = await listAdminChannels({
        keyword: keyword.value.trim(),
        platformKey: platformKey.value,
        ...(collectMode.value ? { collectMode: collectMode.value } : {}),
        capability: capabilityFilter.value,
        ...channelConditionQuery(condition.value),
        limit: limit.value,
        offset: offset.value,
      });
      if (request !== requestId) return;
      rows.value = page.records || [];
      total.value = page.totalCount || 0;
    } catch (reason) {
      if (request !== requestId) return;
      rows.value = [];
      total.value = 0;
      error.value =
        reason instanceof Error ? reason.message : '渠道列表加载失败';
    } finally {
      if (request === requestId) loading.value = false;
    }
  }
  function openChannel(channel: AdminChannel) {
    void router.push({
      path: `/admin/inspiration/news/channels/${channel.channelId}`,
      query: route.query,
    });
  }
  function canEdit(channel: AdminChannel) {
    return ['system', 'workspace'].includes(channel.sourceScope || '');
  }
  function openCreate() {
    editorChannel.value = null;
    editorError.value = '';
    editorOpen.value = true;
  }
  function openEdit(channel: AdminChannel) {
    if (!canEdit(channel)) return;
    editorChannel.value = channel;
    editorError.value = '';
    editorOpen.value = true;
  }
  async function submitChannel(payload: AdminChannelUpdatePayload) {
    editorError.value = '';
    editorLoading.value = true;
    try {
      if (!editorChannel.value) throw new Error('编辑渠道不存在');
      await updateAdminChannel(payload);
      editorOpen.value = false;
    } catch (reason) {
      editorError.value =
        reason instanceof Error ? reason.message : '渠道操作失败';
    } finally {
      editorLoading.value = false;
    }
  }
  return {
    route,
    router,
    rows,
    total,
    loading,
    error,
    editorOpen,
    editorError,
    editorLoading,
    editorChannel,
    keyword,
    platformKey,
    collectMode,
    capabilityFilter,
    condition,
    limit,
    offset,
    capabilityOptions,
    updateUrl,
    load,
    openChannel,
    canEdit,
    openCreate,
    openEdit,
    submitChannel,
  };
}
