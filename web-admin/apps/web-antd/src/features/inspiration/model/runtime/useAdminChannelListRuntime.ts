import { ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import type {
  AdminChangePreview,
  AdminChannel,
  AdminChannelCreatePayload,
  AdminChannelUpdatePayload,
} from '../../api';
import {
  createAdminChannel,
  listAdminChannels,
  previewAdminChannelChange,
  updateAdminChannel,
} from '../../api';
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
  const previewOpen = ref(false);
  const previewLoading = ref(false);
  const previewError = ref('');
  const preview = ref<AdminChangePreview | null>(null);
  const pendingPayload = ref<AdminChannelUpdatePayload | null>(null);
  const keyword = ref(String(route.query['keyword'] || ''));
  const platformKey = ref(String(route.query['platformKey'] || ''));
  const status = ref(String(route.query['status'] || ''));
  const collectMode = ref(String(route.query['collectMode'] || ''));
  const capabilityFilter = ref(String(route.query['capability'] || ''));
  const sourceScope = ref(String(route.query['sourceScope'] || ''));
  const entryType = ref(String(route.query['entryType'] || ''));
  const inspirationType = ref(String(route.query['inspirationType'] || ''));
  const catalogVisibility = ref(String(route.query['catalogVisibility'] || ''));
  const followable = ref(String(route.query['followable'] || ''));
  const configStatus = ref(String(route.query['configStatus'] || ''));
  const complianceStatus = ref(String(route.query['complianceStatus'] || ''));
  const manualRequired = ref(String(route.query['manualRequired'] || ''));
  const issueStatus = ref(String(route.query['issueStatus'] || ''));
  const limit = ref(Number(route.query['limit'] || 30));
  const offset = ref(Number(route.query['offset'] || 0));
  let requestId = 0;

  const statusOptions = [
    { label: '全部生命周期', value: '' },
    { label: '候选', value: 'candidate' },
    { label: '正常', value: 'active' },
    { label: '已暂停', value: 'paused' },
    { label: '受限', value: 'restricted' },
    { label: '已停用', value: 'disabled' },
  ];
  const modeOptions = [
    { label: '全部采集模式', value: '' },
    { label: 'RSS', value: 'rss' },
    { label: 'JSON', value: 'json' },
    { label: 'HTML', value: 'html' },
    { label: 'Adapter', value: 'adapter' },
  ];
  const capabilityOptions = [
    { label: '全部能力', value: '' },
    { label: '仅热榜', value: 'hotlist' },
    { label: '仅订阅', value: 'subscription' },
    { label: '双能力', value: 'dual' },
  ];
  const sourceScopeOptions = [
    { label: '全部来源作用域', value: '' },
    { label: 'System', value: 'system' },
    { label: 'Workspace', value: 'workspace' },
    { label: '用户来源', value: 'user' },
  ];
  const entryTypeOptions = [
    { label: '全部入口类型', value: '' },
    { label: '可执行渠道', value: 'executable_channel' },
    { label: 'RSS 路由模板', value: 'route_template' },
    { label: 'Bridge 模板', value: 'bridge_template' },
    { label: '账号模板', value: 'account_template' },
  ];
  const inspirationTypeOptions = [
    { label: '全部灵感类型', value: '' },
    { label: '文章', value: 'article' },
    { label: '社交媒体', value: 'social' },
    { label: '图片', value: 'image' },
    { label: '音频', value: 'audio' },
    { label: '视频', value: 'video' },
  ];
  const catalogVisibilityOptions = [
    { label: '全部目录状态', value: '' },
    { label: '任一目录可见', value: 'visible' },
    { label: '两个目录隐藏', value: 'hidden' },
    { label: '热榜目录可见', value: 'hotlist_visible' },
    { label: '订阅目录可见', value: 'subscription_visible' },
  ];
  const yesNoOptions = [
    { label: '不筛选', value: '' },
    { label: '是', value: 'true' },
    { label: '否', value: 'false' },
  ];
  const configStatusOptions = [
    { label: '全部配置状态', value: '' },
    { label: '就绪', value: 'ready' },
    { label: '未完成', value: 'incomplete' },
    { label: '无效', value: 'invalid' },
  ];
  const complianceStatusOptions = [
    { label: '全部合规状态', value: '' },
    { label: '允许', value: 'allowed' },
    { label: '审核中', value: 'review' },
    { label: '阻断', value: 'blocked' },
  ];
  const issueStatusOptions = [
    { label: '全部异常状态', value: '' },
    { label: '存在异常', value: 'abnormal' },
    { label: '无异常', value: 'normal' },
  ];

  function updateUrl(nextOffset = 0) {
    void router.replace({
      query: {
        ...(keyword.value ? { keyword: keyword.value } : {}),
        ...(platformKey.value ? { platformKey: platformKey.value } : {}),
        ...(status.value ? { status: status.value } : {}),
        ...(collectMode.value ? { collectMode: collectMode.value } : {}),
        ...(capabilityFilter.value
          ? { capability: capabilityFilter.value }
          : {}),
        ...(sourceScope.value ? { sourceScope: sourceScope.value } : {}),
        ...(entryType.value ? { entryType: entryType.value } : {}),
        ...(inspirationType.value
          ? { inspirationType: inspirationType.value }
          : {}),
        ...(catalogVisibility.value
          ? { catalogVisibility: catalogVisibility.value }
          : {}),
        ...(followable.value ? { followable: followable.value } : {}),
        ...(configStatus.value ? { configStatus: configStatus.value } : {}),
        ...(complianceStatus.value
          ? { complianceStatus: complianceStatus.value }
          : {}),
        ...(manualRequired.value
          ? { manualRequired: manualRequired.value }
          : {}),
        ...(issueStatus.value ? { issueStatus: issueStatus.value } : {}),
        limit: String(limit.value),
        ...(nextOffset ? { offset: String(nextOffset) } : {}),
      },
    });
  }

  async function load() {
    const currentRequestId = ++requestId;
    loading.value = true;
    error.value = '';
    try {
      const page = await listAdminChannels({
        platformKey: platformKey.value.trim(),
        keyword: keyword.value.trim(),
        status: status.value,
        collectMode: collectMode.value,
        capability: capabilityFilter.value,
        sourceScope: sourceScope.value,
        entryType: entryType.value,
        inspirationType: inspirationType.value,
        catalogVisibility: catalogVisibility.value,
        followable: followable.value,
        configStatus: configStatus.value,
        complianceStatus: complianceStatus.value,
        manualRequired: manualRequired.value,
        issueStatus: issueStatus.value,
        limit: limit.value,
        offset: offset.value,
      });
      if (currentRequestId !== requestId) return;
      rows.value = page.records || [];
      total.value = page.totalCount || 0;
    } catch (reason) {
      if (currentRequestId !== requestId) return;
      error.value =
        reason instanceof Error ? reason.message : '渠道列表加载失败';
    } finally {
      if (currentRequestId === requestId) loading.value = false;
    }
  }
  function openChannel(channel: AdminChannel) {
    void router.push({
      path: `/admin/inspiration/news/channels/${channel.channelId}`,
      query: route.query,
    });
  }
  function capability(channel: AdminChannel) {
    if (channel.hotlistEnabled && channel.subscriptionEnabled) return '双能力';
    if (channel.hotlistEnabled) return '仅热榜';
    if (channel.subscriptionEnabled) return '仅订阅';
    return '未启用';
  }

  function canEdit(channel: AdminChannel) {
    return channel.sourceScope === 'system';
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

  async function submitChannel(
    payload: AdminChannelCreatePayload | AdminChannelUpdatePayload,
  ) {
    editorError.value = '';
    editorLoading.value = true;
    try {
      if (!editorChannel.value) {
        await createAdminChannel(payload as AdminChannelCreatePayload);
        editorOpen.value = false;
        return;
      }
      const updatePayload = payload as AdminChannelUpdatePayload;
      pendingPayload.value = updatePayload;
      previewError.value = '';
      previewOpen.value = true;
      previewLoading.value = true;
      preview.value = await previewAdminChannelChange(updatePayload);
    } catch (reason) {
      const message = reason instanceof Error ? reason.message : '渠道操作失败';
      if (previewOpen.value) previewError.value = message;
      else editorError.value = message;
    } finally {
      editorLoading.value = false;
      previewLoading.value = false;
    }
  }

  function cancelPreview() {
    if (previewLoading.value) return;
    previewOpen.value = false;
    preview.value = null;
    pendingPayload.value = null;
  }

  async function confirmPreview() {
    if (!preview.value || !pendingPayload.value) return;
    previewLoading.value = true;
    previewError.value = '';
    try {
      await updateAdminChannel({
        ...pendingPayload.value,
        previewToken: preview.value.previewToken,
      });
      cancelPreview();
      editorOpen.value = false;
    } catch (reason) {
      previewError.value =
        reason instanceof Error ? reason.message : '渠道更新失败';
    } finally {
      previewLoading.value = false;
    }
  }
  watch(
    () => route.query,
    (query) => {
      keyword.value = String(query['keyword'] || '');
      platformKey.value = String(query['platformKey'] || '');
      status.value = String(query['status'] || '');
      collectMode.value = String(query['collectMode'] || '');
      capabilityFilter.value = String(query['capability'] || '');
      sourceScope.value = String(query['sourceScope'] || '');
      entryType.value = String(query['entryType'] || '');
      inspirationType.value = String(query['inspirationType'] || '');
      catalogVisibility.value = String(query['catalogVisibility'] || '');
      followable.value = String(query['followable'] || '');
      configStatus.value = String(query['configStatus'] || '');
      complianceStatus.value = String(query['complianceStatus'] || '');
      manualRequired.value = String(query['manualRequired'] || '');
      issueStatus.value = String(query['issueStatus'] || '');
      limit.value = Number(query['limit'] || 30);
      offset.value = Number(query['offset'] || 0);
    },
  );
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
    previewOpen,
    previewLoading,
    previewError,
    preview,
    pendingPayload,
    keyword,
    platformKey,
    status,
    collectMode,
    capabilityFilter,
    sourceScope,
    entryType,
    inspirationType,
    catalogVisibility,
    followable,
    configStatus,
    complianceStatus,
    manualRequired,
    issueStatus,
    limit,
    offset,
    statusOptions,
    modeOptions,
    capabilityOptions,
    sourceScopeOptions,
    entryTypeOptions,
    inspirationTypeOptions,
    catalogVisibilityOptions,
    yesNoOptions,
    configStatusOptions,
    complianceStatusOptions,
    issueStatusOptions,
    updateUrl,
    load,
    openChannel,
    capability,
    canEdit,
    openCreate,
    openEdit,
    submitChannel,
    cancelPreview,
    confirmPreview,
  };
}
