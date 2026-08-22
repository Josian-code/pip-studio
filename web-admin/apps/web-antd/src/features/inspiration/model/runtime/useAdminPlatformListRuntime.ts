import type {
  AdminChangePreview,
  AdminPlatform,
  AdminPlatformCreatePayload,
  AdminPlatformUpdatePayload,
} from '../../api';

import { ref } from 'vue';
import { useRoute, useRouter } from 'vue-router';

import {
  createAdminPlatform,
  listAdminPlatforms,
  previewAdminPlatformChange,
  updateAdminPlatform,
} from '../../api';
import {
  platformLifecycleOptions as lifecycleOptions,
  platformTypeOptions as typeOptions,
  regionOptions as defaultRegionBaseOptions,
} from '../labels';

export interface AdminPlatformListFilters {
  capability?: string;
  catalogVisibility?: string;
  collectMode?: string;
  issueStatus?: string;
  keyword?: string;
  logoStatus?: string;
  platformType?: string;
  defaultRegion?: string;
  sourceScope?: string;
  lifecycleStatus?: string;
}

const DEFAULT_PAGE_SIZE = 10;

export function useAdminPlatformListRuntime() {
  const route = useRoute();
  const router = useRouter();
  const editorOpen = ref(false);
  const editorError = ref('');
  const editorLoading = ref(false);
  const editorPlatform = ref<AdminPlatform | null>(null);
  const previewOpen = ref(false);
  const previewLoading = ref(false);
  const previewError = ref('');
  const preview = ref<AdminChangePreview | null>(null);
  const pendingPayload = ref<AdminPlatformUpdatePayload | null>(null);

  const initialPageSize = Math.max(
    1,
    Number(route.query['limit'] || DEFAULT_PAGE_SIZE),
  );
  const initialPage =
    Math.floor(Number(route.query['offset'] || 0) / initialPageSize) + 1;
  const initialFilters: AdminPlatformListFilters = {
    capability: String(route.query['capability'] || ''),
    catalogVisibility: String(route.query['catalogVisibility'] || ''),
    collectMode: String(route.query['collectMode'] || ''),
    issueStatus: String(route.query['issueStatus'] || ''),
    keyword: String(route.query['keyword'] || ''),
    logoStatus: String(route.query['logoStatus'] || ''),
    platformType: String(route.query['platformType'] || ''),
    defaultRegion: String(route.query['defaultRegion'] || ''),
    sourceScope: String(route.query['sourceScope'] || ''),
    lifecycleStatus: String(route.query['lifecycleStatus'] || ''),
  };

  const lifecycleStatusOptions = [
    { label: '全部生命周期', value: '' },
    ...lifecycleOptions,
  ];
  const defaultRegionOptions = [
    { label: '全部区域', value: '' },
    ...defaultRegionBaseOptions,
  ];
  const channelCollectModeOptions = [
    { label: '全部采集模式', value: '' },
    { label: 'RSS', value: 'rss' },
    { label: 'JSON', value: 'json' },
    { label: 'HTML', value: 'html' },
    { label: 'Adapter', value: 'adapter' },
  ];
  const platformTypeOptions = [
    { label: '全部平台类型', value: '' },
    ...typeOptions,
  ];
  const channelCapabilityOptions = [
    { label: '全部能力', value: '' },
    { label: '仅热榜', value: 'hotlist' },
    { label: '仅订阅', value: 'subscription' },
    { label: '双能力', value: 'dual' },
  ];
  const channelSourceOptions = [
    { label: '全部来源作用域', value: '' },
    { label: 'System', value: 'system' },
    { label: 'Workspace', value: 'workspace' },
    { label: '用户来源', value: 'user' },
  ];
  const catalogVisibilityOptions = [
    { label: '全部目录状态', value: '' },
    { label: '目录可见', value: 'visible' },
    { label: '目录隐藏', value: 'hidden' },
  ];
  const channelIssueOptions = [
    { label: '全部异常状态', value: '' },
    { label: '存在异常', value: 'abnormal' },
    { label: '无异常', value: 'normal' },
  ];
  const logoStatusOptions = [
    { label: '全部 Logo 状态', value: '' },
    { label: '品牌 Logo', value: 'brand_logo' },
    { label: '占位图', value: 'placeholder_logo' },
    { label: '缺少 Logo', value: 'missing_logo' },
    { label: 'Logo 不可用', value: 'unavailable_logo' },
  ];
  function clean(value: unknown) {
    return String(value || '').trim();
  }

  function updateUrl(
    filters: AdminPlatformListFilters,
    pageSize: number,
    offset: number,
  ) {
    void router.replace({
      query: {
        ...(clean(filters.keyword) ? { keyword: clean(filters.keyword) } : {}),
        ...(clean(filters.lifecycleStatus)
          ? { lifecycleStatus: clean(filters.lifecycleStatus) }
          : {}),
        ...(clean(filters.defaultRegion)
          ? { defaultRegion: clean(filters.defaultRegion) }
          : {}),
        ...(clean(filters.collectMode)
          ? { collectMode: clean(filters.collectMode) }
          : {}),
        ...(clean(filters.platformType)
          ? { platformType: clean(filters.platformType) }
          : {}),
        ...(clean(filters.capability)
          ? { capability: clean(filters.capability) }
          : {}),
        ...(clean(filters.sourceScope)
          ? { sourceScope: clean(filters.sourceScope) }
          : {}),
        ...(clean(filters.catalogVisibility)
          ? { catalogVisibility: clean(filters.catalogVisibility) }
          : {}),
        ...(clean(filters.issueStatus)
          ? { issueStatus: clean(filters.issueStatus) }
          : {}),
        ...(clean(filters.logoStatus)
          ? { logoStatus: clean(filters.logoStatus) }
          : {}),
        ...(pageSize === DEFAULT_PAGE_SIZE ? {} : { limit: String(pageSize) }),
        ...(offset ? { offset: String(offset) } : {}),
      },
    });
  }

  async function queryPlatforms(
    currentPage: number,
    pageSize: number,
    filters: AdminPlatformListFilters,
  ) {
    const offset = (Math.max(1, currentPage) - 1) * pageSize;
    updateUrl(filters, pageSize, offset);
    const page = await listAdminPlatforms({
      capability: clean(filters.capability),
      catalogVisibility: clean(filters.catalogVisibility),
      collectMode: clean(filters.collectMode),
      issueStatus: clean(filters.issueStatus),
      keyword: clean(filters.keyword),
      limit: pageSize,
      logoStatus: clean(filters.logoStatus),
      offset,
      platformType: clean(filters.platformType),
      defaultRegion: clean(filters.defaultRegion),
      sourceScope: clean(filters.sourceScope),
      lifecycleStatus: clean(filters.lifecycleStatus),
    });
    return {
      items: page.records || [],
      total: page.totalCount || 0,
    };
  }

  function openPlatform(platform: AdminPlatform) {
    void router.push({
      path: `/admin/inspiration/news/platforms/${encodeURIComponent(platform.platformKey)}`,
      query: route.query,
    });
  }

  function openCreate() {
    editorPlatform.value = null;
    editorError.value = '';
    editorOpen.value = true;
  }

  function openEdit(platform: AdminPlatform) {
    editorPlatform.value = platform;
    editorError.value = '';
    editorOpen.value = true;
  }

  function closeEditor() {
    if (editorLoading.value) return;
    editorOpen.value = false;
  }

  async function submitPlatform(
    payload: AdminPlatformCreatePayload | AdminPlatformUpdatePayload,
  ) {
    editorError.value = '';
    editorLoading.value = true;
    try {
      if (!editorPlatform.value) {
        await createAdminPlatform(payload as AdminPlatformCreatePayload);
        editorOpen.value = false;
        return;
      }
      const updatePayload = payload as AdminPlatformUpdatePayload;
      pendingPayload.value = updatePayload;
      previewError.value = '';
      previewLoading.value = true;
      previewOpen.value = true;
      preview.value = await previewAdminPlatformChange(updatePayload);
    } catch (reason) {
      const message = reason instanceof Error ? reason.message : '平台操作失败';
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
      await updateAdminPlatform({
        ...pendingPayload.value,
        previewToken: preview.value.previewToken,
      });
      cancelPreview();
      editorOpen.value = false;
    } catch (reason) {
      previewError.value =
        reason instanceof Error ? reason.message : '平台更新失败';
    } finally {
      previewLoading.value = false;
    }
  }

  return {
    channelCapabilityOptions,
    channelCollectModeOptions,
    channelIssueOptions,
    channelSourceOptions,
    cancelPreview,
    catalogVisibilityOptions,
    closeEditor,
    confirmPreview,
    editorError,
    editorLoading,
    editorOpen,
    editorPlatform,
    initialFilters,
    initialPage,
    initialPageSize,
    defaultRegionOptions,
    lifecycleStatusOptions,
    logoStatusOptions,
    openCreate,
    openEdit,
    openPlatform,
    pendingPayload,
    platformTypeOptions,
    preview,
    previewError,
    previewLoading,
    previewOpen,
    queryPlatforms,
    submitPlatform,
  };
}
