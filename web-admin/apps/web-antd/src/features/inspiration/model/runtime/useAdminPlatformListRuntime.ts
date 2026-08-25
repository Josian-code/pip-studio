import type {
  AdminPlatform,
  AdminPlatformCreatePayload,
  AdminPlatformUpdatePayload,
} from '../../api';

import { ref } from 'vue';
import { useRoute, useRouter } from 'vue-router';

import {
  createAdminPlatform,
  listAdminPlatforms,
  updateAdminPlatform,
} from '../../api';
import { platformTypeOptions as typeOptions } from '../labels';

export interface AdminPlatformListFilters {
  catalogVisibility?: string;
  healthStatus?: string;
  keyword?: string;
  nsfw?: string;
  platformType?: string;
  accessRegion?: string;
}

const DEFAULT_PAGE_SIZE = 10;

export function useAdminPlatformListRuntime() {
  const route = useRoute();
  const router = useRouter();
  const editorOpen = ref(false);
  const editorError = ref('');
  const editorLoading = ref(false);
  const editorPlatform = ref<AdminPlatform | null>(null);

  const initialPageSize = Math.max(
    1,
    Number(route.query['limit'] || DEFAULT_PAGE_SIZE),
  );
  const initialPage =
    Math.floor(Number(route.query['offset'] || 0) / initialPageSize) + 1;
  const initialFilters: AdminPlatformListFilters = {
    catalogVisibility: String(route.query['catalogVisibility'] || ''),
    healthStatus: String(route.query['healthStatus'] || ''),
    keyword: String(route.query['keyword'] || ''),
    nsfw: String(route.query['nsfw'] || ''),
    platformType: String(route.query['platformType'] || ''),
    accessRegion: String(route.query['accessRegion'] || ''),
  };

  const accessRegionOptions = [
    { label: '全部平台归属', value: '' },
    { label: '国内平台', value: 'domestic' },
    { label: '国外平台', value: 'foreign' },
  ];
  const nsfwOptions = [
    { label: '全部 NSFW 状态', value: '' },
    { label: 'NSFW 平台', value: 'true' },
    { label: '非 NSFW 平台', value: 'false' },
  ];
  const platformTypeOptions = [
    { label: '全部平台类型', value: '' },
    ...typeOptions,
  ];
  const catalogVisibilityOptions = [
    { label: '全部入口状态', value: '' },
    { label: '前台展示', value: 'visible' },
    { label: '前台隐藏', value: 'hidden' },
  ];
  const healthStatusOptions = [
    { label: '全部采集运行', value: '' },
    { label: '正常', value: 'healthy' },
    { label: '需关注', value: 'warning' },
    { label: '严重异常', value: 'blocked' },
    { label: '待采集', value: 'unknown' },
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
        ...(clean(filters.healthStatus)
          ? { healthStatus: clean(filters.healthStatus) }
          : {}),
        ...(clean(filters.keyword) ? { keyword: clean(filters.keyword) } : {}),
        ...(clean(filters.accessRegion)
          ? { accessRegion: clean(filters.accessRegion) }
          : {}),
        ...(clean(filters.platformType)
          ? { platformType: clean(filters.platformType) }
          : {}),
        ...(clean(filters.catalogVisibility)
          ? { catalogVisibility: clean(filters.catalogVisibility) }
          : {}),
        ...(clean(filters.nsfw) ? { nsfw: clean(filters.nsfw) } : {}),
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
      catalogVisibility: clean(filters.catalogVisibility),
      healthStatus: clean(filters.healthStatus),
      keyword: clean(filters.keyword),
      limit: pageSize,
      nsfw: clean(filters.nsfw),
      offset,
      platformType: clean(filters.platformType),
      accessRegion: clean(filters.accessRegion),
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
      } else {
        await updateAdminPlatform(payload as AdminPlatformUpdatePayload);
      }
      editorOpen.value = false;
    } catch (reason) {
      editorError.value = reason instanceof Error ? reason.message : '平台保存失败';
    } finally {
      editorLoading.value = false;
    }
  }

  return {
    catalogVisibilityOptions,
    closeEditor,
    editorError,
    editorLoading,
    editorOpen,
    editorPlatform,
    initialFilters,
    initialPage,
    initialPageSize,
    accessRegionOptions,
    healthStatusOptions,
    nsfwOptions,
    openCreate,
    openEdit,
    openPlatform,
    platformTypeOptions,
    queryPlatforms,
    submitPlatform,
  };
}
