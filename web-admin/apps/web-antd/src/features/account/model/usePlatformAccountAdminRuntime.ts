import type {
  AdminPlatformAccount,
  AdminPlatformAccountDetail,
  AdminPlatformAccountPageQuery,
} from '../api/platform-account-admin.api';
import type { SocialPlatform } from '../api/social-platform.api';

import { accountProfileDraft } from '../lib/account-preferences-form';

import { computed, onBeforeUnmount, onMounted, reactive, ref } from 'vue';

import { getCurrentAdminPermissions } from '#/features/admin';

import {
  getAdminPlatformAccount,
  listAdminPlatformAccounts,
  saveAdminPlatformAccount,
  uploadAdminAccountAvatar,
} from '../api/platform-account-admin.api';
import { getSocialPlatform, listSocialPlatforms } from '../api/social-platform.api';
import {
  ADMIN_ACCOUNT_PAGE_SIZE,
  ADMIN_ACCOUNT_QUERY_MAX_LENGTH,
} from '../config/platform-account-admin.constant';

function errorText(error: unknown) {
  if (error && typeof error === 'object' && 'message' in error
      && typeof error.message === 'string' && error.message.trim()) {
    return error.message;
  }
  return '账号维护请求未完成，请重试。';
}

/** 跨 Workspace 账号档案维护；只使用独立管理员职责，不复用用户的默认空间。 */
export function usePlatformAccountAdminRuntime(
  initialPlatformKey = '',
  initialWorkspaceId = '',
  options: { detailOnly?: boolean } = {},
) {
  const permissionKeys = ref<string[]>([]);
  const permissionReady = ref(false);
  const permissionError = ref('');
  const canRead = computed(() => permissionKeys.value.includes('socialPlatform.account.read'));
  const canEdit = computed(() =>
    canRead.value && permissionKeys.value.includes('socialPlatform.account.edit'));
  const canReadDirectory = computed(() => permissionKeys.value.includes('socialPlatform.read'));
  const platformKey = ref(initialPlatformKey);
  const workspaceId = ref(initialWorkspaceId);
  const createUserId = ref('');
  const query = ref('');
  const authStatus = ref<string | undefined>();
  const page = ref(1);
  const pageSize = ref(ADMIN_ACCOUNT_PAGE_SIZE);
  const total = ref(0);
  const records = ref<AdminPlatformAccount[]>([]);
  const loading = ref(false);
  const listError = ref('');
  const success = ref('');
  const directoryPlatforms = ref<SocialPlatform[]>([]);
  const selectedPlatform = ref<SocialPlatform | null>(null);
  const platformOptionsLoading = ref(false);
  const platformOptionsError = ref('');
  const detailOpen = ref(false);
  const detailMode = ref<'edit' | 'view'>('view');
  const detailTab = ref('basic');
  const detail = ref<AdminPlatformAccountDetail | null>(null);
  const detailTarget = ref<Pick<AdminPlatformAccount, 'id' | 'workspaceId'> | null>(null);
  const detailLoading = ref(false);
  const detailError = ref('');
  const saving = ref(false);
  const uploading = ref(false);
  const form = reactive({ name: '', authorName: '', avatarUrl: '',
    profile: accountProfileDraft() });
  const formBaseline = ref('');
  const reviewRequired = ref(false);
  const hasUnsavedChanges = computed(() => detailOpen.value && detailMode.value === 'edit' &&
    JSON.stringify(form) !== formBaseline.value);
  let epoch = 0;
  let pageRequest = 0;
  let optionRequest = 0;
  let detailRequest = 0;
  let saveRequest = 0;
  let pageController: AbortController | undefined;
  let optionController: AbortController | undefined;
  let detailController: AbortController | undefined;
  let permissionController: AbortController | undefined;

  const platformOptions = computed(() => {
    const byKey = new Map<string, { label: string; value: string }>();
    if (platformKey.value) byKey.set(platformKey.value, {
      label: selectedPlatform.value?.platformKey === platformKey.value
        ? `${selectedPlatform.value.name} (${platformKey.value})`
        : platformKey.value,
      value: platformKey.value,
    });
    directoryPlatforms.value.forEach((item) => byKey.set(item.platformKey, {
      label: `${item.name} (${item.platformKey})`,
      value: item.platformKey,
    }));
    return [...byKey.values()];
  });

  /** 当前筛选直接提交服务端，不在当前已加载账号页上过滤。 */
  function pageQuery(nextPage: number, size: number): AdminPlatformAccountPageQuery {
    if (!Number.isInteger(nextPage) || nextPage < 1 || !Number.isInteger(size) || size < 1 || size > 100)
      throw new Error('页码需为正整数，每页数量需为 1–100。');
    const nextWorkspace = workspaceId.value.trim();
    const nextUser = createUserId.value.trim();
    const nextPlatform = platformKey.value?.trim() || '';
    const nextQuery = query.value.trim();
    if ((nextWorkspace && !/^[1-9]\d*$/.test(nextWorkspace)) ||
        (nextUser && !/^[1-9]\d*$/.test(nextUser)))
      throw new Error('工作空间和创建用户 ID 需为正整数。');
    if (nextPlatform && !/^[a-z][a-z0-9_]{0,63}$/.test(nextPlatform))
      throw new Error('平台标识需为 1–64 位小写字母、数字或下划线，且以字母开头。');
    if (nextQuery.length > ADMIN_ACCOUNT_QUERY_MAX_LENGTH)
      throw new Error(`搜索关键词最多 ${ADMIN_ACCOUNT_QUERY_MAX_LENGTH} 个字符。`);
    return {
      page: nextPage,
      size,
      workspaceId: nextWorkspace || undefined,
      createUserId: nextUser || undefined,
      platformKey: nextPlatform || undefined,
      query: nextQuery || undefined,
      authStatus: authStatus.value || undefined,
    };
  }

  /** 读取独立管理职责；目录读取权限不会自动授予跨空间账号访问。 */
  async function initialize() {
    if (saving.value || uploading.value) return;
    const current = ++epoch;
    pageRequest++;
    optionRequest++;
    pageController?.abort();
    optionController?.abort();
    closeDetail();
    loading.value = false;
    platformOptionsLoading.value = false;
    directoryPlatforms.value = [];
    selectedPlatform.value = null;
    listError.value = '';
    platformOptionsError.value = '';
    success.value = '';
    permissionController?.abort();
    permissionController = new AbortController();
    permissionReady.value = false;
    permissionError.value = '';
    permissionKeys.value = [];
    records.value = [];
    total.value = 0;
    try {
      const snapshot = await getCurrentAdminPermissions(permissionController.signal);
      if (current !== epoch) return;
      permissionKeys.value = snapshot.permissions.map((item) => item.key);
      if (canRead.value && !options.detailOnly) {
        void loadPage(1);
        if (canReadDirectory.value) void loadPlatformOptions();
      }
    } catch (error) {
      if (current === epoch) permissionError.value = errorText(error);
    } finally {
      if (current === epoch) permissionReady.value = true;
    }
  }

  /** 只读取一页账号，取消并忽略旧筛选/页码的迟到响应。 */
  async function loadPage(nextPage = page.value, size = pageSize.value) {
    if (!canRead.value || options.detailOnly) return;
    const current = ++pageRequest;
    const context = epoch;
    pageController?.abort();
    pageController = new AbortController();
    loading.value = true;
    listError.value = '';
    records.value = [];
    total.value = 0;
    try {
      const result = await listAdminPlatformAccounts(pageQuery(nextPage, size), pageController.signal);
      if (current !== pageRequest || context !== epoch) return;
      records.value = result.records;
      total.value = result.totalCount;
      page.value = nextPage;
      pageSize.value = size;
    } catch (error) {
      if (current === pageRequest && context === epoch) listError.value = errorText(error);
    } finally {
      if (current === pageRequest && context === epoch) loading.value = false;
    }
  }

  /** 平台下拉也检索服务端目录，只保留一页选项及当前所选项。 */
  async function loadPlatformOptions(search = '') {
    if (!canReadDirectory.value) return;
    const current = ++optionRequest;
    const context = epoch;
    optionController?.abort();
    optionController = new AbortController();
    platformOptionsLoading.value = true;
    platformOptionsError.value = '';
    try {
      const result = await listSocialPlatforms({
        page: 1,
        pageSize: ADMIN_ACCOUNT_PAGE_SIZE,
        query: search.trim() || undefined,
      }, optionController.signal);
      if (current !== optionRequest || context !== epoch) return;
      directoryPlatforms.value = result.records;
      const known = result.records.find((item) => item.platformKey === platformKey.value);
      if (known) selectedPlatform.value = known;
      else if (platformKey.value && selectedPlatform.value?.platformKey !== platformKey.value) {
        const selectedKey = platformKey.value;
        const selected = await getSocialPlatform(selectedKey, optionController.signal);
        if (current === optionRequest && context === epoch &&
            selectedKey === platformKey.value) selectedPlatform.value = selected;
      }
    } catch (error) {
      if (current === optionRequest && context === epoch)
        platformOptionsError.value = errorText(error);
    } finally {
      if (current === optionRequest && context === epoch) platformOptionsLoading.value = false;
    }
  }

  /** 编辑前重新读取明确空间下的账号版本，列表对象不作为修改依据。 */
  async function openDetail(
    row: Pick<AdminPlatformAccount, 'id' | 'workspaceId'>,
    mode: 'edit' | 'view' = 'view',
    preserveDraft = false,
  ) {
    if (!canRead.value || (mode === 'edit' && !canEdit.value) || saving.value || uploading.value) return;
    const current = ++detailRequest;
    const context = epoch;
    detailController?.abort();
    detailController = new AbortController();
    const target = { workspaceId: row.workspaceId, accountId: row.id };
    const draft = preserveDraft ? JSON.parse(JSON.stringify(form)) as typeof form : null;
    const previousTab = detailTab.value;
    detailTarget.value = row;
    detailMode.value = mode;
    detailTab.value = preserveDraft || mode === 'edit' && previousTab === 'profile' ? previousTab : 'basic';
    detailOpen.value = true;
    detailLoading.value = true;
    detailError.value = '';
    detail.value = null;
    if (!preserveDraft) {
      Object.assign(form, { name: '', authorName: '', avatarUrl: '', profile: accountProfileDraft() });
      formBaseline.value = JSON.stringify(form);
      reviewRequired.value = false;
    }
    try {
      if (![target.workspaceId, target.accountId].every((id) => /^[1-9]\d{0,18}$/.test(id)))
        throw new Error('账号地址无效，需要明确的工作空间和账号 ID。');
      const result = await getAdminPlatformAccount(target, detailController.signal);
      if (current !== detailRequest || context !== epoch) return;
      if (result.id !== target.accountId || result.workspaceId !== target.workspaceId)
        throw new Error('账号详情与请求目标不一致，请重新读取。');
      detail.value = result;
      const currentValues = {
        name: result.name, authorName: result.authorName || '',
        avatarUrl: result.avatarUrl || '', profile: accountProfileDraft(result.profile),
      };
      formBaseline.value = JSON.stringify(currentValues);
      Object.assign(form, draft || currentValues);
      reviewRequired.value = !!draft;
    } catch (error) {
      if (current === detailRequest && context === epoch) detailError.value = errorText(error);
    } finally {
      if (current === detailRequest && context === epoch) detailLoading.value = false;
    }
  }

  /** 关闭详情即取消迟到响应；保存中由同一操作完成后关闭。 */
  function closeDetail() {
    if (saving.value || uploading.value) return;
    detailRequest++;
    detailController?.abort();
    detailOpen.value = false;
    detailLoading.value = false;
    detail.value = null;
    detailTarget.value = null;
    detailTab.value = 'basic';
    detailError.value = '';
    reviewRequired.value = false;
    form.name = '';
    form.authorName = '';
    form.avatarUrl = '';
    form.profile = accountProfileDraft();
  }

  /** 读取失败或版本冲突后仍沿用原明确目标，不切换到默认工作空间。 */
  async function reloadDetail() {
    if (detailTarget.value) await openDetail(
      detailTarget.value, detailMode.value, hasUnsavedChanges.value);
  }

  function confirmLatestVersion() {
    if (detail.value && !saving.value) reviewRequired.value = false;
  }

  /** 详情页取消编辑后回到当前账号；列表编辑关闭后保留筛选和页码。 */
  function cancelEdit() {
    if (saving.value || uploading.value) return;
    if (options.detailOnly && detailTarget.value) void openDetail(detailTarget.value, 'view');
    else closeDetail();
  }

  /** 保存明确账号的普通资料；归属、身份与授权永远取已读取详情。 */
  async function submit() {
    const target = detail.value;
    if (!canEdit.value || !target || detailMode.value !== 'edit' || saving.value || uploading.value || detailLoading.value) return;
    if (reviewRequired.value) {
      detailError.value = '请先核对最新资料与保留的修改，再确认采用当前版本。';
      return;
    }
    if (!form.name.trim()) {
      detailError.value = '账号名称不能为空。';
      return;
    }
    if (form.name.trim().length > 255 || form.authorName.trim().length > 128) {
      detailError.value = '账号名称和署名分别最多 255 和 128 字符。';
      return;
    }
    const avatarUrl = form.avatarUrl.trim();
    if (avatarUrl.length > 2048) {
      detailError.value = '头像地址最多 2048 字符。';
      return;
    }
    const current = ++saveRequest;
    const context = epoch;
    saving.value = true;
    detailError.value = '';
    success.value = '';
    try {
      const result = await saveAdminPlatformAccount({
        workspaceId: target.workspaceId,
        accountId: target.id,
        expectedVersion: target.version,
        name: form.name.trim(),
        authorName: form.authorName.trim() || null,
        ...(avatarUrl !== (target.avatarUrl || '').trim() ? { avatarUrl } : {}),
        ...(target.profile ? { preferences: {
          expectedIdentityVersion: target.profile.identityVersion,
          expectedProfileVersion: target.profile.profileVersion,
          profile: form.profile,
          preferredContentTypes: null,
        } } : {}),
      });
      if (current !== saveRequest || context !== epoch) return;
      if (result.id !== target.id || result.workspaceId !== target.workspaceId)
        throw new Error('保存回执与账号目标不一致，请读取最新详情。');
      saving.value = false;
      success.value = '账号资料与创作偏好已保存。';
      if (options.detailOnly) {
        detail.value = result;
        detailMode.value = 'view';
        reviewRequired.value = false;
      } else {
        closeDetail();
        await loadPage(page.value);
      }
    } catch (error) {
      if (current === saveRequest && context === epoch) detailError.value = errorText(error);
    } finally {
      if (current === saveRequest && context === epoch) saving.value = false;
    }
  }

  /** 上传过程保留账号目标，迟到回执不得覆盖另一账号或离开后的表单。 */
  async function uploadAvatar(file: File) {
    const target = detail.value;
    if (!canEdit.value || !target || detailMode.value !== 'edit' || uploading.value || saving.value) return;
    if (!['image/png', 'image/jpeg', 'image/gif'].includes(file.type) || file.size > 2 * 1024 * 1024) {
      detailError.value = '头像支持 PNG、JPEG、GIF，文件不超过 2 MiB。';
      return;
    }
    const context = epoch;
    const request = detailRequest;
    uploading.value = true;
    detailError.value = '';
    try {
      const url = await uploadAdminAccountAvatar({ workspaceId: target.workspaceId, accountId: target.id }, file);
      if (context !== epoch || request !== detailRequest) return;
      if (!url) throw new Error('上传未返回可用头像地址，请重试。');
      form.avatarUrl = url;
    } catch (error) {
      if (context === epoch && request === detailRequest) detailError.value = errorText(error);
    } finally {
      if (context === epoch) uploading.value = false;
    }
  }

  onMounted(() => void initialize());
  onBeforeUnmount(() => {
    epoch++;
    pageRequest++;
    optionRequest++;
    detailRequest++;
    saveRequest++;
    pageController?.abort();
    optionController?.abort();
    detailController?.abort();
    permissionController?.abort();
  });

  return {
    permissionReady, permissionError, canRead, canEdit, canReadDirectory,
    platformKey, workspaceId, createUserId, query, authStatus, page, pageSize, total,
    records, loading, listError, success, platformOptions, platformOptionsLoading,
    platformOptionsError, detailOpen, detailMode, detailTab, detail, detailLoading,
    detailError, saving, uploading, uploadAvatar, form, hasUnsavedChanges, reviewRequired, confirmLatestVersion,
    initialize, loadPage, loadPlatformOptions,
    openDetail, closeDetail, cancelEdit, submit,
    reloadDetail,
  };
}
