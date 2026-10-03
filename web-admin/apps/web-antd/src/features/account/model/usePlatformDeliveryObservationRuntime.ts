import type {
  PlatformDeliveryObservation,
  SocialPlatformScene,
  PlatformRule,
} from '../api/social-platform.api';
import type {
  PublishControlledAttemptOutcome,
  PublishDeliveryEvidence,
} from '#/features/publish';

import type { Ref } from 'vue';

import { computed, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';

import {
  inspectPublishControlledAttemptOutcome,
  inspectPublishDeliveryEvidence,
} from '#/features/publish';

import {
  getPlatformDeliveryObservation,
  listPlatformDeliveryObservations,
  recordPlatformDeliveryObservation,
} from '../api/social-platform.api';

/** 观察历史物理分页容量；与后端单页上限一致。 */
const PAGE_SIZE = 20;
/** 原请求键为服务端校验的小写 UUID。 */
const REQUEST_ID = /^[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}$/;
/** 后端 bigint 始终作为十进制字符串，避免浏览器数值精度损失。 */
const ID = /^[1-9][0-9]*$/;

function errorText(error: unknown) {
  return error instanceof Error ? error.message : '请求失败，请核对后重试。';
}

/** 只读核验与追加观察分开，临时输入和旧响应不得跨场景/规则/空间复用。 */
export function usePlatformDeliveryObservationRuntime(
  scene: Ref<null | SocialPlatformScene>,
  rule: Ref<null | PlatformRule>,
  canRead: Ref<boolean>,
  canEvidence: Ref<boolean>,
) {
  const route = useRoute();
  const router = useRouter();
  const workspaceId = ref('');
  const attemptId = ref('');
  const inspected = ref<null | PublishDeliveryEvidence>(null);
  const outcome = ref<null | PublishControlledAttemptOutcome>(null);
  const observation = ref<null | PlatformDeliveryObservation>(null);
  const records = ref<PlatformDeliveryObservation[]>([]);
  const page = ref(1);
  const total = ref(0);
  const inspecting = ref(false);
  const inspectingOutcome = ref(false);
  const recording = ref(false);
  const recovering = ref(false);
  const listing = ref(false);
  const uncertain = ref(false);
  const error = ref('');
  const historyError = ref('');
  let epoch = 0;
  let localRequestId = '';
  let localWorkspaceId = '';
  const requestId = computed(() =>
    typeof route.query.deliveryObservationRequestId === 'string'
      ? route.query.deliveryObservationRequestId
      : '',
  );
  const requestWorkspaceId = computed(() =>
    typeof route.query.deliveryObservationWorkspaceId === 'string'
      ? route.query.deliveryObservationWorkspaceId
      : '',
  );
  const canInspect = computed(
    () =>
      canRead.value &&
      !!scene.value &&
      !!rule.value &&
      ID.test(workspaceId.value.trim()) &&
      ID.test(attemptId.value.trim()) &&
      !inspecting.value &&
      !inspectingOutcome.value &&
      !recording.value,
  );
  const canInspectOutcome = computed(
    () =>
      canRead.value &&
      !!scene.value &&
      !!rule.value &&
      ID.test(workspaceId.value.trim()) &&
      ID.test(attemptId.value.trim()) &&
      !inspecting.value &&
      !inspectingOutcome.value &&
      !recording.value,
  );
  const canRecord = computed(
    () =>
      canEvidence.value &&
      !requestId.value &&
      !recording.value &&
      !!scene.value &&
      !!rule.value &&
      !!inspected.value &&
      inspected.value.workspaceId === workspaceId.value.trim() &&
      inspected.value.attemptId === attemptId.value.trim() &&
      inspected.value.sceneKey === scene.value.sceneKey &&
      inspected.value.platformKey === scene.value.platformKey &&
      inspected.value.ruleBundleId === rule.value.ruleBundleId &&
      inspected.value.ruleHash === rule.value.ruleHash,
  );

  watch(
    () => [
      scene.value?.sceneKey,
      scene.value?.version,
      rule.value?.ruleBundleId,
      rule.value?.version,
      rule.value?.ruleHash,
      workspaceId.value,
      attemptId.value,
    ],
    () => {
      epoch++;
      inspected.value = null;
      outcome.value = null;
      observation.value = null;
      records.value = [];
      page.value = 1;
      total.value = 0;
      error.value = '';
      historyError.value = '';
      inspecting.value = false;
      inspectingOutcome.value = false;
      recording.value = false;
      listing.value = false;
      recovering.value = false;
      uncertain.value = !!requestId.value;
    },
  );

  watch(
    () => [requestId.value, requestWorkspaceId.value],
    () => {
      if (
        localRequestId &&
        requestId.value === localRequestId &&
        requestWorkspaceId.value === localWorkspaceId
      )
        return;
      localRequestId = '';
      localWorkspaceId = '';
      epoch++;
      inspected.value = null;
      outcome.value = null;
      observation.value = null;
      inspecting.value = false;
      inspectingOutcome.value = false;
      recording.value = false;
      recovering.value = false;
      uncertain.value = !!requestId.value;
      error.value = '';
    },
    { immediate: true },
  );

  /** 只读核验已有草稿事实；失败不会创建验证记录或平台动作。 */
  async function inspect() {
    const currentScene = scene.value;
    const currentRule = rule.value;
    if (!canInspect.value || !currentScene || !currentRule) return;
    const scope = ++epoch;
    error.value = '';
    inspected.value = null;
    outcome.value = null;
    inspecting.value = true;
    try {
      const result = await inspectPublishDeliveryEvidence({
        workspaceId: workspaceId.value.trim(),
        attemptId: attemptId.value.trim(),
        ruleBundleId: currentRule.ruleBundleId,
        expectedRuleHash: currentRule.ruleHash,
      });
      if (scope !== epoch) return;
      if (
        result.workspaceId !== workspaceId.value.trim() ||
        result.attemptId !== attemptId.value.trim() ||
        result.sceneKey !== currentScene.sceneKey ||
        result.platformKey !== currentScene.platformKey ||
        result.ruleBundleId !== currentRule.ruleBundleId ||
        result.ruleHash !== currentRule.ruleHash ||
        scene.value?.version !== currentScene.version ||
        rule.value?.version !== currentRule.version
      )
        throw new Error('核验结果与当前场景或输入不一致，请重新读取。');
      inspected.value = result;
    } catch (cause) {
      if (scope === epoch) error.value = errorText(cause);
    } finally {
      if (scope === epoch) inspecting.value = false;
    }
  }

  /** 查询受控异常事实；与成功草稿登记分开，旧响应不可跨场景或空间复用。 */
  async function inspectOutcome() {
    const currentScene = scene.value;
    const currentRule = rule.value;
    if (!canInspectOutcome.value || !currentScene || !currentRule) return;
    const scope = ++epoch;
    error.value = '';
    inspected.value = null;
    outcome.value = null;
    inspectingOutcome.value = true;
    try {
      const result = await inspectPublishControlledAttemptOutcome({
        workspaceId: workspaceId.value.trim(),
        attemptId: attemptId.value.trim(),
        ruleBundleId: currentRule.ruleBundleId,
        expectedRuleHash: currentRule.ruleHash,
      });
      if (scope !== epoch) return;
      if (
        result.workspaceId !== workspaceId.value.trim() ||
        result.attemptId !== attemptId.value.trim() ||
        result.sceneKey !== currentScene.sceneKey ||
        result.platformKey !== currentScene.platformKey ||
        result.ruleBundleId !== currentRule.ruleBundleId ||
        result.ruleHash !== currentRule.ruleHash ||
        scene.value?.version !== currentScene.version ||
        rule.value?.version !== currentRule.version
      )
        throw new Error('异常核对结果与当前场景或输入不一致，请重新读取。');
      outcome.value = result;
    } catch (cause) {
      if (scope === epoch) error.value = errorText(cause);
    } finally {
      if (scope === epoch) inspectingOutcome.value = false;
    }
  }

  /** 登记观察前将原请求键持久到路由；响应丢失时只读恢复，不重复 POST。 */
  async function record() {
    const currentScene = scene.value;
    const currentRule = rule.value;
    const evidence = inspected.value;
    if (!canRecord.value || !currentScene || !currentRule || !evidence) return;
    const scope = epoch;
    const id = crypto.randomUUID();
    error.value = '';
    uncertain.value = false;
    recording.value = true;
    localRequestId = id;
    localWorkspaceId = evidence.workspaceId;
    let submitted = false;
    try {
      await router.replace({
        query: {
          ...route.query,
          deliveryObservationRequestId: id,
          deliveryObservationWorkspaceId: evidence.workspaceId,
        },
      });
      if (scope !== epoch || requestId.value !== id) return;
      submitted = true;
      const result = await recordPlatformDeliveryObservation({
        requestId: id,
        workspaceId: evidence.workspaceId,
        attemptId: evidence.attemptId,
        sceneKey: currentScene.sceneKey,
        ruleBundleId: currentRule.ruleBundleId,
        expectedSceneVersion: currentScene.version,
        expectedRuleVersion: currentRule.version,
        expectedRuleHash: currentRule.ruleHash,
      });
      if (scope !== epoch || requestId.value !== id) return;
      if (
        result.requestId !== id ||
        result.sceneKey !== currentScene.sceneKey ||
        result.ruleBundleId !== currentRule.ruleBundleId ||
        result.ruleHash !== currentRule.ruleHash ||
        result.evidence.receiptId !== evidence.receiptId
      )
        throw new Error('登记回执与核验事实不一致，请用原请求键恢复。');
      observation.value = result;
      uncertain.value = false;
      void loadPage(1);
    } catch (cause) {
      if (scope === epoch) {
        error.value = errorText(cause);
        uncertain.value = submitted;
      }
    } finally {
      if (scope === epoch) recording.value = false;
      if (localRequestId === id && requestId.value !== id) {
        localRequestId = '';
        localWorkspaceId = '';
      }
    }
  }

  /** 恢复路由中的原管理员请求；查无结果仍保留原键，避免误登记第二次。 */
  async function recover() {
    const id = requestId.value;
    const workspace = requestWorkspaceId.value;
    const scope = epoch;
    if (
      !canRead.value ||
      recovering.value ||
      !REQUEST_ID.test(id) ||
      !ID.test(workspace)
    ) {
      error.value = '缺少可恢复的原请求键及 Workspace ID。';
      return;
    }
    recovering.value = true;
    error.value = '';
    try {
      const result = await getPlatformDeliveryObservation(
        workspace,
        id,
      );
      if (
        scope !== epoch ||
        requestId.value !== id ||
        requestWorkspaceId.value !== workspace
      )
        return;
      if (
        result.requestId !== id ||
        result.evidence.workspaceId !== workspace ||
        result.sceneKey !== scene.value?.sceneKey ||
        result.ruleBundleId !== rule.value?.ruleBundleId ||
        result.ruleHash !== rule.value?.ruleHash ||
        result.ruleVersion !== rule.value?.version ||
        result.sceneVersion !== scene.value?.version
      ) {
        throw new Error('原请求不属于当前场景或规则版本，请回到对应版本核对。');
      }
      observation.value = result;
      uncertain.value = false;
    } catch (cause) {
      if (scope === epoch) {
        error.value = errorText(cause);
        uncertain.value = true;
      }
    } finally {
      if (scope === epoch) recovering.value = false;
    }
  }

  /** 当前管理员已确认原请求结果后，才允许创建下一个观察意图。 */
  async function clearResolvedRequest() {
    if (!observation.value || !requestId.value || recording.value) return;
    await router.replace({
      query: {
        ...route.query,
        deliveryObservationRequestId: undefined,
        deliveryObservationWorkspaceId: undefined,
      },
    });
    observation.value = null;
    inspected.value = null;
    error.value = '';
  }

  /** 一次只枚举明确空间、场景、规则版本的脱敏观察。 */
  async function loadPage(nextPage: number) {
    const currentScene = scene.value;
    const currentRule = rule.value;
    if (
      !canRead.value ||
      !currentScene ||
      !currentRule ||
      !ID.test(workspaceId.value.trim())
    )
      return;
    const scope = epoch;
    listing.value = true;
    historyError.value = '';
    try {
      const result = await listPlatformDeliveryObservations({
        workspaceId: workspaceId.value.trim(),
        sceneKey: currentScene.sceneKey,
        ruleBundleId: currentRule.ruleBundleId,
        page: nextPage,
        pageSize: PAGE_SIZE,
      });
      if (scope !== epoch) return;
      if (
        result.records.some(
          (item) =>
            item.sceneKey !== currentScene.sceneKey ||
            item.ruleBundleId !== currentRule.ruleBundleId ||
            item.evidence.workspaceId !== workspaceId.value.trim(),
        )
      ) {
        throw new Error('观察历史与查询空间不一致，请重新读取。');
      }
      records.value = result.records;
      page.value = nextPage;
      total.value = result.totalCount;
    } catch (cause) {
      if (scope === epoch) historyError.value = errorText(cause);
    } finally {
      if (scope === epoch) listing.value = false;
    }
  }

  return {
    workspaceId,
    attemptId,
    inspected,
    outcome,
    observation,
    records,
    page,
    total,
    inspecting,
    inspectingOutcome,
    recording,
    recovering,
    listing,
    uncertain,
    error,
    historyError,
    requestId,
    requestWorkspaceId,
    canInspect,
    canInspectOutcome,
    canRecord,
    inspect,
    inspectOutcome,
    record,
    recover,
    clearResolvedRequest,
    loadPage,
  };
}
