import type { Ref } from 'vue';
import type { SocialPlatform } from '#/features/account';
import type {
  PublishAdapterCatalog,
  PublishAdapterPlatform,
} from '../api/publish-adapter-admin.api';

import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue';

import {
  getPublishAdapterPlatformDeclaration,
  listPublishAdapterDeclarations,
} from '../api/publish-adapter-admin.api';
import { listSocialPlatforms } from '#/features/account/api/social-platform.api';

const PAGE_SIZE = 20;

function errorText(error: unknown) {
  return error instanceof Error ? error.message : '适配器声明读取失败，请刷新重试。';
}

/**
 * 管理端适配器目录运行时。
 *
 * 这里只消费 publish 的代码注册表，不把代码声明转换成平台健康状态，
 * 也不允许后台通过页面安装、激活或执行适配器。
 */
export function usePublishAdapterAdminRuntime(
  platforms: Ref<SocialPlatform[]>,
  initialPlatformKey = '',
) {
  const records = ref<PublishAdapterCatalog['records']>([]);
  const nextCursor = ref<null | string>(null);
  const selectedAdapterKey = ref('');
  const selectedPlatformKey = ref(initialPlatformKey);
  const detail = ref<PublishAdapterPlatform | null>(null);
  const loading = ref(false);
  const loadingMore = ref(false);
  const detailLoading = ref(false);
  const error = ref('');
  const detailError = ref('');
  let catalogRequest = 0;
  let detailRequest = 0;

  const directoryPlatforms = ref<SocialPlatform[]>([]);
  let platformOptionRequest = 0;

  const platformOptions = computed(() => {
    const byKey = new Map<string, SocialPlatform>();
    [...platforms.value, ...directoryPlatforms.value].forEach((platform) =>
      byKey.set(platform.platformKey, platform),
    );
    return [...byKey.values()].map((platform) => ({
      label: `${platform.name} (${platform.platformKey})`,
      value: platform.platformKey,
    }));
  });

  async function loadPlatformOptions(search = '') {
    const current = ++platformOptionRequest;
    try {
      const result = await listSocialPlatforms({
        page: 1,
        pageSize: 100,
        query: search.trim() || undefined,
      });
      if (current !== platformOptionRequest) return;
      directoryPlatforms.value = result.records;
    } catch {
      // 当前目录页仍可查看适配器；搜索失败不清空已有选项。
    }
  }

  async function load(reset = true) {
    const current = ++catalogRequest;
    if (reset) {
      loading.value = true;
      records.value = [];
      nextCursor.value = null;
      selectedAdapterKey.value = '';
      detail.value = null;
    } else {
      loadingMore.value = true;
    }
    error.value = '';
    try {
      const result = await listPublishAdapterDeclarations(
        reset ? undefined : nextCursor.value ?? undefined,
        PAGE_SIZE,
      );
      if (current !== catalogRequest) return;
      records.value = reset
        ? result.records
        : [
            ...records.value,
            ...result.records.filter(
              (item) =>
                !records.value.some(
                  (existing) => existing.adapterKey === item.adapterKey,
                ),
            ),
          ];
      nextCursor.value = result.nextCursor;
      if (!selectedAdapterKey.value && records.value[0]) {
        selectedAdapterKey.value = records.value[0].adapterKey;
      }
      if (!selectedPlatformKey.value && platformOptions.value[0]) {
        selectedPlatformKey.value = platformOptions.value[0].value;
      }
    } catch (cause) {
      if (current === catalogRequest) error.value = errorText(cause);
    } finally {
      if (current === catalogRequest) {
        loading.value = false;
        loadingMore.value = false;
      }
    }
  }

  async function loadDetail() {
    const adapterKey = selectedAdapterKey.value;
    const platformKey = selectedPlatformKey.value;
    if (!adapterKey || !platformKey) {
      detail.value = null;
      detailError.value = '';
      return;
    }
    const current = ++detailRequest;
    detailLoading.value = true;
    detailError.value = '';
    detail.value = null;
    try {
      const result = await getPublishAdapterPlatformDeclaration(
        adapterKey,
        platformKey,
      );
      if (current !== detailRequest) return;
      detail.value = result;
    } catch (cause) {
      if (current === detailRequest) detailError.value = errorText(cause);
    } finally {
      if (current === detailRequest) detailLoading.value = false;
    }
  }

  watch([selectedAdapterKey, selectedPlatformKey], () => {
    void loadDetail();
  });

  watch(
    () => platforms.value.map((platform) => platform.platformKey).join(','),
    () => {
      if (
        selectedPlatformKey.value &&
        !platformOptions.value.some(
          (option) => option.value === selectedPlatformKey.value,
        )
      ) {
        selectedPlatformKey.value = platformOptions.value[0]?.value || '';
      }
    },
  );

  onMounted(() => {
    void load();
    void loadPlatformOptions();
  });

  onBeforeUnmount(() => {
    catalogRequest++;
    detailRequest++;
  });

  return {
    records,
    nextCursor,
    selectedAdapterKey,
    selectedPlatformKey,
    platformOptions,
    detail,
    loading,
    loadingMore,
    detailLoading,
    error,
    detailError,
    load,
    loadPlatformOptions,
    loadDetail,
  };
}
