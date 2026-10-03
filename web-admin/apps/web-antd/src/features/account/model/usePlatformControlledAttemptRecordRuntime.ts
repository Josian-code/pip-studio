import type {
  PlatformControlledAttemptOutcomeRecord,
  PlatformRule,
  SocialPlatformScene,
} from '../api/social-platform.api';
import type { PublishControlledAttemptOutcome } from '#/features/publish';
import type { Ref } from 'vue';

import { computed, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';

import {
  getPlatformControlledAttemptOutcome,
  listPlatformControlledAttemptOutcomes,
  recordPlatformControlledAttemptOutcome,
} from '../api/social-platform.api';

/** 异常观察历史数据库物理分页容量。 */
const PAGE_SIZE = 20;
/** 原请求只接受服务端约定的小写 UUID。 */
const REQUEST_ID = /^[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}$/;
/** bigint 在浏览器中作为十进制字符串流转。 */
const ID = /^[1-9][0-9]*$/;

function errorText(error: unknown) {
  return error instanceof Error ? error.message : '请求失败，请核对后重试。';
}

/** 异常登记与成功草稿观察隔离；任何规则/空间/Attempt 切换都丢弃旧响应。 */
export function usePlatformControlledAttemptRecordRuntime(
  scene: Ref<null | SocialPlatformScene>,
  rule: Ref<null | PlatformRule>,
  canRead: Ref<boolean>,
  canEvidence: Ref<boolean>,
  workspaceId: Ref<string>,
  attemptId: Ref<string>,
  outcome: Ref<null | PublishControlledAttemptOutcome>,
) {
  const route = useRoute();
  const router = useRouter();
  const recorded = ref<null | PlatformControlledAttemptOutcomeRecord>(null);
  const records = ref<PlatformControlledAttemptOutcomeRecord[]>([]);
  const page = ref(1);
  const total = ref(0);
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
    typeof route.query.controlledOutcomeRequestId === 'string'
      ? route.query.controlledOutcomeRequestId
      : '',
  );
  const requestWorkspaceId = computed(() =>
    typeof route.query.controlledOutcomeWorkspaceId === 'string'
      ? route.query.controlledOutcomeWorkspaceId
      : '',
  );
  const canRecord = computed(
    () =>
      canEvidence.value &&
      !requestId.value &&
      !recording.value &&
      !recovering.value &&
      !!scene.value &&
      !!rule.value &&
      !!outcome.value &&
      outcome.value.workspaceId === workspaceId.value.trim() &&
      outcome.value.attemptId === attemptId.value.trim() &&
      outcome.value.sceneKey === scene.value.sceneKey &&
      outcome.value.platformKey === scene.value.platformKey &&
      outcome.value.ruleBundleId === rule.value.ruleBundleId &&
      outcome.value.ruleHash === rule.value.ruleHash,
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
      recorded.value = null;
      records.value = [];
      page.value = 1;
      total.value = 0;
      recording.value = false;
      recovering.value = false;
      listing.value = false;
      uncertain.value = !!requestId.value;
      error.value = '';
      historyError.value = '';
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
      recorded.value = null;
      recording.value = false;
      recovering.value = false;
      uncertain.value = !!requestId.value;
      error.value = '';
    },
    { immediate: true },
  );

  /** 在 POST 前持久化请求键；不明响应只允许按原键查询，避免重复登记。 */
  async function record() {
    const currentScene = scene.value;
    const currentRule = rule.value;
    const inspected = outcome.value;
    if (!canRecord.value || !currentScene || !currentRule || !inspected) return;
    const scope = epoch;
    const id = crypto.randomUUID();
    error.value = '';
    uncertain.value = false;
    recording.value = true;
    localRequestId = id;
    localWorkspaceId = inspected.workspaceId;
    let submitted = false;
    try {
      await router.replace({
        query: {
          ...route.query,
          controlledOutcomeRequestId: id,
          controlledOutcomeWorkspaceId: inspected.workspaceId,
        },
      });
      if (scope !== epoch || requestId.value !== id) return;
      submitted = true;
      const result = await recordPlatformControlledAttemptOutcome({
        requestId: id,
        workspaceId: inspected.workspaceId,
        attemptId: inspected.attemptId,
        sceneKey: currentScene.sceneKey,
        ruleBundleId: currentRule.ruleBundleId,
        expectedSceneVersion: currentScene.version,
        expectedRuleVersion: currentRule.version,
        expectedRuleHash: currentRule.ruleHash,
      });
      if (scope !== epoch || requestId.value !== id) return;
      if (
        result.requestId !== id ||
        result.workspaceId !== inspected.workspaceId ||
        result.sceneKey !== currentScene.sceneKey ||
        result.sceneVersion !== currentScene.version ||
        result.ruleBundleId !== currentRule.ruleBundleId ||
        result.ruleVersion !== currentRule.version ||
        result.ruleHash !== currentRule.ruleHash ||
        result.outcome.attemptId !== inspected.attemptId ||
        result.outcome.observationReceiptId !== inspected.observationReceiptId
      )
        throw new Error('登记结果与原核对不一致，请按原请求键恢复。');
      recorded.value = result;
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

  /** 原登记者只读恢复；查无结果时保留原键，不能盲目创建新请求。 */
  async function recover() {
    const id = requestId.value;
    const workspace = requestWorkspaceId.value;
    const scope = epoch;
    if (!canRead.value || recovering.value || !REQUEST_ID.test(id) || !ID.test(workspace)) {
      error.value = '缺少可恢复的原请求键及 Workspace ID。';
      return;
    }
    recovering.value = true;
    error.value = '';
    try {
      const result = await getPlatformControlledAttemptOutcome(workspace, id);
      if (scope !== epoch || requestId.value !== id || requestWorkspaceId.value !== workspace)
        return;
      if (
        result.requestId !== id ||
        result.workspaceId !== workspace ||
        result.outcome.workspaceId !== workspace ||
        result.sceneKey !== scene.value?.sceneKey ||
        result.sceneVersion !== scene.value?.version ||
        result.ruleBundleId !== rule.value?.ruleBundleId ||
        result.ruleVersion !== rule.value?.version ||
        result.ruleHash !== rule.value?.ruleHash
      )
        throw new Error('原请求不属于当前场景或规则版本，请回到对应版本核对。');
      recorded.value = result;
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

  /** 已核对原请求后显式开始下一条观察；不修改任何原记录。 */
  async function clearResolvedRequest() {
    if (!recorded.value || !requestId.value || recording.value) return;
    await router.replace({
      query: {
        ...route.query,
        controlledOutcomeRequestId: undefined,
        controlledOutcomeWorkspaceId: undefined,
      },
    });
    recorded.value = null;
    error.value = '';
  }

  /** 只读枚举一个 Workspace 和规则版本的异常内部观察。 */
  async function loadPage(nextPage: number) {
    const currentScene = scene.value;
    const currentRule = rule.value;
    if (!canRead.value || !currentScene || !currentRule || !ID.test(workspaceId.value.trim()))
      return;
    const scope = epoch;
    listing.value = true;
    historyError.value = '';
    try {
      const result = await listPlatformControlledAttemptOutcomes({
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
            item.workspaceId !== workspaceId.value.trim() ||
            item.sceneKey !== currentScene.sceneKey ||
            item.ruleBundleId !== currentRule.ruleBundleId ||
            item.ruleHash !== currentRule.ruleHash,
        )
      )
        throw new Error('异常历史与查询的空间或规则版本不一致，请重新读取。');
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
    recorded,
    records,
    page,
    total,
    recording,
    recovering,
    listing,
    uncertain,
    error,
    historyError,
    requestId,
    requestWorkspaceId,
    canRecord,
    record,
    recover,
    clearResolvedRequest,
    loadPage,
  };
}
