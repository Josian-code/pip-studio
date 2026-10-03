import type {
  PlatformProductionApproval,
  PlatformRule,
  PlatformRuleVerification,
  SocialPlatformScene,
} from '../api/social-platform.api';
import type { Ref } from 'vue';

import { computed, onBeforeUnmount, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';

import {
  approvePlatformProduction,
  downloadPlatformEvidenceArtifact,
  getPlatformProductionApprovalByRequest,
} from '../api/social-platform.api';

/** 十进制 ID 和 SHA-256 保持原字符串，防止精度丢失。 */
const ID = /^[1-9][0-9]*$/;
const SHA256 = /^[a-f0-9]{64}$/;
const UUID = /^[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}$/;

/** 正式上线批准与规则指针操作分离；未知请求仅只读恢复。 */
export function usePlatformProductionApprovalRuntime(
  scene: Ref<null | SocialPlatformScene>,
  rule: Ref<null | PlatformRule>,
  verification: Ref<null | PlatformRuleVerification>,
  canRead: Ref<boolean>,
  canApprove: Ref<boolean>,
  adopted: (value: PlatformProductionApproval) => void,
) {
  const route = useRoute();
  const router = useRouter();
  const artifactId = ref('');
  const artifactUploaderId = ref('');
  const artifactHash = ref('');
  const accountCoverageNote = ref('');
  const workerDeploymentNote = ref('');
  const validUntilLocal = ref('');
  const reason = ref('');
  const acknowledged = ref(false);
  const reviewed = ref(false);
  const downloaded = ref(false);
  const loading = ref(false);
  const error = ref('');
  const result = ref<null | PlatformProductionApproval>(null);
  const urls = new Set<string>();
  let epoch = 0;
  const requestId = computed(() => typeof route.query.productionApprovalRequestId === 'string'
    ? route.query.productionApprovalRequestId : '');
  const requestWorkspace = computed(() => typeof route.query.productionApprovalWorkspaceId === 'string'
    ? route.query.productionApprovalWorkspaceId : '');
  const requestScene = computed(() => typeof route.query.productionApprovalSceneKey === 'string'
    ? route.query.productionApprovalSceneKey : '');
  watch(() => [scene.value?.sceneKey, scene.value?.version, rule.value?.ruleBundleId,
    rule.value?.version, verification.value?.id, canRead.value, canApprove.value,
    artifactId.value, artifactHash.value, artifactUploaderId.value], () => {
    epoch++;
    loading.value = false;
    downloaded.value = false;
    reviewed.value = false;
    acknowledged.value = false;
    result.value = null;
    error.value = '';
  });
  onBeforeUnmount(() => {
    epoch++;
    for (const url of urls) URL.revokeObjectURL(url);
    urls.clear();
  });

  const canDownload = computed(() => canRead.value && !!verification.value
    && ID.test(artifactId.value.trim()) && !loading.value);
  const canSubmit = computed(() => {
    const until = new Date(validUntilLocal.value).getTime();
    return canApprove.value && !!scene.value && !!rule.value && !!verification.value
      && !scene.value.platformKey.startsWith('test_')
      && ['canary', 'retired', 'validated'].includes(rule.value.status)
      && verification.value.sceneKey === scene.value.sceneKey
      && verification.value.ruleBundleId === rule.value.ruleBundleId
      && verification.value.ruleHash === rule.value.ruleHash
      && ID.test(artifactId.value.trim()) && ID.test(artifactUploaderId.value.trim())
      && SHA256.test(artifactHash.value.trim())
      && !!accountCoverageNote.value.trim() && accountCoverageNote.value.trim().length <= 1000
      && !!workerDeploymentNote.value.trim() && workerDeploymentNote.value.trim().length <= 1000
      && !!reason.value.trim() && reason.value.trim().length <= 500
      && Number.isFinite(until) && until > Date.now()
      && until <= Date.parse(`${verification.value.validUntilUtc}Z`)
      && downloaded.value && reviewed.value && acknowledged.value
      && !requestId.value && !loading.value;
  });

  /** 私有原件先由服务器重算摘要再下载；管理员仍须独立检查原件实际内容。 */
  async function download() {
    const signed = verification.value;
    if (!canDownload.value || !signed) return;
    const id = artifactId.value.trim();
    const scope = epoch;
    loading.value = true;
    downloaded.value = false;
    reviewed.value = false;
    error.value = '';
    try {
      const blob = await downloadPlatformEvidenceArtifact(signed.workspaceId, id);
      if (scope !== epoch) return;
      const url = URL.createObjectURL(blob);
      urls.add(url);
      const link = document.createElement('a');
      link.href = url;
      link.download = `production-dossier-${id}.bin`;
      link.click();
      downloaded.value = true;
    } catch (cause) {
      if (scope === epoch) error.value = cause instanceof Error ? cause.message : '原件读取失败。';
    } finally {
      if (scope === epoch) loading.value = false;
    }
  }

  /** 将原请求键与空间写入路由后才提交批准；晚到响应不能覆盖新版本。 */
  async function submit() {
    const selectedScene = scene.value;
    const selectedRule = rule.value;
    const signed = verification.value;
    if (!canSubmit.value || !selectedScene || !selectedRule || !signed) return;
    const scope = epoch;
    const id = crypto.randomUUID();
    const payload = {
      workspaceId: signed.workspaceId, sceneKey: selectedScene.sceneKey,
      ruleBundleId: selectedRule.ruleBundleId, expectedSceneVersion: selectedScene.version,
      expectedRuleVersion: selectedRule.version, expectedRuleHash: selectedRule.ruleHash,
      verificationId: signed.id, artifactId: artifactId.value.trim(),
      artifactHash: artifactHash.value.trim(), artifactUploaderId: artifactUploaderId.value.trim(),
      accountCoverageNote: accountCoverageNote.value.trim(),
      workerDeploymentNote: workerDeploymentNote.value.trim(),
      approveAllCompatibleAuthorizedAccounts: true,
      validUntilUtc: new Date(validUntilLocal.value).toISOString().replace(/Z$/, ''),
      requestId: id, reason: reason.value.trim(),
    };
    loading.value = true;
    error.value = '';
    try {
      await router.replace({ query: { ...route.query, productionApprovalRequestId: id,
        productionApprovalWorkspaceId: signed.workspaceId, productionApprovalSceneKey: selectedScene.sceneKey } });
      if (scope !== epoch || requestId.value !== id) return;
      const value = await approvePlatformProduction(payload);
      if (scope !== epoch || requestId.value !== id) return;
      if (value.requestId !== id || value.workspaceId !== signed.workspaceId
        || value.sceneKey !== selectedScene.sceneKey || value.ruleBundleId !== selectedRule.ruleBundleId
        || value.ruleHash !== selectedRule.ruleHash || value.ruleVersion !== selectedRule.version
        || value.sceneVersion !== selectedScene.version || value.verificationId !== signed.id)
        throw new Error('批准回执与本次审阅不匹配，请保留原请求回查。');
      result.value = value;
      adopted(value);
    } catch (cause) {
      if (scope === epoch) error.value = cause instanceof Error ? cause.message : '批准结果不明，请按原请求回查。';
    } finally {
      if (scope === epoch) loading.value = false;
    }
  }

  /** 只读恢复原操作者的批准记录，过期批准仍可查看但不能再次使用。 */
  async function recover() {
    const id = requestId.value;
    const workspace = requestWorkspace.value;
    if (!canRead.value || !UUID.test(id) || !ID.test(workspace)
      || requestScene.value !== scene.value?.sceneKey || loading.value) return;
    const scope = epoch;
    loading.value = true;
    error.value = '';
    try {
      const value = await getPlatformProductionApprovalByRequest(workspace, id);
      if (scope !== epoch || requestId.value !== id) return;
      if (value.requestId !== id || value.workspaceId !== workspace
        || value.sceneKey !== scene.value?.sceneKey)
        throw new Error('原批准请求不属于当前空间或场景。');
      result.value = value;
      adopted(value);
    } catch (cause) {
      if (scope === epoch) error.value = cause instanceof Error ? cause.message : '尚未观察到批准，请保留原请求键。';
    } finally {
      if (scope === epoch) loading.value = false;
    }
  }

  async function clearResolved() {
    if (result.value?.requestId !== requestId.value) return;
    await router.replace({ query: { ...route.query, productionApprovalRequestId: undefined,
      productionApprovalWorkspaceId: undefined, productionApprovalSceneKey: undefined } });
  }

  return { artifactId, artifactUploaderId, artifactHash, accountCoverageNote, workerDeploymentNote,
    validUntilLocal, reason, acknowledged, reviewed, downloaded, loading, error, result,
    requestId, canDownload, canSubmit, download, submit, recover, clearResolved };
}
