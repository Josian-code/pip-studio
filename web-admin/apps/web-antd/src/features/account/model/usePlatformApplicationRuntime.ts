import type {
  PlatformApplication,
  PlatformApplicationHealth,
  PlatformApplicationSavePayload,
  SocialPlatform,
} from '../api/social-platform.api';

import { computed, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue';

import {
  listPlatformApplicationHealth,
  listPlatformApplications,
  listSocialPlatforms,
  probePlatformApplicationHealth,
  savePlatformApplication,
} from '../api/social-platform.api';

const PAGE_SIZE = 20;

function emptyForm(platformKey = ''): PlatformApplicationSavePayload {
  return {
    applicationId: null,
    platformKey,
    applicationKey: '',
    applicationName: '',
    credentialRef: null,
    authType: 'oauth2',
    scopesJson: '[]',
    callbackPolicy: null,
    tokenRefreshPolicy: null,
    revokePolicy: null,
    externalIdentityMappingJson: null,
    appVersion: null,
    status: 'disabled',
    disabledReason: null,
    expectedVersion: null,
    reason: '',
  };
}

function errorText(error: unknown) {
  return error instanceof Error ? error.message : '平台应用操作失败，请刷新重试。';
}

/** 平台接入应用管理运行时；页面只编辑受控引用，不接触密钥正文。 */
export function usePlatformApplicationRuntime(
  platforms: { value: SocialPlatform[] },
  initialPlatformKey = '',
) {
  const platformKey = ref(initialPlatformKey);
  const query = ref('');
  const page = ref(1);
  const total = ref(0);
  const records = ref<PlatformApplication[]>([]);
  const healthRecords = ref<PlatformApplicationHealth[]>([]);
  const loading = ref(false);
  const saving = ref(false);
  const probingId = ref('');
  const error = ref('');
  const editorOpen = ref(false);
  const editorError = ref('');
  const form = reactive<PlatformApplicationSavePayload>(emptyForm());
  let requestNo = 0;
  let saveNo = 0;

  const directoryPlatforms = ref<SocialPlatform[]>([]);
  let platformOptionRequest = 0;

  const platformOptions = computed(() => {
    const byKey = new Map<string, SocialPlatform>();
    [...platforms.value, ...directoryPlatforms.value].forEach((item) =>
      byKey.set(item.platformKey, item),
    );
    return [...byKey.values()].map((item) => ({
      label: `${item.name} (${item.platformKey})`,
      value: item.platformKey,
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
      // 当前目录页仍可用于编辑；搜索失败不覆盖已有选项。
    }
  }

  function resetForm(nextPlatformKey = platformKey.value) {
    Object.assign(form, emptyForm(nextPlatformKey));
  }

  function openCreate() {
    editorError.value = '';
    resetForm(platformKey.value);
    editorOpen.value = true;
  }

  function openEdit(row: PlatformApplication) {
    editorError.value = '';
    Object.assign(form, {
      applicationId: row.id,
      platformKey: row.platformKey,
      applicationKey: row.applicationKey,
      applicationName: row.applicationName,
      credentialRef: row.credentialRef,
      authType: row.authType,
      scopesJson: row.scopesJson,
      callbackPolicy: row.callbackPolicy,
      tokenRefreshPolicy: row.tokenRefreshPolicy,
      revokePolicy: row.revokePolicy,
      externalIdentityMappingJson: row.externalIdentityMappingJson,
      appVersion: row.appVersion,
      status: row.status,
      disabledReason: row.disabledReason,
      expectedVersion: row.version,
      reason: '',
    });
    editorOpen.value = true;
  }

  async function load(nextPage = page.value) {
    const current = ++requestNo;
    loading.value = true;
    error.value = '';
    try {
      const queryParams = {
        page: nextPage,
        pageSize: PAGE_SIZE,
        platformKey: platformKey.value || undefined,
        query: query.value.trim() || undefined,
      };
      const [result, health] = await Promise.all([
        listPlatformApplications(queryParams),
        listPlatformApplicationHealth(queryParams),
      ]);
      if (current !== requestNo) return;
      records.value = result.records;
      healthRecords.value = health.records;
      total.value = result.totalCount;
      page.value = nextPage;
    } catch (cause) {
      if (current === requestNo) error.value = errorText(cause);
    } finally {
      if (current === requestNo) loading.value = false;
    }
  }

  async function submit() {
    const current = ++saveNo;
    saving.value = true;
    editorError.value = '';
    try {
      await savePlatformApplication(form);
      editorOpen.value = false;
      await load(1);
    } catch (cause) {
      if (current === saveNo) editorError.value = errorText(cause);
    } finally {
      if (current === saveNo) saving.value = false;
    }
  }

  async function probe(applicationId: string) {
    if (!applicationId || probingId.value) return;
    probingId.value = applicationId;
    error.value = '';
    try {
      const result = await probePlatformApplicationHealth(applicationId);
      const index = healthRecords.value.findIndex((item) => item.id === applicationId);
      if (index >= 0) {
        healthRecords.value[index] = result;
      } else {
        healthRecords.value = [...healthRecords.value, result];
      }
      // 探测会影响平台目录的运行状态和有效能力聚合，必须读回同一页目录与应用诊断。
      await load(page.value);
    } catch (cause) {
      error.value = errorText(cause);
    } finally {
      if (probingId.value === applicationId) probingId.value = '';
    }
  }

  watch(platformKey, () => void load(1));
  onMounted(() => {
    void loadPlatformOptions();
    if (!platformKey.value && platformOptions.value[0]) {
      platformKey.value = platformOptions.value[0].value;
    } else {
      void load(1);
    }
  });
  onBeforeUnmount(() => {
    requestNo++;
    saveNo++;
  });

  return {
    platformKey,
    platformOptions,
    query,
    page,
    total,
    records,
    healthRecords,
    loading,
    saving,
    probingId,
    error,
    editorOpen,
    editorError,
    form,
    loadPlatformOptions,
    openCreate,
    openEdit,
    load,
    probe,
    submit,
  };
}
