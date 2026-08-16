import { computed, onMounted, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import type {
  AdminBatchAction,
  AdminBatchPreview,
  AdminChangePreview,
  AdminChannel,
  AdminChannelCreatePayload,
  AdminChannelUpdatePayload,
} from '../../api';
import {
  createAdminChannel,
  listAdminChannels,
  previewAdminBatch,
  previewAdminChannelChange,
  submitAdminBatch,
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
  const selectedChannelIds = ref<string[]>([]);
  const selectionMode = ref<'page' | 'filter'>('page');
  const batchOpen = ref(false);
  const batchStage = ref<'form' | 'preview'>('form');
  const batchAction = ref<AdminBatchAction>('set_catalog_visible');
  const batchCatalog = ref<'hotlist' | 'subscription' | 'both'>('both');
  const batchVisible = ref(true);
  const batchFollowable = ref(true);
  const batchPlatformId = ref<number | null>(null);
  const batchHotlistEnabled = ref(true);
  const batchSubscriptionEnabled = ref(true);
  const batchReason = ref('');
  const batchLoading = ref(false);
  const batchError = ref('');
  const batchPreview = ref<AdminBatchPreview | null>(null);
  const batchJobId = ref<number | null>(null);
  const batchNotice = ref('');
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
  const pageSizes = [30, 50, 100].map((value) => ({
    label: `${value} 条/页`,
    value,
  }));
  const hasFilters = computed(() =>
    Boolean(
      keyword.value ||
      platformKey.value ||
      status.value ||
      collectMode.value ||
      capabilityFilter.value ||
      sourceScope.value ||
      entryType.value ||
      inspirationType.value ||
      catalogVisibility.value ||
      followable.value ||
      configStatus.value ||
      complianceStatus.value ||
      manualRequired.value ||
      issueStatus.value,
    ),
  );
  const batchActionOptions = [
    { label: '设置目录展示', value: 'set_catalog_visible' },
    { label: '设置可关注', value: 'set_followable' },
    { label: '暂停采集', value: 'pause_collect' },
    { label: '恢复采集', value: 'resume_collect' },
    { label: '变更所属平台', value: 'change_platform' },
    { label: '变更渠道能力', value: 'change_capability' },
  ] satisfies Array<{ label: string; value: AdminBatchAction }>;
  const catalogOptions = [
    { label: '热榜和订阅目录', value: 'both' },
    { label: '热榜目录', value: 'hotlist' },
    { label: '订阅目录', value: 'subscription' },
  ];
  const selectedRowKeys = computed(() =>
    selectionMode.value === 'filter'
      ? rows.value.map((row) => String(row.channelId))
      : selectedChannelIds.value,
  );
  const selectedCount = computed(() =>
    selectionMode.value === 'filter'
      ? total.value
      : selectedChannelIds.value.length,
  );
  const hasSelection = computed(() => selectedCount.value > 0);
  const batchActionLabel = computed(
    () =>
      batchActionOptions.find((option) => option.value === batchAction.value)
        ?.label || '批量治理',
  );
  const previewEligibleCount = computed(
    () =>
      batchPreview.value?.eligibleCount ??
      Math.max(
        0,
        (batchPreview.value?.matchedCount || 0) -
          (batchPreview.value?.blockedCount || 0),
      ),
  );
  const batchCanSubmit = computed(() =>
    Boolean(
      batchPreview.value &&
      previewEligibleCount.value > 0 &&
      !batchPreview.value.blockingReasonCodes?.length &&
      batchReason.value.trim(),
    ),
  );

  function currentFilter() {
    return {
      ...(platformKey.value ? { platformKey: platformKey.value.trim() } : {}),
      ...(status.value ? { status: status.value } : {}),
      ...(collectMode.value ? { collectMode: collectMode.value } : {}),
      ...(capabilityFilter.value ? { capability: capabilityFilter.value } : {}),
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
      ...(manualRequired.value ? { manualRequired: manualRequired.value } : {}),
      ...(issueStatus.value ? { issueStatus: issueStatus.value } : {}),
      ...(keyword.value ? { keyword: keyword.value.trim() } : {}),
    };
  }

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
  function search() {
    offset.value = 0;
    clearSelection();
    updateUrl();
    void load();
  }
  function changePage(nextOffset: number) {
    offset.value = nextOffset;
    updateUrl(nextOffset);
    void load();
  }
  function changeLimit(value: unknown) {
    limit.value = Number(value) || 30;
    search();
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

  function clearSelection() {
    selectedChannelIds.value = [];
    selectionMode.value = 'page';
  }

  function updateSelectedRows(keys: Array<string | number>) {
    selectionMode.value = 'page';
    selectedChannelIds.value = keys.map((key) => String(key));
  }

  function selectAllFiltered() {
    if (!total.value) return;
    selectionMode.value = 'filter';
    selectedChannelIds.value = [];
  }

  function openBatch() {
    batchStage.value = 'form';
    batchAction.value = 'set_catalog_visible';
    batchCatalog.value = 'both';
    batchVisible.value = true;
    batchFollowable.value = true;
    batchPlatformId.value = null;
    batchHotlistEnabled.value = true;
    batchSubscriptionEnabled.value = true;
    batchReason.value = '';
    batchError.value = '';
    batchPreview.value = null;
    batchJobId.value = null;
    batchOpen.value = true;
  }

  function closeBatch() {
    if (batchLoading.value) return;
    resetBatchDialog();
  }

  function resetBatchDialog() {
    batchOpen.value = false;
    batchPreview.value = null;
    batchError.value = '';
  }

  function batchTargetIds() {
    return selectionMode.value === 'filter'
      ? []
      : selectedChannelIds.value
          .map((id) => Number(id))
          .filter((id) => Number.isInteger(id) && id > 0);
  }

  function batchPayload() {
    return {
      action: batchAction.value,
      filter: currentFilter(),
      channelIds: batchTargetIds(),
      catalog: batchCatalog.value,
      visible: batchVisible.value,
      followable: batchFollowable.value,
      ...(batchPlatformId.value ? { platformId: batchPlatformId.value } : {}),
      hotlistEnabled: batchHotlistEnabled.value,
      subscriptionEnabled: batchSubscriptionEnabled.value,
      reason: batchReason.value.trim(),
    };
  }

  async function previewBatch() {
    batchLoading.value = true;
    batchError.value = '';
    try {
      if (batchAction.value === 'change_platform' && !batchPlatformId.value) {
        throw new Error('请选择目标平台');
      }
      if (
        batchAction.value === 'change_capability' &&
        !batchHotlistEnabled.value &&
        !batchSubscriptionEnabled.value
      ) {
        throw new Error('至少保留一种渠道能力');
      }
      batchPreview.value = await previewAdminBatch(batchPayload());
      batchStage.value = 'preview';
    } catch (reason) {
      batchError.value =
        reason instanceof Error ? reason.message : '批量影响预览失败';
    } finally {
      batchLoading.value = false;
    }
  }

  function newBatchIdempotencyKey() {
    return (
      globalThis.crypto?.randomUUID?.() ||
      `admin-batch-${Date.now()}-${Math.random().toString(36).slice(2)}`
    );
  }

  async function submitBatch() {
    if (!batchPreview.value || !batchCanSubmit.value) return;
    batchLoading.value = true;
    batchError.value = '';
    try {
      const result = await submitAdminBatch({
        previewToken: batchPreview.value.previewToken,
        idempotencyKey: newBatchIdempotencyKey(),
        reason: batchReason.value.trim(),
      });
      batchJobId.value = result.jobId ?? null;
      batchNotice.value = result.alreadyActive
        ? `已有批量任务正在处理：Job ${result.jobId ?? '未知'}`
        : `${batchActionLabel.value}任务已受理：Job ${result.jobId ?? '未知'}`;
      resetBatchDialog();
      clearSelection();
      await load();
    } catch (reason) {
      batchError.value =
        reason instanceof Error ? reason.message : '批量任务提交失败';
    } finally {
      batchLoading.value = false;
    }
  }

  function openBatchJob() {
    if (!batchJobId.value) return;
    void router.push(`/admin/inspiration/news/batches/${batchJobId.value}`);
  }

  function openCreate() {
    editorChannel.value = null;
    editorError.value = '';
    editorOpen.value = true;
  }

  function openEdit(channel: AdminChannel) {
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
        await load();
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
      await load();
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
  onMounted(load);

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
    selectedChannelIds,
    selectionMode,
    batchOpen,
    batchStage,
    batchAction,
    batchCatalog,
    batchVisible,
    batchFollowable,
    batchPlatformId,
    batchHotlistEnabled,
    batchSubscriptionEnabled,
    batchReason,
    batchLoading,
    batchError,
    batchPreview,
    batchJobId,
    batchNotice,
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
    requestId,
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
    pageSizes,
    hasFilters,
    batchActionOptions,
    catalogOptions,
    selectedRowKeys,
    selectedCount,
    hasSelection,
    batchActionLabel,
    previewEligibleCount,
    batchCanSubmit,
    currentFilter,
    updateUrl,
    load,
    search,
    changePage,
    changeLimit,
    openChannel,
    capability,
    clearSelection,
    updateSelectedRows,
    selectAllFiltered,
    openBatch,
    closeBatch,
    batchTargetIds,
    batchPayload,
    previewBatch,
    newBatchIdempotencyKey,
    submitBatch,
    openBatchJob,
    openCreate,
    openEdit,
    submitChannel,
    cancelPreview,
    confirmPreview,
  };
}
