import type { ComputedRef } from 'vue';
import type { AccountContentDefaults } from '../api/account-content-defaults.types';
import type { CreationContentType, PlatformConnectionConfig, SocialPlatform } from '../api/social-platform.api';

import { computed, onBeforeUnmount, reactive, ref, watch } from 'vue';

import {
  getSocialPlatform,
  saveSocialPlatformConnectionConfig,
  saveSocialPlatformContent,
} from '../api/social-platform.api';
import { copyPlatformConnectionConfig, validatePlatformConnectionConfig } from '../lib/platform-connection-config';
import { initializePlatformContentDefaults } from '../lib/platform-content-defaults';

const connectionSnapshot = (value: SocialPlatform) =>
  JSON.stringify(copyPlatformConnectionConfig(value.connectionConfig));
const contentSnapshot = (value: SocialPlatform) =>
  JSON.stringify({ types: value.declaredContentTypes || [], defaults: initializePlatformContentDefaults(value.declaredContentTypes || [], value.contentDefaults) });
const errorText = (error: unknown) =>
  error instanceof Error ? error.message : '请求未完成，请读取最新配置后核对。';

/** 两个配置区独立提交；平台其他区域更新不会清空正在编辑的普通草稿。 */
export function usePlatformConfigurationRuntime(
  platform: ComputedRef<SocialPlatform | null>,
  canEdit: ComputedRef<boolean>,
  canIntegrationEdit: ComputedRef<boolean>,
  onSaved: (platform: SocialPlatform) => void,
) {
  const connectionConfig = ref<PlatformConnectionConfig>(copyPlatformConnectionConfig());
  const connectionReason = ref('');
  const connectionError = ref('');
  const connectionSuccess = ref('');
  const connectionSaving = ref(false);
  const connectionReviewRequired = ref(false);
  const content = reactive<{ types: CreationContentType[]; defaults: AccountContentDefaults; reason: string }>({
    types: [], defaults: {}, reason: '',
  });
  const contentError = ref('');
  const contentSuccess = ref('');
  const contentSaving = ref(false);
  const contentReviewRequired = ref(false);
  const reloadLoading = ref(false);
  const reloadError = ref('');
  const connectionBase = ref('');
  const contentBase = ref('');
  const connectionVersion = ref('');
  const contentVersion = ref('');
  let targetKey = '';
  let epoch = 0;
  let reloadController: AbortController | undefined;

  const connectionDirty = computed(() =>
    JSON.stringify(connectionConfig.value) !== connectionBase.value || !!connectionReason.value);
  const contentDirty = computed(() =>
    JSON.stringify({ types: content.types, defaults: content.defaults }) !== contentBase.value || !!content.reason);
  const hasUnsavedChanges = computed(() => connectionDirty.value || contentDirty.value);
  const saving = computed(() => connectionSaving.value || contentSaving.value);

  function resetConnection(value: SocialPlatform) {
    connectionConfig.value = copyPlatformConnectionConfig(value.connectionConfig);
    connectionBase.value = connectionSnapshot(value);
    connectionVersion.value = value.version;
    connectionReason.value = '';
    connectionReviewRequired.value = false;
  }
  function resetContent(value: SocialPlatform) {
    content.types = [...(value.declaredContentTypes || [])];
    content.defaults = initializePlatformContentDefaults(content.types, value.contentDefaults);
    contentBase.value = contentSnapshot(value);
    contentVersion.value = value.version;
    content.reason = '';
    contentReviewRequired.value = false;
  }
  watch(platform, (value) => {
    if (!value || value.platformKey !== targetKey) {
      epoch++;
      reloadController?.abort();
      targetKey = value?.platformKey || '';
      connectionError.value = contentError.value = reloadError.value = '';
      connectionSuccess.value = contentSuccess.value = '';
      reloadLoading.value = false;
      connectionSaving.value = contentSaving.value = false;
      if (value) {
        resetConnection(value);
        resetContent(value);
      } else {
        connectionConfig.value = copyPlatformConnectionConfig();
        connectionBase.value = JSON.stringify(connectionConfig.value);
        connectionReason.value = '';
        content.types = [];
        content.defaults = {};
        content.reason = '';
        contentBase.value = JSON.stringify({ types: [], defaults: {} });
      }
      return;
    }
    if (!connectionDirty.value) resetConnection(value);
    else if (connectionSnapshot(value) === connectionBase.value) connectionVersion.value = value.version;
    else connectionReviewRequired.value = true;
    if (!contentDirty.value) resetContent(value);
    else if (contentSnapshot(value) === contentBase.value) contentVersion.value = value.version;
    else contentReviewRequired.value = true;
  }, { immediate: true });

  /** 重新读取只取本地平台配置；未知结果不会被当作成功或零值。 */
  async function reloadLatest() {
    const target = platform.value;
    if (!target || reloadLoading.value || saving.value) return;
    const current = epoch;
    reloadController?.abort();
    reloadController = new AbortController();
    reloadLoading.value = true;
    reloadError.value = '';
    try {
      const value = await getSocialPlatform(target.platformKey, reloadController.signal);
      if (current !== epoch || platform.value?.platformKey !== target.platformKey) return;
      if (value.platformKey !== target.platformKey) throw new Error('读取回执与平台目标不一致。');
      onSaved(value);
    } catch (error) {
      if (current === epoch) reloadError.value = errorText(error);
    } finally {
      if (current === epoch) reloadLoading.value = false;
    }
  }

  /** 已展示服务端最新值与保留草稿后，用户才可采用新版本再次提交。 */
  function confirmLatest(region: 'connection' | 'content') {
    const target = platform.value;
    if (!target || saving.value) return;
    if (region === 'connection') {
      connectionBase.value = connectionSnapshot(target);
      connectionVersion.value = target.version;
      connectionReviewRequired.value = false;
    } else {
      contentBase.value = contentSnapshot(target);
      contentVersion.value = target.version;
      contentReviewRequired.value = false;
    }
  }

  async function saveConnection() {
    const target = platform.value;
    if (!target || !canEdit.value || !canIntegrationEdit.value || saving.value || connectionReviewRequired.value) return;
    connectionError.value = '';
    connectionSuccess.value = '';
    const validation = validatePlatformConnectionConfig(connectionConfig.value);
    if (validation || connectionReason.value.trim().length > 500) {
      connectionError.value = validation || '请填写 1–500 字符的连接定义变更原因。';
      return;
    }
    const current = epoch;
    connectionSaving.value = true;
    try {
      const value = await saveSocialPlatformConnectionConfig({
        platformKey: target.platformKey,
        expectedVersion: connectionVersion.value,
        reason: connectionReason.value.trim() || undefined,
        connectionConfig: copyPlatformConnectionConfig(connectionConfig.value),
      });
      if (current !== epoch) return;
      if (value.platformKey !== target.platformKey) throw new Error('保存回执与平台目标不一致。');
      resetConnection(value);
      onSaved(value);
      connectionSuccess.value = '对接配置已保存，用户添加账号时将使用这些参数和指引。';
    } catch (error) {
      if (current === epoch) connectionError.value = errorText(error);
    } finally {
      if (current === epoch) connectionSaving.value = false;
    }
  }

  async function saveContent() {
    const target = platform.value;
    if (!target || !canEdit.value || saving.value || contentReviewRequired.value) return;
    contentError.value = '';
    contentSuccess.value = '';
    if (content.reason.trim().length > 500) {
      contentError.value = '请填写 1–500 字符的内容配置变更原因。';
      return;
    }
    const current = epoch;
    contentSaving.value = true;
    try {
      const value = await saveSocialPlatformContent({
        platformKey: target.platformKey,
        expectedVersion: contentVersion.value,
        reason: content.reason.trim() || undefined,
        declaredContentTypes: [...content.types],
        contentDefaults: initializePlatformContentDefaults(content.types, content.defaults),
      });
      if (current !== epoch) return;
      if (value.platformKey !== target.platformKey) throw new Error('保存回执与平台目标不一致。');
      resetContent(value);
      onSaved(value);
      contentSuccess.value = '平台登记类型与创作建议已保存。';
    } catch (error) {
      if (current === epoch) contentError.value = errorText(error);
    } finally {
      if (current === epoch) contentSaving.value = false;
    }
  }
  function discardChanges() {
    const target = platform.value;
    if (!target || saving.value) return;
    resetConnection(target);
    resetContent(target);
  }
  onBeforeUnmount(() => {
    epoch++;
    reloadController?.abort();
  });

  return {
    connectionConfig, connectionReason, connectionError, connectionSuccess,
    connectionSaving, connectionReviewRequired, connectionDirty,
    content, contentError, contentSuccess, contentSaving, contentReviewRequired, contentDirty,
    hasUnsavedChanges, saving, reloadLoading, reloadError,
    saveConnection, saveContent, reloadLatest, confirmLatest, discardChanges,
  };
}
