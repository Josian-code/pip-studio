import type { AdminBatchPreview, AdminRecoveryProgress } from '../../api';

import { useTimeoutPoll } from '@vueuse/core';
import { computed, onActivated, onBeforeUnmount, onDeactivated, onMounted, ref } from 'vue';
import { useRouter } from 'vue-router';

import { getLatestAdminRecovery, previewAdminBatch, submitAdminBatch } from '../../api';

export function useAdminChannelRecovery() {
  const router = useRouter();
  const open = ref(false);
  const loading = ref(false);
  const submitting = ref(false);
  const error = ref('');
  const preview = ref<AdminBatchPreview>();
  const progress = ref<AdminRecoveryProgress>();
  const checking = ref(true);
  const statusError = ref(false);
  const verifyIt = ref(false);
  const reason = ref('');
  const canSubmit = computed(() => !!preview.value?.eligibleCount &&
    (!verifyIt.value || !!reason.value.trim()) && !loading.value && !progress.value?.active);
  let request = 0;
  let idempotencyKey = '';
  let visible = false;
  let checkId = 0;

  function viewProgress() {
    if (progress.value?.jobId) {
      return router.push(`/admin/inspiration/news/batches/${progress.value.jobId}`);
    }
  }

  async function checkProgress() {
    if (open.value || submitting.value) return;
    const current = ++checkId;
    try {
      const result = await getLatestAdminRecovery();
      if (current !== checkId) return;
      progress.value = result;
      statusError.value = false;
    } catch {
      if (current === checkId) statusError.value = true;
    } finally {
      if (current === checkId) checking.value = false;
    }
  }

  const polling = useTimeoutPoll(async () => {
    if (visible && !checking.value && document.visibilityState === 'visible') await checkProgress();
  }, () => progress.value?.active ? 3000 : 15_000, { immediate: false });

  function resume() {
    if (visible) return;
    visible = true;
    checking.value = true;
    void checkProgress().then(() => {
      if (visible) polling.resume();
    });
  }

  function pause() {
    visible = false;
    close();
    checkId++;
    request++;
    polling.pause();
  }

  onMounted(resume);
  onActivated(resume);
  onDeactivated(pause);
  onBeforeUnmount(pause);

  async function start() {
    if (open.value || submitting.value || checking.value) return;
    if (progress.value?.active) return viewProgress();
    checking.value = true;
    await checkProgress();
    if (!visible || statusError.value) return;
    if (progress.value?.active) return viewProgress();
    verifyIt.value = false;
    reason.value = '';
    open.value = true;
    await refresh();
  }

  function close() {
    if (submitting.value) return;
    request++;
    open.value = false;
    preview.value = undefined;
  }

  async function refresh() {
    if (!open.value || submitting.value) return;
    const current = ++request;
    preview.value = undefined;
    loading.value = true;
    error.value = '';
    try {
      const result = await previewAdminBatch({
        action: 'recover_channels',
        verifyIt: verifyIt.value,
      });
      if (current !== request) return;
      preview.value = result;
      if (!result.pendingItCount) verifyIt.value = false;
      idempotencyKey = globalThis.crypto?.randomUUID?.() || `recover-${Date.now()}-${Math.random()}`;
    } catch (failure) {
      if (current === request) {
        error.value = failure instanceof Error ? failure.message : '恢复范围加载失败';
      }
    } finally {
      if (current === request) loading.value = false;
    }
  }

  async function submit() {
    const snapshot = preview.value;
    if (!open.value || !snapshot || !canSubmit.value || submitting.value) return;
    submitting.value = true;
    error.value = '';
    try {
      const result = await submitAdminBatch({
        previewToken: snapshot.previewToken,
        idempotencyKey,
        reason: verifyIt.value ? reason.value.trim() : '运营批量检查并恢复异常渠道',
      });
      if (!result.accepted || !result.jobId) throw new Error(result.message || '恢复任务未受理');
      checkId++;
      open.value = false;
      progress.value = { active: true, jobId: String(result.jobId), total: result.matchedCount || 0,
        queued: 0, running: 0, failed: 0, recovered: 0, skipped: 0 };
      await viewProgress();
    } catch (failure) {
      error.value = failure instanceof Error ? failure.message : '恢复任务提交失败';
    } finally {
      submitting.value = false;
    }
  }

  return { open, loading, submitting, error, preview, progress, checking, statusError,
    verifyIt, reason, canSubmit, start, refresh, close, submit, viewProgress };
}
