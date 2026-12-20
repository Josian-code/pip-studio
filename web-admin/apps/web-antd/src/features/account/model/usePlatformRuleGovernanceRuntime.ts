import type {
  PlatformProductionApproval,
  PlatformRule,
  PlatformRuleGovernanceResult,
  PlatformRuleVerification,
  SocialPlatform,
  SocialPlatformScene,
} from '../api/social-platform.api';
import type { Ref } from 'vue';

import { computed, onBeforeUnmount, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';

import {
  activatePlatformRule,
  controlProductionSocialPlatform,
  controlTestSocialPlatform,
  getPlatformRuleGovernanceByRequest,
  getPlatformRuleVerificationById,
  getPlatformProductionApproval,
  getSocialPlatform,
  getSocialPlatformScene,
  openTestSocialPlatformScene,
  openProductionSocialPlatformScene,
  rollbackPlatformRule,
} from '../api/social-platform.api';

/** 服务端 ID 保留为十进制字符串，避免浏览器整数精度损失。 */
const ID = /^[1-9][0-9]*$/;
const UUID = /^[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}$/;

/** 正式与测试平台共用指针治理，正式平台另需扩大范围批准。 */
export function usePlatformRuleGovernanceRuntime(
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
  const verification = ref<null | PlatformRuleVerification>(null);
  const productionApprovalId = ref('');
  const productionApproval = ref<null | PlatformProductionApproval>(null);
  const reason = ref('');
  const acknowledged = ref(false);
  const result = ref<null | PlatformRuleGovernanceResult>(null);
  const loading = ref(false);
  const submitting = ref(false);
  const recovering = ref(false);
  const error = ref('');
  const platform = ref<null | SocialPlatform>(null);
  const controlReason = ref('');
  const controlLoading = ref(false);
  const controlUncertain = ref(false);
  const controlError = ref('');
  let epoch = 0;
  let platformRequest = 0;
  const requestId = computed(() => typeof route.query.ruleGovernanceRequestId === 'string'
    ? route.query.ruleGovernanceRequestId : '');
  const requestScene = computed(() => typeof route.query.ruleGovernanceSceneKey === 'string'
    ? route.query.ruleGovernanceSceneKey : '');
  const action = computed(() => rule.value?.status === 'retired' ? 'rollback' : 'activate');
  const testPlatform = computed(() => !!scene.value?.platformKey.startsWith('test_'));
  onBeforeUnmount(() => { epoch++; platformRequest++; });

  watch(() => [scene.value?.sceneKey, scene.value?.version, rule.value?.ruleBundleId,
    rule.value?.version, workspaceId.value, verificationId.value, canRead.value, canApprove.value], () => {
    epoch++;
    verification.value = null;
    productionApproval.value = null;
    loading.value = false;
    submitting.value = false;
    recovering.value = false;
    acknowledged.value = false;
    if (result.value && (result.value.transition.sceneKey !== scene.value?.sceneKey
      || result.value.transition.ruleBundleId !== rule.value?.ruleBundleId))
      result.value = null;
    error.value = '';
  });
  watch(productionApprovalId, () => {
    epoch++;
    productionApproval.value = null;
    acknowledged.value = false;
    loading.value = false;
  }, { flush: 'sync' });

  watch(() => [scene.value?.platformKey, scene.value?.sceneKey, canRead.value], () => {
    platformRequest++;
    platform.value = null;
    controlUncertain.value = false;
    controlError.value = '';
    controlLoading.value = false;
    void loadPlatform();
  }, { immediate: true });

  async function loadPlatform() {
    const key = scene.value?.platformKey;
    const sceneKey = scene.value?.sceneKey;
    if (!key || !sceneKey || !canRead.value) return;
    const request = ++platformRequest;
    controlLoading.value = true;
    try {
      const [value, currentScene] = await Promise.all([
        getSocialPlatform(key), getSocialPlatformScene(sceneKey),
      ]);
      if (request !== platformRequest || scene.value?.platformKey !== key
        || scene.value.sceneKey !== sceneKey) return;
      if (value.platformKey !== key || currentScene.platformKey !== key
        || currentScene.sceneKey !== sceneKey)
        throw new Error('平台目录或场景与当前选择不匹配。');
      platform.value = value;
      if (currentScene.version !== scene.value.version) changed();
      controlUncertain.value = false;
      controlError.value = '';
    } catch (cause) {
      if (request === platformRequest)
        controlError.value = cause instanceof Error ? cause.message : '目录读取失败。';
    } finally {
      if (request === platformRequest) controlLoading.value = false;
    }
  }

  const validApproval = computed(() => {
    const approved = productionApproval.value;
    return !!approved && approved.id === productionApprovalId.value.trim()
      && approved.workspaceId === workspaceId.value.trim()
      && approved.sceneKey === scene.value?.sceneKey
      && approved.ruleBundleId === rule.value?.ruleBundleId
      && approved.ruleHash === rule.value?.ruleHash
      && Date.parse(`${approved.validUntilUtc}Z`) > Date.now();
  });
  const canControlPlatform = computed(() => canApprove.value && !!platform.value
    && (testPlatform.value || platform.value.status === 'active'
      || validApproval.value && rule.value?.status === 'active')
    && !controlLoading.value && !controlUncertain.value && !requestId.value
    && !!controlReason.value.trim() && controlReason.value.trim().length <= 500);
  const deliveryClosed = computed(() => !testPlatform.value && platform.value?.status === 'active'
    && (!platform.value.allowPrepare || !platform.value.allowSubmit));
  const canOpenDelivery = computed(() => deliveryClosed.value && canControlPlatform.value
    && validApproval.value && rule.value?.status === 'active' && !!scene.value?.currentRuleBundleId
    && scene.value.currentRuleBundleId === rule.value.ruleBundleId
    && !scene.value.emergencyDisabled && !scene.value.canaryRuleBundleId);
  const canOpenScene = computed(() => canControlPlatform.value
    && (testPlatform.value || validApproval.value)
    && platform.value?.status === 'active' && !!platform.value.allowPrepare && !!platform.value.allowSubmit
    && !!scene.value?.disabled && !scene.value.emergencyDisabled && !scene.value.canaryRuleBundleId
    && !!scene.value.currentRuleBundleId && scene.value.currentRuleBundleId === rule.value?.ruleBundleId
    && rule.value?.status === 'active');

  /** 开关结果不明时以目录版本为准，不重复提交原 CAS。 */
  async function controlPlatform(enabled: boolean, version: string, key: string, sceneKey: string) {
    const current = platform.value;
    const currentScene = scene.value;
    const approval = productionApproval.value;
    const test = testPlatform.value;
    if (!canControlPlatform.value || !current || !currentScene || key !== current.platformKey
      || version !== current.version || sceneKey !== currentScene.sceneKey
      || enabled && current.status === 'active' && !canOpenDelivery.value
      || !enabled && current.status !== 'active' || enabled && !test && !approval) return;
    const scope = epoch;
    const request = ++platformRequest;
    controlLoading.value = true;
    controlError.value = '';
    try {
      const payload = { platformKey: key, expectedVersion: current.version,
        enabled, reason: controlReason.value.trim() };
      const value = test
        ? await controlTestSocialPlatform(payload)
        : await controlProductionSocialPlatform({ ...payload, sceneKey: currentScene.sceneKey,
          productionApprovalId: enabled ? approval?.id : undefined });
      if (scope !== epoch || request !== platformRequest || scene.value?.platformKey !== key) return;
      if (value.platformKey !== key || value.status !== (enabled ? 'active' : 'disabled')
        || enabled && (!value.allowPrepare || !value.allowSubmit))
        throw new Error('目录回执不匹配，请刷新核对。');
      platform.value = value;
      controlReason.value = '';
      changed();
    } catch (cause) {
      if (scope === epoch && request === platformRequest) {
        controlUncertain.value = true;
        controlError.value = cause instanceof Error ? cause.message : '结果不明，请重新读取目录。';
      }
    } finally {
      if (request === platformRequest) controlLoading.value = false;
    }
  }

  /** 仅在选中当前 active 规则时开放场景；正式平台复核原批准转移。 */
  async function openScene() {
    const current = scene.value;
    const selected = rule.value;
    const approval = productionApproval.value;
    const test = testPlatform.value;
    if (!canOpenScene.value || !current || !selected || !test && !approval) return;
    const scope = epoch;
    const request = ++platformRequest;
    controlLoading.value = true;
    controlError.value = '';
    try {
      const payload = {
        sceneKey: current.sceneKey, expectedSceneVersion: current.version,
        expectedRuleBundleId: selected.ruleBundleId,
        expectedRuleHash: selected.ruleHash, reason: controlReason.value.trim(),
      };
      const value = test
        ? await openTestSocialPlatformScene(payload)
        : await openProductionSocialPlatformScene({ ...payload,
          productionApprovalId: approval?.id ?? '' });
      if (scope !== epoch || request !== platformRequest || scene.value?.sceneKey !== current.sceneKey) return;
      if (value.sceneKey !== current.sceneKey || value.disabled
        || value.currentRuleBundleId !== selected.ruleBundleId)
        throw new Error('场景回执不匹配，请刷新核对。');
      controlReason.value = '';
      changed();
    } catch (cause) {
      if (scope === epoch && request === platformRequest) {
        controlUncertain.value = true;
        controlError.value = cause instanceof Error ? cause.message : '结果不明，请重新读取场景。';
      }
    } finally {
      if (request === platformRequest) controlLoading.value = false;
    }
  }

  async function loadVerification() {
    const currentScene = scene.value;
    const currentRule = rule.value;
    const workspace = workspaceId.value.trim();
    const id = verificationId.value.trim();
    if (!canRead.value || !currentScene || !currentRule
      || !ID.test(workspace) || !ID.test(id)) return;
    const scope = ++epoch;
    loading.value = true;
    error.value = '';
    verification.value = null;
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
      if (scope === epoch) error.value = cause instanceof Error ? cause.message : '验证记录读取失败。';
    } finally {
      if (scope === epoch) loading.value = false;
    }
  }

  const canSubmit = computed(() => {
    const signed = verification.value;
    const currentScene = scene.value;
    const currentRule = rule.value;
    return canApprove.value && (testPlatform.value || validApproval.value
      && productionApproval.value?.ruleVersion === currentRule?.version
      && productionApproval.value?.sceneVersion === currentScene?.version
      && productionApproval.value?.verificationId === signed?.id)
      && !!signed && !!currentScene && !!currentRule
      && !currentScene.emergencyDisabled
      && (currentRule.status === 'validated' || currentRule.status === 'canary'
        || currentRule.status === 'retired')
      && (currentRule.status !== 'canary'
        || currentScene.canaryRuleBundleId === currentRule.ruleBundleId)
      && (currentRule.status === 'canary' || !currentScene.canaryRuleBundleId)
      && (currentRule.status !== 'retired' || !!currentScene.currentRuleBundleId)
      && (currentRule.status !== 'validated' || !currentScene.currentRuleBundleId
        || currentScene.currentRuleBundleId !== currentRule.ruleBundleId)
      && (currentRule.status !== 'retired' || currentScene.currentRuleBundleId !== currentRule.ruleBundleId)
      && (currentRule.status === 'retired' || signed.sceneVersion === currentScene.version)
      && Date.parse(`${signed.validUntilUtc}Z`) > Date.now()
      && !!reason.value.trim() && reason.value.trim().length <= 500
      && acknowledged.value && !requestId.value && !submitting.value;
  });

  /** UUID 写入路由后才允许执行不可逆指针操作。 */
  async function submit() {
    const currentScene = scene.value;
    const currentRule = rule.value;
    const signed = verification.value;
    const approval = productionApproval.value;
    const test = testPlatform.value;
    if (!canSubmit.value || !currentScene || !currentRule || !signed || !test && !approval
      || action.value === 'rollback' && !currentScene.currentRuleBundleId) return;
    const id = crypto.randomUUID();
    const operation = action.value;
    const scope = epoch;
    submitting.value = true;
    error.value = '';
    try {
      await router.replace({ query: { ...route.query,
        ruleGovernanceRequestId: id, ruleGovernanceSceneKey: currentScene.sceneKey } });
      if (scope !== epoch || requestId.value !== id) return;
      const common = { sceneKey: currentScene.sceneKey, verificationId: signed.id,
        expectedSceneVersion: currentScene.version, requestId: id, reason: reason.value.trim(),
        ...(test ? {} : { productionApprovalId: approval?.id }) };
      const value = operation === 'rollback'
        ? await rollbackPlatformRule({ ...common, targetRuleBundleId: currentRule.ruleBundleId,
          expectedCurrentRuleBundleId: currentScene.currentRuleBundleId ?? '',
          expectedTargetRuleVersion: currentRule.version, expectedTargetRuleHash: currentRule.ruleHash })
        : await activatePlatformRule({ ...common, ruleBundleId: currentRule.ruleBundleId,
          expectedRuleVersion: currentRule.version, expectedRuleHash: currentRule.ruleHash });
      if (scope !== epoch || requestId.value !== id) return;
      if (value.action !== operation || value.transition.requestId !== id
        || value.transition.workspaceId !== signed.workspaceId
        || value.transition.ruleBundleId !== currentRule.ruleBundleId
        || value.transition.sceneKey !== currentScene.sceneKey
        || value.scene.currentRuleBundleId !== currentRule.ruleBundleId)
        throw new Error('治理回执不匹配，请按原请求回查。');
      result.value = value;
      changed();
    } catch (cause) {
      if (scope === epoch) error.value = cause instanceof Error ? cause.message : '结果不明，请按原请求回查。';
    } finally {
      if (scope === epoch) submitting.value = false;
    }
  }

  /** 网络结果不确定时仅恢复原请求，不构造新请求键。 */
  async function recover() {
    const id = requestId.value;
    const key = requestScene.value;
    if (!canRead.value || !UUID.test(id) || key !== scene.value?.sceneKey || recovering.value) return;
    const scope = epoch;
    recovering.value = true;
    error.value = '';
    try {
      const value = await getPlatformRuleGovernanceByRequest(id);
      if (scope !== epoch || requestId.value !== id) return;
      if (value.transition.requestId !== id || value.transition.sceneKey !== key)
        throw new Error('原治理请求与当前场景不匹配。');
      result.value = value;
      changed();
    } catch (cause) {
      if (scope === epoch) error.value = cause instanceof Error ? cause.message : '回查失败，请保留原请求键。';
    } finally {
      if (scope === epoch) recovering.value = false;
    }
  }

  async function clearResolved() {
    if (!result.value || result.value.transition.requestId !== requestId.value) return;
    await router.replace({ query: { ...route.query,
      ruleGovernanceRequestId: undefined, ruleGovernanceSceneKey: undefined } });
    result.value = null;
  }

  /** 独立批准可由另一激活操作者明确读取，不能用输入 ID 代替服务端快照。 */
  async function loadProductionApproval() {
    const workspace = workspaceId.value.trim();
    const id = productionApprovalId.value.trim();
    if (!canRead.value || testPlatform.value || !ID.test(workspace) || !ID.test(id) || loading.value) return;
    const scope = epoch;
    loading.value = true;
    error.value = '';
    productionApproval.value = null;
    try {
      const value = await getPlatformProductionApproval(workspace, id);
      if (scope !== epoch || productionApprovalId.value.trim() !== id) return;
      if (value.id !== id || value.workspaceId !== workspace || value.sceneKey !== scene.value?.sceneKey
        || value.ruleBundleId !== rule.value?.ruleBundleId || value.ruleHash !== rule.value.ruleHash)
        throw new Error('上线批准与当前空间、场景或规则不匹配。');
      productionApproval.value = value;
    } catch (cause) {
      if (scope === epoch) error.value = cause instanceof Error ? cause.message : '上线批准读取失败。';
    } finally {
      if (scope === epoch) loading.value = false;
    }
  }

  function adoptProductionApproval(value: PlatformProductionApproval) {
    if (value.sceneKey !== scene.value?.sceneKey || value.ruleBundleId !== rule.value?.ruleBundleId
      || value.ruleHash !== rule.value.ruleHash || value.workspaceId !== workspaceId.value.trim()) return;
    productionApprovalId.value = value.id;
    // 同步 ID watcher 先丢弃旧批准，再读回本次权威记录。
    void loadProductionApproval();
  }

  return { workspaceId, verificationId, verification, reason, acknowledged,
    result, loading, submitting, recovering, error, requestId, requestScene,
    action, testPlatform, canSubmit, loadVerification, submit, recover, clearResolved,
    productionApprovalId, productionApproval, loadProductionApproval, adoptProductionApproval,
    platform, controlReason, controlLoading, controlUncertain, controlError,
    deliveryClosed, canOpenDelivery, canControlPlatform, canOpenScene, loadPlatform, controlPlatform, openScene };
}
