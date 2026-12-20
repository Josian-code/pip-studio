import type { Ref } from 'vue';
import type {
  ControlledAction, PlatformControlledReviewReceipt, PlatformRule, SocialPlatformScene,
} from '../api/social-platform.api';

import { computed, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { readControlledReceipt, registerControlledReceipt } from '../api/social-platform.api';

const ID = /^[1-9][0-9]{0,18}$/;
const UUID = /^[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}$/;
const types = { saveDraft: 'draftSaved', handoff: 'handedOff', submit: 'accepted' };

export function useControlledReceiptRuntime(scene: Ref<null | SocialPlatformScene>, rule: Ref<null | PlatformRule>,
  canRead: Ref<boolean>, canEvidence: Ref<boolean>) {
  const route = useRoute();
  const router = useRouter();
  const workspace = ref('');
  const attempt = ref('');
  const grant = ref('');
  const reason = ref('');
  const error = ref('');
  const busy = ref(false);
  const saved = ref<null | PlatformControlledReviewReceipt>(null);
  const query = (key: string) => typeof route.query[key] === 'string' ? String(route.query[key]) : '';
  const requestId = computed(() => query('receiptRequestId'));
  const action = computed<ControlledAction | null>(() => {
    const kind = scene.value?.deliveryAction;
    return kind === 'submit' || kind === 'saveDraft' || kind === 'handoff' ? kind : null;
  });
  let epoch = 0;
  watch(() => [scene.value?.sceneKey, rule.value?.ruleBundleId, canRead.value, requestId.value], () => {
    epoch++;
    busy.value = false;
    saved.value = null;
    error.value = '';
    workspace.value = query('receiptWorkspace');
    attempt.value = query('receiptAttempt');
    grant.value = query('receiptGrant');
    reason.value = '';
  }, { immediate: true, flush: 'sync' });
  const valid = computed(() => [workspace.value, attempt.value, grant.value].every((id) => ID.test(id.trim())));
  const canRegister = computed(() => !!action.value && !!rule.value && canRead.value && canEvidence.value
    && !busy.value && !requestId.value && valid.value && !!reason.value.trim() && reason.value.trim().length <= 500);

  async function record(recover: boolean) {
    const selected = scene.value;
    const bundle = rule.value;
    const kind = action.value;
    if (!selected || !bundle || !kind || !valid.value || !canRead.value || busy.value
      || (recover ? !UUID.test(requestId.value) : !canRegister.value)) return;
    const request = recover ? requestId.value : crypto.randomUUID();
    const workspaceId = workspace.value.trim();
    const attemptId = attempt.value.trim();
    const testGrantId = grant.value.trim();
    const payload = { requestId: request, workspaceId, attemptId, testGrantId, reason: reason.value.trim(),
      sceneKey: selected.sceneKey, ruleBundleId: bundle.ruleBundleId, expectedSceneVersion: selected.version,
      expectedRuleVersion: bundle.version, expectedRuleHash: bundle.ruleHash };
    let scope = epoch;
    busy.value = true;
    error.value = '';
    try {
      if (!recover) {
        await router.replace({ query: { ...route.query, receiptRequestId: request, receiptWorkspace: workspaceId,
          receiptAttempt: attemptId, receiptGrant: testGrantId } });
        if (scope + 1 !== epoch || requestId.value !== request || !canEvidence.value
          || scene.value?.sceneKey !== selected.sceneKey || rule.value?.ruleBundleId !== bundle.ruleBundleId) return;
        scope = epoch;
        busy.value = true;
      }
      const value = recover ? await readControlledReceipt(kind, workspaceId, request)
        : await registerControlledReceipt(kind, payload);
      if (scope !== epoch || requestId.value !== request) return;
      if (value.workspaceId !== workspaceId || value.requestId !== request || value.sceneKey !== selected.sceneKey
        || value.ruleBundleId !== bundle.ruleBundleId || value.ruleHash !== bundle.ruleHash
        || value.testGrantId !== testGrantId || value.evidence.attemptId !== attemptId
        || value.evidence.deliveryAction !== kind || value.evidence.receiptType !== types[kind]) {
        throw new Error('登记结果与原资格、场景或执行记录不匹配，请核对原请求。');
      }
      saved.value = value;
    } catch (cause) {
      if (scope === epoch) error.value = cause instanceof Error ? cause.message : '登记结果暂不明确，请按原请求回查。';
    } finally {
      if (scope === epoch) busy.value = false;
    }
  }

  async function clear() {
    if (!saved.value || saved.value.requestId !== requestId.value || busy.value) return;
    await router.replace({ query: { ...route.query, receiptRequestId: undefined, receiptWorkspace: undefined,
      receiptAttempt: undefined, receiptGrant: undefined } });
  }
  return { action, workspace, attempt, grant, reason, error, busy, saved, requestId, canRegister, record, clear };
}
