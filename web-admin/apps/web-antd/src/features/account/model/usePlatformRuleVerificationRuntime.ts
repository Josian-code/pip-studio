import type {
  PlatformRule,
  PlatformRuleReviewDossier,
  PlatformRuleVerification,
  SocialPlatformScene,
} from '../api/social-platform.api';
import type { Ref } from 'vue';

import { computed, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';

import {
  getPlatformRuleReviewDossier,
  getPlatformRuleVerification,
  verifyPlatformRule,
} from '../api/social-platform.api';

/** 所有验证签署必须逐一选取的原 CAS 范围。 */
export const VERIFICATION_SCOPES = [
  { key: 'accountIdentity', label: '账号身份' },
  { key: 'applicationAuthorization', label: '应用授权' },
  { key: 'fieldsAndMedia', label: '真实字段与媒体' },
  { key: 'failureOrUnknown', label: '失败或结果未知' },
  { key: 'workerDeployment', label: 'Worker 部署范围' },
] as const;
/** 后端正 ID 契约，不能经 JSON number 丢失精度。 */
const ID = /^[1-9][0-9]*$/;
/** 原请求键格式。 */
const UUID = /^[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}$/;
/** 明确按 UTC 输入的验证失效时间。 */
const UTC_TIME = /^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}$/;
/** 本版证据最长有效天数；服务端仍为最终权威。 */
const MAX_DAYS = 30;

function errorText(error: unknown) {
  return error instanceof Error ? error.message : '结果待核对，请按原请求键回查。';
}

/** 原请求恢复及独立签署状态，页面不自行推断验证通过或发送能力。 */
export function usePlatformRuleVerificationRuntime(
  scene: Ref<null | SocialPlatformScene>,
  rule: Ref<null | PlatformRule>,
  canRead: Ref<boolean>,
  canVerify: Ref<boolean>,
) {
  const route = useRoute();
  const router = useRouter();
  const workspaceId = ref('');
  const officialEvidenceId = ref('');
  const providerStatusReceiptId = ref('');
  const needsProviderStatus = computed(() => scene.value?.deliveryAction === 'submit'
    && scene.value.platformKey !== 'telegram');
  const assessmentIds = ref<Record<string, string>>({});
  const validUntilUtc = ref('');
  const scopeNote = ref('');
  const reason = ref('');
  const acknowledged = ref(false);
  const dossier = ref<null | PlatformRuleReviewDossier>(null);
  const result = ref<null | PlatformRuleVerification>(null);
  const loading = ref(false);
  const submitting = ref(false);
  const recovering = ref(false);
  const error = ref('');
  let epoch = 0;
  const requestId = computed(() =>
    typeof route.query.ruleVerificationRequestId === 'string'
      ? route.query.ruleVerificationRequestId : '',
  );
  const requestWorkspace = computed(() =>
    typeof route.query.ruleVerificationWorkspaceId === 'string'
      ? route.query.ruleVerificationWorkspaceId : '',
  );

  watch(
    () => [
      scene.value?.sceneKey, scene.value?.version, rule.value?.ruleBundleId,
      rule.value?.version, rule.value?.ruleHash, workspaceId.value,
    ],
    () => {
      epoch++;
      dossier.value = null;
      result.value = null;
      error.value = '';
      loading.value = false;
      providerStatusReceiptId.value = '';
      submitting.value = false;
      recovering.value = false;
    },
  );

  /** 仅为当前场景、空间和规则读取冻结原 CAS，旧请求到达后须丢弃。 */
  async function loadDossier() {
    const currentScene = scene.value;
    const currentRule = rule.value;
    const workspace = workspaceId.value.trim();
    if (!canRead.value || !currentScene || !currentRule
      || currentRule.status !== 'inReview' || !ID.test(workspace)) return;
    const scope = ++epoch;
    loading.value = true;
    dossier.value = null;
    error.value = '';
    try {
      const value = await getPlatformRuleReviewDossier(
        workspace, currentScene.sceneKey, currentRule.ruleBundleId,
      );
      if (scope !== epoch) return;
      if (value.transition.workspaceId !== workspace
        || value.transition.sceneKey !== currentScene.sceneKey
        || value.transition.ruleBundleId !== currentRule.ruleBundleId
        || value.currentSceneVersion !== currentScene.version
        || value.currentRuleVersion !== currentRule.version
        || value.currentRuleStatus !== currentRule.status)
        throw new Error('规则或场景版本已改变，请刷新后重新读取。');
      dossier.value = value;
    } catch (cause) {
      if (scope === epoch) error.value = errorText(cause);
    } finally {
      if (scope === epoch) loading.value = false;
    }
  }

  const canSubmit = computed(() => {
    const current = dossier.value;
    const values = VERIFICATION_SCOPES.map((scope) => assessmentIds.value[scope.key]?.trim());
    const timestamp = UTC_TIME.test(validUntilUtc.value)
      ? Date.parse(`${validUntilUtc.value}Z`) : Number.NaN;
    const now = Date.now();
    return canVerify.value && rule.value?.status === 'inReview'
      && !!current && current.sourceReviewLinked && current.currentSnapshotMatches
      && current.transition.workspaceId === workspaceId.value.trim()
      && ID.test(officialEvidenceId.value.trim())
      && ['saveDraft', 'submit', 'handoff'].includes(scene.value?.deliveryAction ?? '')
      && (needsProviderStatus.value ? ID.test(providerStatusReceiptId.value.trim()) : !providerStatusReceiptId.value.trim())
      && values.every((id) => !!id && ID.test(id))
      && new Set(values).size === VERIFICATION_SCOPES.length
      && Number.isFinite(timestamp) && timestamp > now
      && timestamp <= now + MAX_DAYS * 24 * 60 * 60 * 1000
      && !!scopeNote.value.trim() && scopeNote.value.trim().length <= 500
      && !!reason.value.trim() && reason.value.trim().length <= 500
      && acknowledged.value && !requestId.value && !submitting.value && !result.value;
  });

  /** 原请求键先进入路由，未知响应只允许回查；成功不等于 active。 */
  async function submit() {
    const current = dossier.value;
    const currentRule = rule.value;
    const currentScene = scene.value;
    const workspace = workspaceId.value.trim();
    if (!canSubmit.value || !current || !currentRule || !currentScene) return;
    const id = crypto.randomUUID();
    const scope = epoch;
    submitting.value = true;
    error.value = '';
    try {
      await router.replace({
        query: {
          ...route.query,
          ruleVerificationRequestId: id,
          ruleVerificationWorkspaceId: workspace,
        },
      });
      if (scope !== epoch || requestId.value !== id || requestWorkspace.value !== workspace) return;
      const assessmentMap = Object.fromEntries(VERIFICATION_SCOPES.map(
        (item) => [item.key, assessmentIds.value[item.key]!.trim()],
      ));
      const value = await verifyPlatformRule({
        requestId: id, workspaceId: workspace,
        sceneKey: currentScene.sceneKey,
        ruleBundleId: currentRule.ruleBundleId,
        expectedSceneVersion: currentScene.version,
        expectedRuleVersion: currentRule.version,
        expectedRuleHash: currentRule.ruleHash,
        transitionId: current.transition.id,
        officialEvidenceId: officialEvidenceId.value.trim(),
        assessmentIds: assessmentMap,
        providerStatusReceiptId: needsProviderStatus.value
          ? providerStatusReceiptId.value.trim() : null,
        validUntilUtc: validUntilUtc.value,
        scopeNote: scopeNote.value.trim(),
        reason: reason.value.trim(),
      });
      if (scope !== epoch || requestId.value !== id) return;
      if (value.requestId !== id || value.workspaceId !== workspace
        || value.sceneKey !== currentScene.sceneKey
        || value.ruleBundleId !== currentRule.ruleBundleId
        || value.ruleHash !== currentRule.ruleHash
        || value.transitionId !== current.transition.id
        || value.sourceRuleVersion !== current.transition.ruleVersionBefore)
        throw new Error('验证回执不匹配，请按原请求回查。');
      result.value = value;
    } catch (cause) {
      if (scope === epoch) error.value = errorText(cause);
    } finally {
      if (scope === epoch) submitting.value = false;
    }
  }

  /** 原签署人只读恢复结果；不按新键重复签署。 */
  async function recover() {
    const id = requestId.value;
    const workspace = requestWorkspace.value;
    if (!canRead.value || recovering.value || !UUID.test(id) || !ID.test(workspace)) return;
    const scope = epoch;
    recovering.value = true;
    error.value = '';
    try {
      const value = await getPlatformRuleVerification(workspace, id);
      if (scope !== epoch || requestId.value !== id || requestWorkspace.value !== workspace) return;
      if (value.requestId !== id || value.workspaceId !== workspace
        || value.sceneKey !== scene.value?.sceneKey
        || value.ruleBundleId !== rule.value?.ruleBundleId
        || value.ruleHash !== rule.value?.ruleHash)
        throw new Error('原验证不属于当前场景或规则，请切回原版本核对。');
      result.value = value;
    } catch (cause) {
      if (scope === epoch) error.value = errorText(cause);
    } finally {
      if (scope === epoch) recovering.value = false;
    }
  }

  /** 用户读回已写入记录后才清理路由键，不撤销验证状态。 */
  async function clearResolved() {
    if (!result.value || result.value.requestId !== requestId.value
      || result.value.workspaceId !== requestWorkspace.value || submitting.value) return;
    await router.replace({
      query: {
        ...route.query,
        ruleVerificationRequestId: undefined,
        ruleVerificationWorkspaceId: undefined,
      },
    });
    result.value = null;
  }

  return {
    workspaceId, officialEvidenceId, providerStatusReceiptId, needsProviderStatus, assessmentIds, validUntilUtc,
    scopeNote, reason, acknowledged, dossier, result,
    loading, submitting, recovering, error, requestId, requestWorkspace,
    canSubmit, loadDossier, submit, recover, clearResolved,
  };
}
