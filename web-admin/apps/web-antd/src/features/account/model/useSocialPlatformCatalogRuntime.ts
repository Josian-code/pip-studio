import type {
  PlatformConfigImportResult,
  PlatformConfigPreview,
} from '../api/platform-config-package.api';
import type {
  SocialPlatform,
  SocialPlatformScene,
  PlatformCapabilityControlPayload,
  SocialPlatformSavePayload,
  SocialPlatformSceneSavePayload,
  CreationContentType,
  PlatformDeliveryMode,
} from '../api/social-platform.api';

import { computed, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';

import { getCurrentAdminPermissions } from '#/features/admin';

import {
  getPlatformConfigImportResult,
  importPlatformConfigPackage,
  previewPlatformConfigPackage,
} from '../api/platform-config-package.api';
import {
  controlSocialPlatformCapabilities,
  getSocialPlatform,
  listSocialPlatforms,
  listSocialPlatformScenes,
  saveSocialPlatform,
  saveSocialPlatformScene,
} from '../api/social-platform.api';

/** 配置包服务端上限，文件读取前即拒绝超限内容。 */
const MAX_PACKAGE_BYTES = 1024 * 1024;
/** 后台目录物理分页大小。 */
const PAGE_SIZE = 20;

function emptyPlatformForm(): SocialPlatformSavePayload & { reason: string } {
  return {
    platformKey: '',
    name: '',
    status: 'disabled',
    allowAddAccount: false,
    allowPrepare: false,
    allowSubmit: false,
    expectedVersion: null,
    reason: '',
    officialSite: null,
    documentationUrl: null,
    serviceRegion: null,
    description: null,
    logoUrl: null,
    disabledReason: null,
    integrationStrategy: 'recordOnly',
    connectionConfig: undefined,
    sortOrder: 0,
  };
}

function emptySceneForm(): SocialPlatformSceneSavePayload {
  return {
    platformKey: '',
    sceneKey: '',
    name: '',
    contentType: 'article',
    presentationSubtype: null,
    deliveryMode: 'serverApi',
    deliveryAction: 'saveDraft',
    expectedVersion: null,
    reason: '',
  };
}

function reasonText(error: unknown) {
  return error instanceof Error ? error.message : '请求未完成，请重新读取。';
}

/** 发布平台目录与配置草稿导入；不处理规则生效、租户账号或平台投递。 */
export function useSocialPlatformCatalogRuntime(options: { detailOnly?: boolean } = {}) {
  const route = useRoute();
  const router = useRouter();
  const permissions = ref<string[]>([]);
  const permissionReady = ref(false);
  const permissionError = ref('');
  const canRead = computed(() =>
    permissions.value.includes('socialPlatform.read'),
  );
  const canEdit = computed(
    () =>
      canRead.value && permissions.value.includes('socialPlatform.config.edit'),
  );
  const canIntegrationEdit = computed(
    () =>
      canRead.value &&
      permissions.value.includes('socialPlatform.integration.edit'),
  );
  const canAccountRead = computed(() =>
    permissions.value.includes('socialPlatform.account.read'),
  );
  const activeTab = ref('catalog');
  const searchText = ref('');
  const statusFilter = ref('');
  const catalogStageFilter = ref<
    '' | 'connectable' | 'deliverable' | 'preparing' | 'recordable'
  >('');
  const contentTypeFilter = ref<'' | CreationContentType>('');
  const deliveryModeFilter = ref<'' | PlatformDeliveryMode>('');
  const verificationStatusFilter = ref<'' | 'unverified' | 'verified'>('');
  const page = ref(1);
  const pageSize = ref(PAGE_SIZE);
  const total = ref(0);
  const records = ref<SocialPlatform[]>([]);
  const selectedPlatform = ref<SocialPlatform | null>(null);
  const scenes = ref<SocialPlatformScene[]>([]);
  const scenePage = ref(1);
  const sceneTotal = ref(0);
  const sceneLoading = ref(false);
  const sceneError = ref('');
  const catalogLoading = ref(false);
  const catalogError = ref('');
  const packageText = ref('');
  const fileLoading = ref(false);
  const preview = ref<PlatformConfigPreview | null>(null);
  const previewLoading = ref(false);
  const previewError = ref('');
  const reason = ref('');
  const acceptMissingDependencies = ref(false);
  const importLoading = ref(false);
  const importError = ref('');
  const importUncertain = ref(false);
  const importResult = ref<PlatformConfigImportResult | null>(null);
  const recoveryLoading = ref(false);
  const platformEditorOpen = ref(false);
  const platformEditorMode = ref<'create' | 'edit'>('create');
  const platformEditorError = ref('');
  const platformEditorLoading = ref(false);
  const platformForm = reactive<SocialPlatformSavePayload & { reason: string }>(emptyPlatformForm());
  const platformFormBaseline = ref('');
  const platformFormDirty = computed(() =>
    platformEditorOpen.value && JSON.stringify(platformForm) !== platformFormBaseline.value);
  const platformEditorLatest = ref<SocialPlatform | null>(null);
  const platformEditorReviewRequired = ref(false);
  const capabilityEditorOpen = ref(false);
  const capabilityEditorError = ref('');
  const capabilityEditorLoading = ref(false);
  const capabilityForm = reactive<PlatformCapabilityControlPayload>({
    platformKey: '',
    expectedVersion: '',
    catalogStage: 'preparing',
    allowAddAccount: false,
    allowPrepare: false,
    allowSubmit: false,
    disabledReason: null,
    reason: '',
  });
  const sceneEditorOpen = ref(false);
  const sceneEditorMode = ref<'create' | 'edit'>('create');
  const sceneEditorError = ref('');
  const sceneEditorLoading = ref(false);
  const sceneForm = reactive<SocialPlatformSceneSavePayload>(emptySceneForm());
  const routeRequestId = computed(() =>
    typeof route.query.configImportRequestId === 'string'
      ? route.query.configImportRequestId
      : '',
  );
  const routePlatformKey = computed(() =>
    typeof route.query.platformKey === 'string'
      ? route.query.platformKey.trim()
      : '',
  );
  const accountPlatformKey = computed(() =>
    selectedPlatform.value?.platformKey || routePlatformKey.value);
  const lockedRequestId = ref(routeRequestId.value);
  const requestId = computed(
    () => lockedRequestId.value || routeRequestId.value,
  );
  const canSubmit = computed(
    () =>
      canEdit.value &&
      permissions.value.includes('socialPlatform.resource.edit') &&
      !importLoading.value &&
      !fileLoading.value &&
      !previewLoading.value &&
      !requestId.value &&
      !!preview.value?.importAllowed &&
      !!reason.value.trim() &&
      reason.value.trim().length <= 500 &&
      (!preview.value.requiresDependencyAcceptance ||
        acceptMissingDependencies.value),
  );
  let epoch = 0;
  let catalogRequest = 0;
  let previewRequest = 0;
  let recoveryRequest = 0;
  let sceneRequest = 0;
  let fileRequest = 0;
  let ownRequestId = '';

  /** 加载当次管理职责；路由可见性不代替服务端授权。 */
  async function initialize() {
    const current = ++epoch;
    permissionError.value = '';
    permissionReady.value = false;
    permissions.value = [];
    records.value = [];
    total.value = 0;
    selectedPlatform.value = null;
    scenes.value = [];
    sceneTotal.value = 0;
    sceneLoading.value = false;
    catalogLoading.value = false;
    try {
      const snapshot = await getCurrentAdminPermissions();
      if (current !== epoch) return;
      permissions.value = snapshot.permissions.map((item) => item.key);
      permissionReady.value = !options.detailOnly;
      if (canRead.value) {
        const requestedTab = route.query.tab === 'governance' ? 'catalog' : route.query.tab;
        const supportedTabs = new Set([
          'accounts',
          'adapters',
          'applications',
          'capability',
          'catalog',
          'governance',
          'import',
          'monitor',
          'user-accounts',
        ]);
        if (typeof requestedTab === 'string' && supportedTabs.has(requestedTab) &&
            (requestedTab !== 'user-accounts' || canAccountRead.value)) {
          activeTab.value = requestedTab;
        }
        const requestedPlatformKey = routePlatformKey.value;
        if (requestedPlatformKey) {
          searchText.value = requestedPlatformKey;
        }
        if (options.detailOnly) {
          const target = String(route.params?.platformKey || '');
          const detail = await getSocialPlatform(target);
          if (current === epoch) selectedPlatform.value = detail;
        } else {
          void loadCatalog(1);
        }
        if (requestId.value) {
          activeTab.value = 'import';
          void recoverImport();
        }
      }
    } catch (error) {
      if (current === epoch) permissionError.value = reasonText(error);
    } finally {
      if (current === epoch) permissionReady.value = true;
    }
  }

  /** 仅请求当前页；查询变化从第一页重新开始。 */
  async function loadCatalog(nextPage = page.value, nextPageSize = pageSize.value) {
    if (options.detailOnly) return;
    if (!canRead.value) return;
    const current = ++catalogRequest;
    const workspace = epoch;
    catalogLoading.value = true;
    catalogError.value = '';
    try {
      const data = await listSocialPlatforms({
        page: nextPage,
        pageSize: nextPageSize,
        query: searchText.value.trim(),
        status: statusFilter.value || undefined,
        catalogStage: catalogStageFilter.value || undefined,
        contentType: contentTypeFilter.value || undefined,
        deliveryMode: deliveryModeFilter.value || undefined,
        verificationStatus: verificationStatusFilter.value || undefined,
      });
      if (current !== catalogRequest || workspace !== epoch) return;
      records.value = data.records;
      total.value = data.totalCount;
      page.value = nextPage;
      pageSize.value = nextPageSize;
      if (selectedPlatform.value) {
        const selected = data.records.find(
          (item) => item.platformKey === selectedPlatform.value?.platformKey,
        );
        if (selected) {
          selectedPlatform.value = selected;
        }
      }
      const requestedPlatformKey = routePlatformKey.value;
      if (requestedPlatformKey && !selectedPlatform.value && nextPage === 1) {
        const requested = data.records.find(
          (item) => item.platformKey === requestedPlatformKey,
        );
        if (requested) await selectPlatform(requested);
      }
    } catch (error) {
      if (current === catalogRequest && workspace === epoch)
        catalogError.value = reasonText(error);
    } finally {
      if (current === catalogRequest && workspace === epoch)
        catalogLoading.value = false;
    }
  }

  /** 平台目标切换后立即清理旧场景，避免模糊搜索命中旧平台时沿用原选择。 */
  function clearSelectedPlatform() {
    sceneRequest++;
    selectedPlatform.value = null;
    scenes.value = [];
    scenePage.value = 1;
    sceneTotal.value = 0;
    sceneError.value = '';
    sceneLoading.value = false;
  }

  /** 仅展开当前平台的实际场景，不把目录开关展开成虚构能力。 */
  async function selectPlatform(platform: SocialPlatform, nextPage = 1) {
    if (!canRead.value) return;
    selectedPlatform.value = platform;
    const current = ++sceneRequest;
    const workspace = epoch;
    scenes.value = [];
    scenePage.value = nextPage;
    sceneTotal.value = 0;
    sceneError.value = '';
    sceneLoading.value = true;
    try {
      const data = await listSocialPlatformScenes({
        platformKey: platform.platformKey,
        page: nextPage,
        pageSize: PAGE_SIZE,
      });
      if (
        current !== sceneRequest ||
        workspace !== epoch ||
        selectedPlatform.value?.platformKey !== platform.platformKey
      )
        return;
      scenes.value = data.records;
      scenePage.value = nextPage;
      sceneTotal.value = data.totalCount;
    } catch (error) {
      if (current === sceneRequest && workspace === epoch)
        sceneError.value = reasonText(error);
    } finally {
      if (current === sceneRequest && workspace === epoch)
        sceneLoading.value = false;
    }
  }

  /** 表格插槽只传稳定键，不能信任宽泛的行对象类型。 */
  function openPlatform(platformKey: string) {
    const platform = records.value.find(
      (item) => item.platformKey === platformKey,
    );
    if (platform) void selectPlatform(platform);
  }

  /** 打开平台资料维护表单；开关必须通过独立能力控制接口修改。 */
  function openPlatformEditor(platform?: SocialPlatform) {
    if (platformEditorLoading.value) return;
    Object.assign(platformForm, emptyPlatformForm());
    platformEditorMode.value = platform ? 'edit' : 'create';
    if (platform) {
      Object.assign(platformForm, {
        platformKey: platform.platformKey,
        name: platform.name,
        status: platform.status,
        allowAddAccount: platform.allowAddAccount,
        allowPrepare: platform.allowPrepare,
        allowSubmit: platform.allowSubmit,
        expectedVersion: platform.version,
        officialSite: platform.officialSite,
        documentationUrl: platform.documentationUrl,
        serviceRegion: platform.serviceRegion,
        description: platform.description,
        logoUrl: platform.logoUrl,
        disabledReason: platform.disabledReason,
        reason: '',
        integrationStrategy: undefined,
        sortOrder: platform.sortOrder ?? 0,
      });
    }
    platformFormBaseline.value = JSON.stringify(platformForm);
    platformEditorLatest.value = null;
    platformEditorReviewRequired.value = false;
    platformEditorError.value = '';
    platformEditorOpen.value = true;
  }

  /** 保存平台资料；不通过资料接口改变平台运行开关。 */
  async function submitPlatformEditor() {
    if (!canEdit.value || platformEditorLoading.value) return;
    if (platformEditorReviewRequired.value) {
      platformEditorError.value = '请核对最新资料与本次修改后，明确采用当前版本。';
      return;
    }
    if (!platformForm.platformKey.trim() || !platformForm.name.trim() ) {
      platformEditorError.value = '平台标识和名称不能为空。';
      return;
    }
    if (!/^[a-z][a-z0-9_]{0,63}$/.test(platformForm.platformKey.trim())) {
      platformEditorError.value = '平台标识需为 1–64 位小写字母、数字或下划线，且以字母开头。';
      return;
    }
    if (!Number.isInteger(platformForm.sortOrder) || (platformForm.sortOrder ?? 0) < 0 ||
        (platformForm.sortOrder ?? 0) > 1000000) {
      platformEditorError.value = '排序需为 0–1000000 的整数。';
      return;
    }
    platformEditorLoading.value = true;
    platformEditorError.value = '';
    try {
      const metadata = { ...platformForm };
      delete metadata.connectionConfig;
      delete metadata.disabledReason;
      const value = await saveSocialPlatform({
        ...metadata,
        platformKey: platformForm.platformKey.trim(),
        name: platformForm.name.trim(),
        reason: platformForm.reason.trim() || undefined,
      });
      platformEditorOpen.value = false;
      await loadCatalog(page.value);
      applySavedPlatform(value);
      if (!options.detailOnly) await selectPlatform(value, 1);
    } catch (error) {
      platformEditorError.value = reasonText(error);
    } finally {
      platformEditorLoading.value = false;
    }
  }

  /** CAS 失败后仅读取最新资料，保留表单，采用新版本须再次确认。 */
  async function reloadPlatformEditor() {
    if (!canRead.value || platformEditorLoading.value || platformEditorMode.value !== 'edit') return;
    const platformKey = platformForm.platformKey;
    platformEditorLoading.value = true;
    platformEditorError.value = '';
    try {
      const value = await getSocialPlatform(platformKey);
      if (value.platformKey !== platformKey || platformForm.platformKey !== platformKey)
        throw new Error('读取回执与平台资料目标不一致。');
      platformEditorLatest.value = value;
      platformEditorReviewRequired.value = true;
    } catch (error) {
      platformEditorError.value = reasonText(error);
    } finally {
      platformEditorLoading.value = false;
    }
  }

  function confirmPlatformEditorLatest() {
    const latest = platformEditorLatest.value;
    if (!latest || platformEditorLoading.value || latest.platformKey !== platformForm.platformKey) return;
    // 此接口要求携带原开关；只更新控制投影与 CAS，保留本区普通资料草稿。
    platformForm.expectedVersion = latest.version;
    platformForm.status = latest.status;
    platformForm.allowAddAccount = latest.allowAddAccount;
    platformForm.allowPrepare = latest.allowPrepare;
    platformForm.allowSubmit = latest.allowSubmit;
    platformEditorReviewRequired.value = false;
  }

  /** 只更新明确平台的本地投影，不把保存返回的未知统计转为零值。 */
  function applySavedPlatform(value: SocialPlatform) {
    const index = records.value.findIndex((item) => item.platformKey === value.platformKey);
    if (index >= 0) records.value[index] = value;
    selectedPlatform.value = value;
  }

  /** 打开平台三个能力开关和目录阶段的独立维护表单。 */
  function openCapabilityEditor(platform: SocialPlatform) {
    const canOpenAccountRecords = platform.status === 'disabled'
      && !platform.allowPrepare && !platform.allowSubmit;
    Object.assign(capabilityForm, {
      platformKey: platform.platformKey,
      expectedVersion: platform.version,
      catalogStage: canOpenAccountRecords ? 'recordable' : platform.catalogStage,
      allowAddAccount: platform.allowAddAccount,
      allowPrepare: platform.allowPrepare,
      allowSubmit: platform.allowSubmit,
      disabledReason: platform.disabledReason,
      reason: '',
    });
    capabilityEditorError.value = '';
    capabilityEditorOpen.value = true;
  }

  /** 保存平台运行能力开关；CAS 冲突只能刷新后重新提交。 */
  async function submitCapabilityEditor() {
    if (!canEdit.value || capabilityEditorLoading.value) return;
    if (!capabilityForm.reason.trim()) {
      capabilityEditorError.value = '变更原因不能为空。';
      return;
    }
    capabilityEditorLoading.value = true;
    capabilityEditorError.value = '';
    try {
      const value = await controlSocialPlatformCapabilities({
        ...capabilityForm,
        reason: capabilityForm.reason.trim(),
      });
      capabilityEditorOpen.value = false;
      await loadCatalog(page.value);
      const current = records.value.find((item) => item.platformKey === value.platformKey);
      if (current) await selectPlatform(current, scenePage.value);
    } catch (error) {
      capabilityEditorError.value = reasonText(error);
    } finally {
      capabilityEditorLoading.value = false;
    }
  }

  /** 打开场景固定身份维护表单；交付组合创建后不可修改。 */
  function openSceneEditor(platform: SocialPlatform, scene?: SocialPlatformScene) {
    Object.assign(sceneForm, emptySceneForm(), { platformKey: platform.platformKey });
    sceneEditorMode.value = scene ? 'edit' : 'create';
    if (scene) {
      Object.assign(sceneForm, {
        platformKey: scene.platformKey,
        sceneKey: scene.sceneKey,
        name: scene.name,
        contentType: scene.contentType,
        presentationSubtype: scene.presentationSubtype,
        deliveryMode: scene.deliveryMode,
        deliveryAction: scene.deliveryAction,
        expectedVersion: scene.version,
        reason: '',
      });
    }
    sceneEditorError.value = '';
    sceneEditorOpen.value = true;
  }

  /** 保存场景固定身份；不激活规则和不开放场景。 */
  async function submitSceneEditor() {
    if (!canEdit.value || sceneEditorLoading.value) return;
    if (!sceneForm.sceneKey.trim() || !sceneForm.name.trim() || !sceneForm.reason.trim()) {
      sceneEditorError.value = '场景标识、名称和变更原因不能为空。';
      return;
    }
    sceneEditorLoading.value = true;
    sceneEditorError.value = '';
    try {
      await saveSocialPlatformScene({
        ...sceneForm,
        sceneKey: sceneForm.sceneKey.trim(),
        name: sceneForm.name.trim(),
        reason: sceneForm.reason.trim(),
      });
      sceneEditorOpen.value = false;
      const platform = records.value.find((item) => item.platformKey === sceneForm.platformKey);
      if (platform) await selectPlatform(platform, 1);
    } catch (error) {
      sceneEditorError.value = reasonText(error);
    } finally {
      sceneEditorLoading.value = false;
    }
  }

  function invalidatePreview() {
    previewRequest++;
    previewLoading.value = false;
    preview.value = null;
    previewError.value = '';
    acceptMissingDependencies.value = false;
  }

  /** 文本变更撤销旧预览，不能将上一份包的预览摘要用于新内容。 */
  function updatePackageText(value: string) {
    if (requestId.value || importLoading.value) return;
    fileRequest++;
    fileLoading.value = false;
    packageText.value = value;
    invalidatePreview();
  }

  /** 文件只作为本次输入读取，不保存到本地或上传原文件。 */
  async function readPackageFile(file: File) {
    if (requestId.value || importLoading.value) return;
    const current = ++fileRequest;
    const workspace = epoch;
    invalidatePreview();
    fileLoading.value = false;
    if (file.size > MAX_PACKAGE_BYTES) {
      previewError.value = '配置包超过 1 MiB。';
      return;
    }
    fileLoading.value = true;
    try {
      const text = await file.text();
      if (current === fileRequest && workspace === epoch)
        packageText.value = text;
    } catch (error) {
      if (current === fileRequest && workspace === epoch)
        previewError.value = reasonText(error);
    } finally {
      if (current === fileRequest && workspace === epoch)
        fileLoading.value = false;
    }
  }

  /** 预览当前原文，返回服务端规范化包和版本摘要。 */
  async function inspectPackage() {
    if (
      !canRead.value ||
      !packageText.value.trim() ||
      fileLoading.value ||
      requestId.value
    )
      return;
    if (new Blob([packageText.value]).size > MAX_PACKAGE_BYTES) {
      invalidatePreview();
      previewError.value = '配置包超过 1 MiB。';
      return;
    }
    const current = ++previewRequest;
    const workspace = epoch;
    preview.value = null;
    previewError.value = '';
    previewLoading.value = true;
    try {
      const value = await previewPlatformConfigPackage(packageText.value);
      if (current !== previewRequest || workspace !== epoch) return;
      preview.value = value;
    } catch (error) {
      if (current === previewRequest && workspace === epoch)
        previewError.value = reasonText(error);
    } finally {
      if (current === previewRequest && workspace === epoch)
        previewLoading.value = false;
    }
  }

  /** 固定原请求键后才提交；连接不确定时只回查该键。 */
  async function submitImport() {
    const inspected = preview.value;
    if (!canSubmit.value || !inspected) return;
    const current = epoch;
    importError.value = '';
    importLoading.value = true;
    const id = crypto.randomUUID();
    const payload = {
      packageJson: inspected.packageJson,
      previewHash: inspected.previewHash,
      requestId: id,
      acceptMissingDependencies: acceptMissingDependencies.value,
      reason: reason.value.trim(),
    };
    ownRequestId = id;
    lockedRequestId.value = id;
    let submitted = false;
    try {
      await router.replace({
        query: { ...route.query, configImportRequestId: id },
      });
      if (current !== epoch || routeRequestId.value !== id) {
        if (current === epoch)
          throw new Error('未能保存原请求键，未提交导入。');
        return;
      }
      submitted = true;
      const result = await importPlatformConfigPackage(payload);
      if (current !== epoch) return;
      if (
        result.requestId !== id ||
        result.packageHash !== inspected.packageHash
      )
        throw new Error('导入回执与原请求不一致，请只读恢复原请求。');
      importResult.value = result;
      importUncertain.value = false;
      await loadCatalog(1);
    } catch (error) {
      if (current === epoch) {
        importError.value = reasonText(error);
        if (!submitted) {
          lockedRequestId.value = '';
          ownRequestId = '';
          importUncertain.value = false;
        } else {
          importUncertain.value = true;
        }
      }
    } finally {
      if (current === epoch) importLoading.value = false;
    }
  }

  /** 未观察到提交不代表原事务未完成；本页不自动换键重试。 */
  async function recoverImport() {
    if (!canRead.value || !requestId.value) return;
    const id = requestId.value;
    const current = ++recoveryRequest;
    const workspace = epoch;
    recoveryLoading.value = true;
    importError.value = '';
    try {
      const lookup = await getPlatformConfigImportResult(id);
      if (
        current !== recoveryRequest ||
        workspace !== epoch ||
        requestId.value !== id
      )
        return;
      if (lookup.requestId !== id)
        throw new Error('回查结果与原请求键不一致。');
      if (lookup.committed && lookup.result.requestId !== id)
        throw new Error('导入回执与原请求键不一致。');
      importResult.value = lookup.committed ? lookup.result : null;
      importUncertain.value = !lookup.committed;
    } catch (error) {
      if (current === recoveryRequest && workspace === epoch) {
        importError.value = reasonText(error);
        importUncertain.value = true;
      }
    } finally {
      if (current === recoveryRequest && workspace === epoch)
        recoveryLoading.value = false;
    }
  }

  /** 仅在原回执已明确成功后允许开始另一份配置包。 */
  async function startAnotherImport() {
    if (!importResult.value || importLoading.value) return;
    await router.replace({
      query: { ...route.query, configImportRequestId: undefined },
    });
    if (routeRequestId.value) return;
    lockedRequestId.value = '';
    ownRequestId = '';
    packageText.value = '';
    preview.value = null;
    reason.value = '';
    acceptMissingDependencies.value = false;
    importResult.value = null;
    importUncertain.value = false;
    importError.value = '';
  }

  watch(routeRequestId, (value) => {
    if (lockedRequestId.value) return;
    lockedRequestId.value = value;
    if (value !== ownRequestId) importResult.value = null;
    if (
      value &&
      value !== ownRequestId &&
      permissionReady.value &&
      canRead.value
    ) {
      importUncertain.value = true;
      activeTab.value = 'import';
      void recoverImport();
    }
  });
  watch(routePlatformKey, (value) => {
    if (!permissionReady.value || !canRead.value) return;
    clearSelectedPlatform();
    searchText.value = value;
    void loadCatalog(1);
  });
  watch(() => route.query.tab, (value) => {
    if (!permissionReady.value || !canRead.value || typeof value !== 'string') return;
    const tab = value === 'governance' ? 'catalog' : value;
    if (['catalog', 'adapters', 'applications', 'accounts', 'capability', 'monitor', 'import'].includes(tab) ||
        (tab === 'user-accounts' && canAccountRead.value))
      activeTab.value = tab;
  });
  onMounted(() => {
    void initialize();
  });
  onBeforeUnmount(() => {
    epoch++;
    catalogRequest++;
    sceneRequest++;
    previewRequest++;
    recoveryRequest++;
    fileRequest++;
  });

  return {
    accountPlatformKey,
    activeTab,
    canEdit,
    canIntegrationEdit,
    canAccountRead,
    canRead,
    canSubmit,
    permissionReady,
    permissionError,
    searchText,
    statusFilter,
    catalogStageFilter,
    contentTypeFilter,
    deliveryModeFilter,
    verificationStatusFilter,
    page,
    pageSize,
    total,
    records,
    selectedPlatform,
    scenes,
    scenePage,
    sceneTotal,
    sceneLoading,
    sceneError,
    catalogLoading,
    catalogError,
    loadCatalog,
    selectPlatform,
    openPlatform,
    packageText,
    fileLoading,
    preview,
    previewLoading,
    previewError,
    reason,
    acceptMissingDependencies,
    importLoading,
    importError,
    importUncertain,
    importResult,
    recoveryLoading,
    requestId,
    platformEditorOpen,
    platformEditorMode,
    platformEditorError,
    platformEditorLoading,
    platformForm,
    platformFormDirty,
    platformEditorLatest,
    platformEditorReviewRequired,
    reloadPlatformEditor,
    confirmPlatformEditorLatest,
    applySavedPlatform,
    clearSelectedPlatform,
    capabilityEditorOpen,
    capabilityEditorError,
    capabilityEditorLoading,
    capabilityForm,
    sceneEditorOpen,
    sceneEditorMode,
    sceneEditorError,
    sceneEditorLoading,
    sceneForm,
    openPlatformEditor,
    submitPlatformEditor,
    openCapabilityEditor,
    submitCapabilityEditor,
    openSceneEditor,
    submitSceneEditor,
    updatePackageText,
    readPackageFile,
    inspectPackage,
    submitImport,
    recoverImport,
    startAnotherImport,
    initialize,
  };
}
