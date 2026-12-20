import type {
  PlatformControlledReviewReceipt,
  PlatformEvidence,
  PlatformRule,
  PlatformRuleGateSnapshot,
  PlatformRuleOfflineRun,
  PlatformRuleReview,
  PlatformRuleReviewDossier,
  SocialPlatformScene,
} from '../api/social-platform.api';

import type { Ref } from 'vue';

import { computed, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';

import {
  getPlatformRuleGateSnapshot,
  getPlatformRuleReview,
  getPlatformRuleReviewDossier,
  listPlatformControlledDraftReceipts,
  listPlatformControlledHandoffReceipts,
  listPlatformControlledSubmissionReceipts,
  listPlatformRuleReviews,
  listSocialPlatformEvidence,
  listSocialPlatformRuleOfflineRuns,
  recordPlatformRuleReview,
} from '../api/social-platform.api';

/** 证据与评审历史均使用数据库物理分页。 */
const PAGE_SIZE = 20;
/** ID 和 CAS 始终保持字符串，避免浏览器丢失 bigint 精度。 */
const ID = /^[1-9][0-9]*$/;
/** 原请求键与服务端 Form 保持一致。 */
const REQUEST_ID = /^[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}$/;

function errorText(error: unknown) {
  return error instanceof Error ? error.message : '请求失败，请用原请求键核对。';
}

/** 独立评审只追加意见，不能提升规则状态或触发平台投递。 */
export function usePlatformRuleReviewRuntime(
  scene: Ref<null | SocialPlatformScene>,
  rule: Ref<null | PlatformRule>,
  canRead: Ref<boolean>,
  canReview: Ref<boolean>,
) {
  const route = useRoute();
  const router = useRouter();
  const workspaceId = ref('');
  const decision = ref<PlatformRuleReview['decision']>('needsEvidence');
  const offlineRunId = ref<string>();
  const controlledReceiptRunId = ref<string>();
  const evidenceIds = ref<string[]>([]);
  const assessment = ref({
    applicationScope: '',
    mediaBoundary: '',
    failureCases: '',
    deploymentCoverage: '',
    openGaps: '',
  });
  const reason = ref('');
  const evidence = ref<PlatformEvidence[]>([]);
  const offlineRuns = ref<PlatformRuleOfflineRun[]>([]);
  const receipts = ref<PlatformControlledReviewReceipt[]>([]);
  const receiptAction = computed(() => scene.value?.deliveryAction);
  const reviews = ref<PlatformRuleReview[]>([]);
  const evidencePage = ref(1);
  const offlinePage = ref(1);
  const receiptPage = ref(1);
  const reviewPage = ref(1);
  const evidenceTotal = ref(0);
  const offlineTotal = ref(0);
  const receiptTotal = ref(0);
  const reviewTotal = ref(0);
  const loading = ref(false);
  const listing = ref(false);
  const recording = ref(false);
  const recovering = ref(false);
  const uncertain = ref(false);
  const error = ref('');
  const listError = ref('');
  const recorded = ref<null | PlatformRuleReview>(null);
  const gate = ref<null | PlatformRuleGateSnapshot>(null);
  const gateLoading = ref(false);
  const gateError = ref('');
  const dossier = ref<null | PlatformRuleReviewDossier>(null);
  const dossierLoading = ref(false);
  const dossierError = ref('');
  let epoch = 0;
  let candidateEpoch = 0;
  let reviewEpoch = 0;
  let gateEpoch = 0;
  let dossierEpoch = 0;
  let localRequestId = '';
  const requestId = computed(() =>
    typeof route.query.ruleReviewRequestId === 'string'
      ? route.query.ruleReviewRequestId
      : '',
  );
  const requestWorkspaceId = computed(() =>
    typeof route.query.ruleReviewWorkspaceId === 'string'
      ? route.query.ruleReviewWorkspaceId
      : '',
  );

  const canRecord = computed(() => {
    const currentScene = scene.value;
    const currentRule = rule.value;
    if (
      !canReview.value ||
      !currentScene ||
      !currentRule ||
      currentRule.status !== 'draft' ||
      !ID.test(workspaceId.value.trim()) ||
      !!requestId.value ||
      recording.value ||
      !reason.value.trim() ||
      reason.value.trim().length > 500 ||
      evidenceIds.value.length > 16 ||
      !evidenceIds.value.every((id) => ID.test(id))
    )
      return false;
    if (decision.value === 'needsEvidence') return true;
    return (
      !!offlineRunId.value &&
      !!controlledReceiptRunId.value &&
      ID.test(offlineRunId.value) &&
      ID.test(controlledReceiptRunId.value) &&
      evidence.value.some(
        (item) =>
          evidenceIds.value.includes(item.id) &&
          item.sourceType === 'officialDocument' &&
          !item.conflicts?.trim(),
      ) &&
      offlineRuns.value.some(
        (item) =>
          item.id === offlineRunId.value &&
          item.result.passed &&
          item.result.mediaChecked &&
          item.result.projectionChecked,
      ) &&
      receipts.value.some(
        (item) =>
          item.id === controlledReceiptRunId.value &&
          item.testGrantId &&
          item.evidence.deliveryAction === receiptAction.value &&
          item.evidence.receiptType === (receiptAction.value === 'handoff' ? 'handedOff' : receiptAction.value === 'submit' ? 'accepted' : 'draftSaved'),
      ) &&
      !!assessment.value.applicationScope?.trim() &&
      !!assessment.value.mediaBoundary?.trim() &&
      !!assessment.value.failureCases?.trim() &&
      !!assessment.value.deploymentCoverage?.trim() &&
      !assessment.value.openGaps?.trim() &&
      [
        assessment.value.applicationScope,
        assessment.value.mediaBoundary,
        assessment.value.failureCases,
        assessment.value.deploymentCoverage,
      ].every((text) => (text?.length ?? 0) <= 500)
    );
  });

  watch(
    () => [
      scene.value?.sceneKey,
      scene.value?.version,
      rule.value?.ruleBundleId,
      rule.value?.version,
      rule.value?.ruleHash,
      workspaceId.value,
    ],
    () => {
      epoch++;
      candidateEpoch++;
      reviewEpoch++;
      gateEpoch++;
      dossierEpoch++;
      evidence.value = [];
      offlineRuns.value = [];
      receipts.value = [];
      reviews.value = [];
      evidenceIds.value = [];
      offlineRunId.value = undefined;
      controlledReceiptRunId.value = undefined;
      recorded.value = null;
      gate.value = null;
      gateLoading.value = false;
      gateError.value = '';
      dossier.value = null;
      dossierLoading.value = false;
      dossierError.value = '';
      evidenceTotal.value = 0;
      offlineTotal.value = 0;
      receiptTotal.value = 0;
      reviewTotal.value = 0;
      error.value = '';
      listError.value = '';
      uncertain.value = !!requestId.value;
      loading.value = false;
      listing.value = false;
      recording.value = false;
      recovering.value = false;
    },
  );
  watch(
    () => [requestId.value, requestWorkspaceId.value],
    () => {
      if (localRequestId && requestId.value === localRequestId) return;
      epoch++;
      recorded.value = null;
      uncertain.value = !!requestId.value;
      error.value = '';
    },
    { immediate: true },
  );

  /** 按明确版本分页读取证据候选；切换页面清空旧页选中引用。 */
  async function loadEvidence(page: number) {
    if (!canRead.value || !scene.value || !rule.value || loading.value) return;
    const current = ++candidateEpoch;
    const scope = epoch;
    const currentScene = scene.value;
    const currentRule = rule.value;
    loading.value = true;
    listError.value = '';
    evidenceIds.value = [];
    try {
      const result = await listSocialPlatformEvidence({
        sceneKey: currentScene.sceneKey,
        page,
        pageSize: PAGE_SIZE,
      });
      if (current !== candidateEpoch || scope !== epoch) return;
      evidence.value = result.records.filter(
        (item) =>
          item.ruleBundleId === currentRule.ruleBundleId &&
          item.ruleHash === currentRule.ruleHash,
      );
      evidencePage.value = page;
      evidenceTotal.value = result.totalCount;
    } catch (cause) {
      if (current === candidateEpoch && scope === epoch)
        listError.value = errorText(cause);
    } finally {
      if (current === candidateEpoch && scope === epoch) loading.value = false;
    }
  }

  /** 同版本离线记录可供引用，服务端仍会重验检查范围和操作者分离。 */
  async function loadOffline(page: number) {
    if (!canRead.value || !scene.value || !rule.value || loading.value) return;
    const current = ++candidateEpoch;
    const scope = epoch;
    const currentRule = rule.value;
    const currentScene = scene.value;
    loading.value = true;
    listError.value = '';
    offlineRunId.value = undefined;
    try {
      const result = await listSocialPlatformRuleOfflineRuns({
        sceneKey: currentScene.sceneKey,
        ruleBundleId: currentRule.ruleBundleId,
        page,
        pageSize: PAGE_SIZE,
      });
      if (current !== candidateEpoch || scope !== epoch) return;
      offlineRuns.value = result.records.filter(
        (item) =>
          item.result.ruleHash === currentRule.ruleHash &&
          item.result.ruleVersion === currentRule.version &&
          item.result.sceneVersion === currentScene.version,
      );
      offlinePage.value = page;
      offlineTotal.value = result.totalCount;
    } catch (cause) {
      if (current === candidateEpoch && scope === epoch)
        listError.value = errorText(cause);
    } finally {
      if (current === candidateEpoch && scope === epoch) loading.value = false;
    }
  }

  /** 根据场景动作读取对应受控回执，不混用草稿和投稿受理证据。 */
  async function loadReceipts(page: number) {
    if (
      !canRead.value ||
      !scene.value ||
      !rule.value ||
      !ID.test(workspaceId.value.trim()) ||
      !['saveDraft', 'submit', 'handoff'].includes(scene.value.deliveryAction) ||
      loading.value
    )
      return;
    const current = ++candidateEpoch;
    const scope = epoch;
    const currentScene = scene.value;
    const currentRule = rule.value;
    const workspace = workspaceId.value.trim();
    loading.value = true;
    listError.value = '';
    controlledReceiptRunId.value = undefined;
    try {
      const query = {
        workspaceId: workspace,
        sceneKey: currentScene.sceneKey,
        ruleBundleId: currentRule.ruleBundleId,
        page,
        pageSize: PAGE_SIZE,
      };
      const result = currentScene.deliveryAction === 'handoff'
        ? await listPlatformControlledHandoffReceipts(query)
        : currentScene.deliveryAction === 'submit'
        ? await listPlatformControlledSubmissionReceipts(query)
        : await listPlatformControlledDraftReceipts(query);
      if (current !== candidateEpoch || scope !== epoch) return;
      receipts.value = result.records.filter(
        (item) =>
          item.workspaceId === workspace &&
          item.ruleHash === currentRule.ruleHash &&
          item.ruleVersion === currentRule.version &&
          item.sceneVersion === currentScene.version &&
          item.evidence.deliveryAction === currentScene.deliveryAction &&
          item.evidence.receiptType === (currentScene.deliveryAction === 'handoff' ? 'handedOff' : currentScene.deliveryAction === 'submit' ? 'accepted' : 'draftSaved'),
      );
      receiptPage.value = page;
      receiptTotal.value = result.totalCount;
    } catch (cause) {
      if (current === candidateEpoch && scope === epoch)
        listError.value = errorText(cause);
    } finally {
      if (current === candidateEpoch && scope === epoch) loading.value = false;
    }
  }

  /** 历史只读，不把过去的建议映射到当前规则或当前部署资格。 */
  async function loadReviews(page: number) {
    if (
      !canRead.value ||
      !scene.value ||
      !rule.value ||
      !ID.test(workspaceId.value.trim()) ||
      listing.value
    )
      return;
    const current = ++reviewEpoch;
    const scope = epoch;
    const currentScene = scene.value;
    const currentRule = rule.value;
    const workspace = workspaceId.value.trim();
    listing.value = true;
    listError.value = '';
    try {
      const result = await listPlatformRuleReviews({
        workspaceId: workspace,
        sceneKey: currentScene.sceneKey,
        ruleBundleId: currentRule.ruleBundleId,
        page,
        pageSize: PAGE_SIZE,
      });
      if (current !== reviewEpoch || scope !== epoch) return;
      if (
        result.records.some(
          (item) =>
            item.workspaceId !== workspace ||
            item.sceneKey !== currentScene.sceneKey ||
            item.ruleBundleId !== currentRule.ruleBundleId,
        )
      )
        throw new Error('评审历史与当前查询范围不一致。');
      reviews.value = result.records;
      reviewPage.value = page;
      reviewTotal.value = result.totalCount;
    } catch (cause) {
      if (current === reviewEpoch && scope === epoch)
        listError.value = errorText(cause);
    } finally {
      if (current === reviewEpoch && scope === epoch) listing.value = false;
    }
  }

  /** 显式读取当前证据复核；版本或空间变化时丢弃旧响应。 */
  async function loadGate() {
    const currentScene = scene.value;
    const currentRule = rule.value;
    const workspace = workspaceId.value.trim();
    if (!canRead.value || !currentScene || !currentRule || !ID.test(workspace))
      return;
    const request = ++gateEpoch;
    const scope = epoch;
    gateLoading.value = true;
    gateError.value = '';
    gate.value = null;
    try {
      const result = await getPlatformRuleGateSnapshot(
        workspace,
        currentScene.sceneKey,
        currentRule.ruleBundleId,
      );
      if (scope !== epoch || request !== gateEpoch) return;
      if (
        result.workspaceId !== workspace ||
        result.sceneKey !== currentScene.sceneKey ||
        result.ruleBundleId !== currentRule.ruleBundleId ||
        result.sceneVersion !== currentScene.version ||
        result.ruleVersion !== currentRule.version ||
        result.ruleHash !== currentRule.ruleHash
      )
        throw new Error('规则或场景版本已变化，请刷新页面后重新核对。');
      gate.value = result;
    } catch (cause) {
      if (scope === epoch && request === gateEpoch)
        gateError.value = errorText(cause);
    } finally {
      if (scope === epoch && request === gateEpoch)
        gateLoading.value = false;
    }
  }

  /** 审核中读取转移前原 CAS 的材料索引；版本切换时丢弃旧响应。 */
  async function loadDossier() {
    const currentScene = scene.value;
    const currentRule = rule.value;
    const workspace = workspaceId.value.trim();
    if (!canRead.value || !currentScene || !currentRule
      || currentRule.status !== 'inReview' || !ID.test(workspace)) return;
    const request = ++dossierEpoch;
    const scope = epoch;
    dossierLoading.value = true;
    dossierError.value = '';
    dossier.value = null;
    try {
      const result = await getPlatformRuleReviewDossier(
        workspace, currentScene.sceneKey, currentRule.ruleBundleId,
      );
      if (scope !== epoch || request !== dossierEpoch) return;
      if (result.transition.workspaceId !== workspace
        || result.transition.sceneKey !== currentScene.sceneKey
        || result.transition.ruleBundleId !== currentRule.ruleBundleId
        || result.currentRuleVersion !== currentRule.version
        || result.currentSceneVersion !== currentScene.version
        || result.currentRuleStatus !== currentRule.status)
        throw new Error('规则或场景版本已变化，请刷新页面后重新核对。');
      dossier.value = result;
    } catch (cause) {
      if (scope === epoch && request === dossierEpoch)
        dossierError.value = errorText(cause);
    } finally {
      if (scope === epoch && request === dossierEpoch)
        dossierLoading.value = false;
    }
  }

  /** 先保存原请求键；提交结果不明时只能读回，绝不另起请求。 */
  async function record() {
    const currentScene = scene.value;
    const currentRule = rule.value;
    if (!canRecord.value || !currentScene || !currentRule) return;
    const scope = epoch;
    const id = crypto.randomUUID();
    const workspace = workspaceId.value.trim();
    const payload = {
      requestId: id,
      workspaceId: workspace,
      sceneKey: currentScene.sceneKey,
      ruleBundleId: currentRule.ruleBundleId,
      expectedSceneVersion: currentScene.version,
      expectedRuleVersion: currentRule.version,
      expectedRuleHash: currentRule.ruleHash,
      decision: decision.value,
      offlineRunId: offlineRunId.value ?? null,
      controlledReceiptRunId: controlledReceiptRunId.value ?? null,
      evidenceIds: [...evidenceIds.value],
      assessment:
        decision.value === 'recommendApproval'
          ? { ...assessment.value, openGaps: null }
          : null,
      reason: reason.value.trim(),
    };
    localRequestId = id;
    recording.value = true;
    error.value = '';
    try {
      await router.replace({
        query: {
          ...route.query,
          ruleReviewRequestId: id,
          ruleReviewWorkspaceId: workspace,
        },
      });
      if (scope !== epoch || requestId.value !== id) return;
      const result = await recordPlatformRuleReview(payload);
      if (scope !== epoch || requestId.value !== id) return;
      if (
        result.requestId !== id ||
        result.decision !== payload.decision ||
        result.workspaceId !== workspace ||
        result.sceneKey !== currentScene.sceneKey ||
        result.ruleBundleId !== currentRule.ruleBundleId ||
        result.ruleHash !== currentRule.ruleHash ||
        result.ruleVersion !== currentRule.version ||
        result.sceneVersion !== currentScene.version
      )
        throw new Error('评审回执范围不一致，请用原请求键恢复。');
      recorded.value = result;
      uncertain.value = false;
      void loadReviews(1);
      void loadGate();
    } catch (cause) {
      if (scope === epoch) {
        error.value = errorText(cause);
        uncertain.value = !!requestId.value;
      }
    } finally {
      if (scope === epoch) recording.value = false;
      if (localRequestId === id) localRequestId = '';
    }
  }

  /** 原评审人只读恢复；查无结果仍保留键，避免在延迟提交时重复登记。 */
  async function recover() {
    const id = requestId.value;
    const workspace = requestWorkspaceId.value;
    if (
      !canRead.value ||
      recovering.value ||
      !REQUEST_ID.test(id) ||
      !ID.test(workspace)
    ) {
      error.value = '缺少有效的原请求键或 Workspace ID。';
      return;
    }
    const scope = epoch;
    recovering.value = true;
    error.value = '';
    try {
      const result = await getPlatformRuleReview(workspace, id);
      if (
        scope !== epoch ||
        requestId.value !== id ||
        requestWorkspaceId.value !== workspace
      )
        return;
      if (
        result.workspaceId !== workspace ||
        result.sceneKey !== scene.value?.sceneKey ||
        result.ruleBundleId !== rule.value?.ruleBundleId ||
        result.ruleHash !== rule.value?.ruleHash ||
        result.ruleVersion !== rule.value?.version ||
        result.sceneVersion !== scene.value?.version
      )
        throw new Error('原请求不属于当前场景和规则 CAS，请切回对应版本核对。');
      recorded.value = result;
      uncertain.value = false;
      void loadGate();
    } catch (cause) {
      if (scope === epoch) {
        error.value = errorText(cause);
        uncertain.value = true;
      }
    } finally {
      if (scope === epoch) recovering.value = false;
    }
  }

  /** 仅已核对且属于当前空间的原请求可以清除；不撤销服务端评审事实。 */
  async function clearResolvedRequest() {
    if (
      !recorded.value ||
      recorded.value.requestId !== requestId.value ||
      recorded.value.workspaceId !== requestWorkspaceId.value ||
      recording.value
    )
      return;
    await router.replace({
      query: {
        ...route.query,
        ruleReviewRequestId: undefined,
        ruleReviewWorkspaceId: undefined,
      },
    });
    recorded.value = null;
  }

  return {
    workspaceId, decision, offlineRunId, controlledReceiptRunId, receiptAction, evidenceIds,
    assessment, reason, evidence, offlineRuns, receipts, reviews,
    evidencePage, offlinePage, receiptPage, reviewPage,
    evidenceTotal, offlineTotal, receiptTotal, reviewTotal,
    loading, listing, recording, recovering, uncertain, error, listError,
    recorded, gate, gateLoading, gateError, dossier, dossierLoading, dossierError,
    requestId, requestWorkspaceId, canRecord,
    loadEvidence, loadOffline, loadReceipts, loadReviews,
    loadGate, loadDossier, record, recover, clearResolvedRequest,
  };
}
