import type {
  PlatformRule,
  PlatformRuleTestGrant,
  SocialPlatformScene,
} from '../api/social-platform.api';
import type { Ref } from 'vue';

import { useUserStore } from '@vben/stores';
import { computed, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { getPipFrontendBase } from '#/lib/pip-entry';

import {
  getPlatformRuleTestGrantByRequest,
  issuePlatformRuleTestGrant,
  listPlatformRuleTestGrants,
  revokePlatformRuleTestGrant,
} from '../api/social-platform.api';

const ID = /^[1-9][0-9]*$/;
const UUID = /^[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}$/;

function errorText(error: unknown) {
  return error instanceof Error ? error.message : '结果不明，请按原请求回查。';
}

function defaultValidUntil() {
  const value = new Date(Date.now() + 60 * 60 * 1000);
  const pad = (item: number) => String(item).padStart(2, '0');
  return `${value.getUTCFullYear()}-${pad(value.getUTCMonth() + 1)}-${pad(value.getUTCDate())}`
    + `T${pad(value.getUTCHours())}:${pad(value.getUTCMinutes())}:00`;
}

export function usePlatformTestGrantRuntime(
  scene: Ref<null | SocialPlatformScene>,
  rule: Ref<null | PlatformRule>,
  canRead: Ref<boolean>,
  canReview: Ref<boolean>,
) {
  const user = useUserStore();
  const route = useRoute();
  const router = useRouter();
  const workspaceId = ref('');
  const accountId = ref('');
  const bodyId = ref('');
  function testEntry(record: PlatformRuleTestGrant) {
    const current = scene.value;
    const draft = rule.value;
    if (!current || !draft || draft.status !== 'draft' || !canReview.value || !ID.test(bodyId.value.trim())
      || record.status !== 'issued' || !(Date.parse(`${record.validUntil}Z`) > Date.now())
      || record.operatorUserId !== user.userInfo?.userId || record.workspaceId !== workspaceId.value.trim()
      || record.platformKey !== current.platformKey || record.sceneKey !== current.sceneKey
      || record.deliveryAction !== current.deliveryAction || record.sceneVersion !== current.version
      || record.ruleBundleId !== draft.ruleBundleId || record.ruleVersion !== draft.version
      || record.ruleHash !== draft.ruleHash || record.adapterKey !== draft.spec.adapterKey) return '';
    const params = new URLSearchParams({ workspaceId: record.workspaceId, bodyId: bodyId.value.trim(),
      testGrantId: record.id, grantAccountId: record.platformAccountId, grantSceneKey: record.sceneKey });
    return `${getPipFrontendBase(import.meta.env.BASE_URL)}#/publish/plan?${params}`;
  }
  const validUntil = ref(defaultValidUntil());
  const reason = ref('');
  const grants = ref<PlatformRuleTestGrant[]>([]);
  const total = ref(0);
  const loading = ref(false);
  const submitting = ref(false);
  const recovering = ref(false);
  const revoking = ref(false);
  const error = ref('');
  const result = ref<null | PlatformRuleTestGrant>(null);
  let epoch = 0;

  const requestId = computed(() =>
    typeof route.query.testGrantRequestId === 'string'
      ? route.query.testGrantRequestId
      : '',
  );
  const requestWorkspaceId = computed(() =>
    typeof route.query.testGrantWorkspaceId === 'string'
      ? route.query.testGrantWorkspaceId
      : '',
  );

  watch(
    () => [scene.value?.sceneKey, rule.value?.ruleBundleId, workspaceId.value],
    () => {
      epoch++;
      result.value = null;
      grants.value = [];
      total.value = 0;
      bodyId.value = '';
      loading.value = false;
      error.value = '';
      if (canRead.value) void load();
    },
    { immediate: true },
  );

  const canIssue = computed(() =>
    canReview.value
    && !!scene.value
    && !!rule.value
    && rule.value.status === 'draft'
    && ID.test(workspaceId.value.trim())
    && ID.test(accountId.value.trim())
    && !!validUntil.value.trim()
    && !!reason.value.trim()
    && reason.value.trim().length <= 500
    && !requestId.value
    && !submitting.value,
  );

  async function load(page = 1) {
    const currentScene = scene.value;
    const currentRule = rule.value;
    const workspace = workspaceId.value.trim();
    if (!canRead.value || !currentScene || !currentRule
      || !ID.test(workspace) || loading.value) return;
    const scope = epoch;
    loading.value = true;
    error.value = '';
    try {
      const data = await listPlatformRuleTestGrants({
        workspaceId: workspace,
        sceneKey: currentScene.sceneKey,
        ruleBundleId: currentRule.ruleBundleId,
        page,
      });
      if (scope !== epoch) return;
      grants.value = data.records;
      total.value = data.totalCount;
    } catch (cause) {
      if (scope === epoch) error.value = errorText(cause);
    } finally {
      if (scope === epoch) loading.value = false;
    }
  }

  async function issue() {
    const currentScene = scene.value;
    const currentRule = rule.value;
    if (!canIssue.value || !currentScene || !currentRule) return;
    const id = crypto.randomUUID();
    const scope = epoch;
    submitting.value = true;
    error.value = '';
    try {
      await router.replace({
        query: {
          ...route.query,
          testGrantRequestId: id,
          testGrantWorkspaceId: workspaceId.value.trim(),
        },
      });
      if (scope !== epoch || requestId.value !== id) return;
      const value = await issuePlatformRuleTestGrant({
        requestId: id,
        workspaceId: workspaceId.value.trim(),
        platformAccountId: accountId.value.trim(),
        sceneKey: currentScene.sceneKey,
        ruleBundleId: currentRule.ruleBundleId,
        expectedSceneVersion: currentScene.version,
        expectedRuleVersion: currentRule.version,
        expectedRuleHash: currentRule.ruleHash,
        validUntil: validUntil.value.trim(),
        reason: reason.value.trim(),
      });
      if (scope !== epoch || value.requestId !== id
        || value.sceneKey !== currentScene.sceneKey
        || value.ruleBundleId !== currentRule.ruleBundleId)
        throw new Error('资格回执与当前规则不匹配。');
      result.value = value;
      await load();
    } catch (cause) {
      if (scope === epoch) error.value = errorText(cause);
    } finally {
      if (scope === epoch) submitting.value = false;
    }
  }

  async function recover() {
    const id = requestId.value;
    const workspace = requestWorkspaceId.value;
    if (!canRead.value || !UUID.test(id) || !ID.test(workspace) || recovering.value) return;
    const scope = epoch;
    recovering.value = true;
    error.value = '';
    try {
      const value = await getPlatformRuleTestGrantByRequest(workspace, id);
      if (scope !== epoch || requestId.value !== id) return;
      if (value.requestId !== id || value.workspaceId !== workspace
        || value.sceneKey !== scene.value?.sceneKey
        || value.ruleBundleId !== rule.value?.ruleBundleId)
        throw new Error('原资格请求不属于当前场景或规则。');
      result.value = value;
      await load();
    } catch (cause) {
      if (scope === epoch) error.value = errorText(cause);
    } finally {
      if (scope === epoch) recovering.value = false;
    }
  }

  async function revoke(grant: PlatformRuleTestGrant) {
    if (!canReview.value || revoking.value || grant.status !== 'issued'
      || !reason.value.trim()) return;
    revoking.value = true;
    error.value = '';
    try {
      const value = await revokePlatformRuleTestGrant({
        workspaceId: grant.workspaceId,
        grantId: grant.id,
        expectedVersion: grant.version,
        reason: reason.value.trim(),
      });
      if (value.id !== grant.id || value.status !== 'revoked')
        throw new Error('撤销回执与所选资格不匹配。');
      result.value = value;
      await load();
    } catch (cause) {
      error.value = errorText(cause);
    } finally {
      revoking.value = false;
    }
  }

  async function clearResolved() {
    if (!result.value || result.value.requestId !== requestId.value) return;
    await router.replace({
      query: {
        ...route.query,
        testGrantRequestId: undefined,
        testGrantWorkspaceId: undefined,
      },
    });
    result.value = null;
  }

  return {
    workspaceId, accountId, validUntil, reason, grants, total, bodyId, testEntry,
    loading, submitting, recovering, revoking, error, result,
    requestId, requestWorkspaceId, canIssue,
    load, issue, recover, revoke, clearResolved,
  };
}
