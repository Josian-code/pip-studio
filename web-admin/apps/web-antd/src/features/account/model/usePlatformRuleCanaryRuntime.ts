import type {
  PlatformRule,
  PlatformRuleCanary,
  PlatformRuleVerification,
  SocialPlatformScene,
} from '../api/social-platform.api';
import type { Ref } from 'vue';

import { computed, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';

import {
  approvePlatformRuleCanary,
  getCurrentPlatformRuleCanary,
  getPlatformRuleCanaryByRequest,
  getPlatformRuleVerificationById,
  revokePlatformRuleCanary,
} from '../api/social-platform.api';

/** 服务端所有受众和验证 ID 都是十进制字符串。 */
const ID = /^[1-9][0-9]*$/;
/** 永久请求键用于不明响应的只读恢复。 */
const UUID = /^[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}$/;

function errorText(error: unknown) {
  return error instanceof Error ? error.message : '结果不明，请使用原请求回查。';
}

/** 场景单账号灰度审批与撤销；界面不声称全平台或全 Worker 已开放。 */
export function usePlatformRuleCanaryRuntime(
  scene: Ref<null | SocialPlatformScene>,
  rule: Ref<null | PlatformRule>,
  canRead: Ref<boolean>,
  canApprove: Ref<boolean>,
  changed: () => void,
) {
  const route = useRoute();
  const router = useRouter();
  const workspaceId = ref('');
  const verificationId = ref('');
  const reason = ref('');
  const revokeReason = ref('');
  const acknowledged = ref(false);
  const verification = ref<null | PlatformRuleVerification>(null);
  const current = ref<null | PlatformRuleCanary>(null);
  const result = ref<null | PlatformRuleCanary>(null);
  const loading = ref(false);
  const submitting = ref(false);
  const revoking = ref(false);
  const recovering = ref(false);
  const error = ref('');
  let epoch = 0;
  const requestId = computed(() =>
    typeof route.query.ruleCanaryRequestId === 'string'
      ? route.query.ruleCanaryRequestId : '',
  );
  const requestWorkspace = computed(() =>
    typeof route.query.ruleCanaryWorkspaceId === 'string'
      ? route.query.ruleCanaryWorkspaceId : '',
  );

  /** 场景版本变化刷新资格，但不抹去已经收到的原请求回执。 */
  watch(
    () => [scene.value?.sceneKey, scene.value?.version, scene.value?.canaryRuleBundleId,
      rule.value?.ruleBundleId,
      rule.value?.version, workspaceId.value],
    () => {
      epoch++;
      verification.value = null;
      current.value = null;
      if (result.value && (result.value.sceneKey !== scene.value?.sceneKey
        || result.value.ruleBundleId !== rule.value?.ruleBundleId)) result.value = null;
      error.value = '';
      if (scene.value && canRead.value) void loadCurrent();
    },
    { immediate: true },
  );

  /** 按当前场景读取唯一持久灰度受众，过期仍可撤销。 */
  async function loadCurrent() {
    const key = scene.value?.sceneKey;
    if (!key || !canRead.value) return;
    const scope = ++epoch;
    loading.value = true;
    error.value = '';
    try {
      const value = await getCurrentPlatformRuleCanary(key);
      if (scope !== epoch || key !== scene.value?.sceneKey) return;
      if (value && value.sceneKey !== key) throw new Error('灰度受众与当前场景不匹配。');
      current.value = value;
    } catch (cause) {
      if (scope === epoch) error.value = errorText(cause);
    } finally {
      if (scope === epoch) loading.value = false;
    }
  }

  /** 独立批准人读取签署原件的范围摘要，账号从原验证继承而非自由填写。 */
  async function loadVerification() {
    const currentScene = scene.value;
    const currentRule = rule.value;
    const workspace = workspaceId.value.trim();
    const id = verificationId.value.trim();
    if (!canRead.value || !currentScene || !currentRule || !ID.test(workspace) || !ID.test(id)) return;
    const scope = ++epoch;
    loading.value = true;
    verification.value = null;
    error.value = '';
    try {
      const value = await getPlatformRuleVerificationById(workspace, id);
      if (scope !== epoch) return;
      if (value.id !== id || value.workspaceId !== workspace
        || value.sceneKey !== currentScene.sceneKey
        || value.ruleBundleId !== currentRule.ruleBundleId
        || value.ruleHash !== currentRule.ruleHash)
        throw new Error('验证记录不属于当前场景、规则或 Workspace。');
      verification.value = value;
    } catch (cause) {
      if (scope === epoch) error.value = errorText(cause);
    } finally {
      if (scope === epoch) loading.value = false;
    }
  }

  const canSubmit = computed(() => {
    const signed = verification.value;
    return canApprove.value && !!signed && !!scene.value && !!rule.value
      && rule.value.status === 'validated' && !scene.value.emergencyDisabled
      && !scene.value.canaryRuleBundleId
      && signed.sceneVersion === scene.value.version
      && Date.parse(`${signed.validUntilUtc}Z`) > Date.now()
      && !!reason.value.trim() && reason.value.trim().length <= 500
      && acknowledged.value && !requestId.value && !submitting.value;
  });

  /** 先写路由原键，随后 CAS 批准；响应不明不换新键。 */
  async function submit() {
    const currentScene = scene.value;
    const currentRule = rule.value;
    const signed = verification.value;
    if (!canSubmit.value || !currentScene || !currentRule || !signed) return;
    const id = crypto.randomUUID();
    const scope = epoch;
    submitting.value = true;
    error.value = '';
    try {
      await router.replace({
        query: {
          ...route.query,
          ruleCanaryRequestId: id,
          ruleCanaryWorkspaceId: signed.workspaceId,
        },
      });
      if (scope !== epoch || requestId.value !== id) return;
      const value = await approvePlatformRuleCanary({
        workspaceId: signed.workspaceId,
        sceneKey: currentScene.sceneKey,
        ruleBundleId: currentRule.ruleBundleId,
        verificationId: signed.id,
        platformAccountId: signed.platformAccountId,
        expectedSceneVersion: currentScene.version,
        expectedRuleVersion: currentRule.version,
        expectedRuleHash: currentRule.ruleHash,
        requestId: id,
        reason: reason.value.trim(),
      });
      if (scope !== epoch || requestId.value !== id) return;
      if (value.requestId !== id || value.workspaceId !== signed.workspaceId
        || value.sceneKey !== currentScene.sceneKey
        || value.ruleBundleId !== currentRule.ruleBundleId
        || value.platformAccountId !== signed.platformAccountId
        || value.verificationId !== signed.id)
        throw new Error('批准回执不匹配，请按原请求回查。');
      result.value = value;
      changed();
    } catch (cause) {
      if (scope === epoch) error.value = errorText(cause);
    } finally {
      if (scope === epoch) submitting.value = false;
    }
  }

  /** 批准人按原请求读回，不重新签署或延长有效期。 */
  async function recover() {
    const id = requestId.value;
    const workspace = requestWorkspace.value;
    if (!canRead.value || !UUID.test(id) || !ID.test(workspace) || recovering.value) return;
    const scope = epoch;
    recovering.value = true;
    error.value = '';
    try {
      const value = await getPlatformRuleCanaryByRequest(workspace, id);
      if (scope !== epoch || requestId.value !== id) return;
      if (value.requestId !== id || value.workspaceId !== workspace
        || value.sceneKey !== scene.value?.sceneKey
        || value.ruleBundleId !== rule.value?.ruleBundleId)
        throw new Error('原灰度请求不属于当前场景与规则。');
      result.value = value;
      changed();
    } catch (cause) {
      if (scope === epoch) error.value = errorText(cause);
    } finally {
      if (scope === epoch) recovering.value = false;
    }
  }

  /** 当前受众 CAS 撤销；失败或响应不明时刷新权威指针再决定下一步。 */
  async function revoke() {
    const row = current.value;
    const snapshot = scene.value;
    if (!canApprove.value || !row || !snapshot || revoking.value || !revokeReason.value.trim()) return;
    revoking.value = true;
    error.value = '';
    try {
      const value = await revokePlatformRuleCanary({
        sceneKey: snapshot.sceneKey,
        canaryId: row.id,
        expectedSceneVersion: snapshot.version,
        reason: revokeReason.value.trim(),
      });
      if (value.id !== row.id || value.status !== 'revoked') {
        throw new Error('撤销结果与所选灰度不匹配，请刷新核对。');
      }
      result.value = value;
      current.value = null;
      changed();
    } catch (cause) {
      error.value = errorText(cause);
    } finally {
      revoking.value = false;
    }
  }

  /** 确认读回后清理本次批准请求标识。 */
  async function clearResolved() {
    if (!result.value || result.value.requestId !== requestId.value
      || result.value.workspaceId !== requestWorkspace.value) return;
    await router.replace({
      query: {
        ...route.query,
        ruleCanaryRequestId: undefined,
        ruleCanaryWorkspaceId: undefined,
      },
    });
    result.value = null;
  }

  return {
    workspaceId, verificationId, reason, revokeReason, acknowledged, verification,
    current, result, loading, submitting, revoking, recovering, error, requestId,
    requestWorkspace, canSubmit, loadCurrent, loadVerification, submit, recover,
    revoke, clearResolved,
  };
}
