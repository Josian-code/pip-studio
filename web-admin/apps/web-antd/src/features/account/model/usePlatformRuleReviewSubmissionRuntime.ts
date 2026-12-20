import type {
  PlatformRule,
  PlatformRuleGateSnapshot,
  PlatformRuleTransition,
  SocialPlatformScene,
} from '../api/social-platform.api';
import type { Ref } from 'vue';

import { computed, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';

import {
  getPlatformRuleTransition,
  submitPlatformRuleForReview,
} from '../api/social-platform.api';

/** 服务端只接受正十进制 ID。 */
const ID = /^[1-9][0-9]*$/;
/** 原请求键保持小写 UUID。 */
const UUID = /^[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}$/;
/** 审核提交前需要有独立材料意见的五个范围；服务端为唯一权威门禁。 */
const MATERIAL_SCOPES = [
  'accountIdentity', 'applicationAuthorization', 'fieldsAndMedia',
  'failureOrUnknown', 'workerDeployment',
] as const;

function errorText(error: unknown) {
  return error instanceof Error ? error.message : '结果待核对，请按原请求键回查。';
}

/** 后台规则提交审核中的原键恢复及瞬时表单状态；不把快照当正式批准。 */
export function usePlatformRuleReviewSubmissionRuntime(
  scene: Ref<null | SocialPlatformScene>,
  rule: Ref<null | PlatformRule>,
  workspaceId: Ref<string>,
  gate: Ref<null | PlatformRuleGateSnapshot>,
  canRead: Ref<boolean>,
  canEdit: Ref<boolean>,
) {
  const route = useRoute();
  const router = useRouter();
  const reason = ref('');
  const submitting = ref(false);
  const recovering = ref(false);
  const uncertain = ref(false);
  const completed = ref(false);
  const error = ref('');
  const result = ref<null | PlatformRuleTransition>(null);
  let epoch = 0;
  const requestId = computed(() =>
    typeof route.query.ruleSubmitRequestId === 'string'
      ? route.query.ruleSubmitRequestId : '',
  );
  const requestWorkspace = computed(() =>
    typeof route.query.ruleSubmitWorkspaceId === 'string'
      ? route.query.ruleSubmitWorkspaceId : '',
  );

  watch(
    () => [
      scene.value?.sceneKey, scene.value?.version, rule.value?.ruleBundleId,
      rule.value?.version, rule.value?.ruleHash, workspaceId.value,
    ],
    () => {
      epoch++;
      result.value = null;
      completed.value = false;
      error.value = '';
      uncertain.value = !!requestId.value;
      submitting.value = false;
      recovering.value = false;
    },
  );

  const materialScopesPresent = computed(() => {
    const counts = gate.value?.materialOpinionCounts;
    if (!counts) return false;
    return MATERIAL_SCOPES.every((scope) =>
      counts.some((item) =>
        item.scope === scope && item.decision === 'corroborated'
        && ID.test(item.submissionCount),
      ),
    ) && counts.every((item) => item.decision === 'corroborated');
  });
  const canSubmit = computed(() => {
    const snapshot = gate.value;
    const currentScene = scene.value;
    const currentRule = rule.value;
    return canEdit.value && !!currentScene && !!currentRule
      && currentRule.status === 'draft' && ID.test(workspaceId.value.trim())
      && !!snapshot && snapshot.workspaceId === workspaceId.value.trim()
      && snapshot.sceneKey === currentScene.sceneKey
      && snapshot.sceneVersion === currentScene.version
      && snapshot.ruleBundleId === currentRule.ruleBundleId
      && snapshot.ruleHash === currentRule.ruleHash
      && snapshot.ruleVersion === currentRule.version
      && !!snapshot.latestReviewId && snapshot.reviewCurrent
      && snapshot.officialReferenceLinked && snapshot.offlineRunLinked
      && (currentScene.deliveryAction === 'saveDraft' && snapshot.controlledDraftReceiptLinked
        || currentScene.deliveryAction === 'submit' && snapshot.controlledSubmissionReceiptLinked
        || currentScene.deliveryAction === 'handoff' && snapshot.controlledHandoffReceiptLinked)
      && snapshot.localAdapterDeclared
      && !snapshot.emergencyDisabled && materialScopesPresent.value
      && !!reason.value.trim() && reason.value.trim().length <= 500
      && !requestId.value && !submitting.value && !completed.value;
  });

  /** 持久化原键后才发送 CAS 写入；未知响应绝不换键重提。 */
  async function submit() {
    const currentRule = rule.value;
    const currentScene = scene.value;
    const reviewId = gate.value?.latestReviewId;
    const workspace = workspaceId.value.trim();
    if (!canSubmit.value || !currentRule || !currentScene || !reviewId) return;
    const id = crypto.randomUUID();
    const scope = epoch;
    submitting.value = true;
    error.value = '';
    try {
      await router.replace({
        query: {
          ...route.query,
          ruleSubmitRequestId: id,
          ruleSubmitWorkspaceId: workspace,
        },
      });
      if (scope !== epoch || requestId.value !== id
        || requestWorkspace.value !== workspace) return;
      uncertain.value = true;
      const response = await submitPlatformRuleForReview({
        requestId: id, workspaceId: workspace,
        sceneKey: currentScene.sceneKey,
        ruleBundleId: currentRule.ruleBundleId,
        expectedSceneVersion: currentScene.version,
        expectedRuleVersion: currentRule.version,
        expectedRuleHash: currentRule.ruleHash,
        reviewId, reason: reason.value.trim(),
      });
      if (scope !== epoch || requestId.value !== id) return;
      if (response.requestId !== id || response.workspaceId !== workspace
        || response.sceneKey !== currentScene.sceneKey
        || response.ruleBundleId !== currentRule.ruleBundleId
        || response.ruleHash !== currentRule.ruleHash
        || response.sceneVersion !== currentScene.version
        || response.ruleVersionBefore !== currentRule.version
        || response.ruleVersionAfter !== String(BigInt(currentRule.version) + 1n)
        || response.reviewId !== reviewId
        || response.beforeStatus !== 'draft' || response.afterStatus !== 'inReview')
        throw new Error('规则转移回执不一致，请按原请求回查。');
      result.value = response;
      completed.value = true;
      uncertain.value = false;
    } catch (cause) {
      if (scope === epoch) error.value = errorText(cause);
    } finally {
      if (scope === epoch) submitting.value = false;
    }
  }

  /** 原键只读核对；状态转移后原 CAS 可与当前规则不同。 */
  async function recover() {
    const id = requestId.value;
    const workspace = requestWorkspace.value;
    if (!canRead.value || recovering.value || !UUID.test(id) || !ID.test(workspace)) return;
    const scope = epoch;
    recovering.value = true;
    error.value = '';
    try {
      const response = await getPlatformRuleTransition(workspace, id);
      if (scope !== epoch || requestId.value !== id || requestWorkspace.value !== workspace) return;
      if (response.requestId !== id || response.workspaceId !== workspace
        || response.sceneKey !== scene.value?.sceneKey
        || response.ruleBundleId !== rule.value?.ruleBundleId
        || response.ruleHash !== rule.value?.ruleHash
        || response.beforeStatus !== 'draft' || response.afterStatus !== 'inReview')
        throw new Error('原转移不属于当前空间、场景或规则，请切回原规则核对。');
      result.value = response;
      completed.value = true;
      uncertain.value = false;
    } catch (cause) {
      if (scope === epoch) {
        uncertain.value = true;
        error.value = errorText(cause);
      }
    } finally {
      if (scope === epoch) recovering.value = false;
    }
  }

  /** 已核对写入后才清理路由键，不撤销审核中状态。 */
  async function clearResolved() {
    if (!result.value || result.value.requestId !== requestId.value
      || result.value.workspaceId !== requestWorkspace.value || submitting.value) return;
    await router.replace({
      query: {
        ...route.query,
        ruleSubmitRequestId: undefined,
        ruleSubmitWorkspaceId: undefined,
      },
    });
    result.value = null;
    uncertain.value = false;
  }

  return {
    reason, submitting, recovering, uncertain, completed, error, result,
    requestId, requestWorkspace, canSubmit, submit, recover, clearResolved,
  };
}
