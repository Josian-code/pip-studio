<script setup lang="ts">
import { computed, watch } from "vue";
import { KeyRound, Link2, RefreshCw, ShieldCheck, Unplug } from "lucide-vue-next";
import { AppAlert, AppButton, AppFormItem, AppInputPassword, AppModal, AppSelect, AppTooltip } from "@/shared/ui";
import type { AccountSnapshotQuery } from "../api";
import {
  ACCOUNT_SECRET_MAX_LENGTH,
  CONNECTION_ACTIONS,
  useAccountConnectionRuntime,
} from "../model/runtime/useAccountConnectionRuntime";

const props = defineProps<{
  workspaceId: string | number | null;
  accountId: string | number | null;
  reportedIdentity: string;
  secretDraft?: string;
  disabled?: boolean;
}>();
const emit = defineEmits<{ changed: []; "identity-locked": [value: boolean] }>();
const target = computed<AccountSnapshotQuery | null>(() => props.workspaceId && props.accountId
  ? { workspaceId: String(props.workspaceId), accountId: String(props.accountId) } : null);
const runtime = useAccountConnectionRuntime({
  target: () => target.value,
  disabled: () => Boolean(props.disabled),
  reportedIdentity: () => props.reportedIdentity,
  onChanged: () => emit("changed"),
});
const {
  state, pending, loading, busy, error, actionError, secret, job, trackingPaused,
  actionsDisabled, inputDisabled, identityChanged, identityLocked, canProbe, canReplace, canDisconnect,
  begin, close, reject, submit, reload, resumeTracking, confirmationOpen, canReject,
  selectedSceneKey, optionGroups, selectionNeeded, optionsLoading, optionsError, hasMoreOptions, loadOptions,
  recovery, recoverOperation,
} = runtime;
const modalOpen = computed({ get: () => confirmationOpen.value, set: (value) => { if (!value) close(); } });
const actionMeta = computed(() => pending.value ? CONNECTION_ACTIONS[pending.value.kind] : CONNECTION_ACTIONS.verify);
/** 存储状态与授权状态分开表达。 */
const storageLabels = {
  missing: "未配置 Secret", legacy: "历史存储待迁移", encrypted: "已加密存储",
  keyUnavailable: "存储密钥不可用", unavailable: "存储不可用",
} as const;
const connectionLabel = computed(() => {
  if (!state.value) return "状态未读取";
  if (state.value.account.authStatus === "revoked") return "已在 Pip Studio 断开";
  if (state.value.credentialCurrentlyValid) return "凭据检查有效";
  if (state.value.verifiedAt) return "检查证据已过期";
  return "尚未检查";
});
const jobLabel = computed(() => {
  switch (job.value?.status) {
    case "queued": return "等待检查";
    case "running": return "正在检查";
    case "completed": return "检查任务已完成";
    case "failed": return "检查任务失败，请查看任务详情";
    case "canceled": return "检查任务已取消";
    default: return "正在读取任务状态";
  }
});
watch(identityLocked, (value) => emit("identity-locked", value), { immediate: true });
watch(
  [() => props.secretDraft, () => confirmationOpen.value],
  ([draft, open]) => {
    const value = String(draft || "").trim();
    if (open && value && value !== "***" && !secret.value) {
      secret.value = value;
    }
  }
);
</script>

<template>
  <section class="account-connection-panel" aria-label="账号连接" :aria-busy="loading || busy">
    <div class="account-connection-head">
      <strong>账号连接</strong>
      <AppTooltip title="刷新连接状态">
        <AppButton size="small" type="text" aria-label="刷新连接状态" :disabled="!target || busy || loading" @click="reload">
          <RefreshCw :size="16" aria-hidden="true" />
        </AppButton>
      </AppTooltip>
    </div>
    <p v-if="!target">账号资料保存后可配置连接。</p>
    <p v-else-if="loading && !state">正在读取连接状态</p>
    <template v-if="state">
      <dl>
        <div><dt>{{ state.account.platformKey === "wechat_mp" ? "AppID" : "平台账号标识" }}</dt>
          <dd>{{ state.account.externalAccountId || "未填写" }}</dd></div>
        <div><dt>凭据存储</dt><dd>{{ storageLabels[state.credential.storageStatus] }}</dd></div>
        <div><dt>连接检查</dt><dd>{{ connectionLabel }}</dd></div>
      </dl>
      <AppFormItem v-if="selectionNeeded" label="本次连接方案">
        <AppSelect v-model:value="selectedSceneKey" :options="optionGroups" :loading="optionsLoading"
          :disabled="actionsDisabled || Boolean(pending) || Boolean(recovery)" placeholder="选择连接方案" />
      </AppFormItem>
      <AppButton v-if="hasMoreOptions" size="small" :loading="optionsLoading" :disabled="busy" @click="loadOptions(false)">
        更多连接方案
      </AppButton>
      <AppAlert v-if="optionsError" type="warning" show-icon :message="optionsError" />
      <AppButton v-if="optionsError" size="small" :disabled="optionsLoading || busy" @click="loadOptions(true)">重新读取方案</AppButton>
      <AppButton v-if="recovery && !confirmationOpen" :loading="busy" @click="recoverOperation">核对原操作</AppButton>
      <div class="account-connection-actions">
        <AppButton :disabled="actionsDisabled || !canReplace" @click="begin('replace')">
          <template #icon><KeyRound :size="16" /></template>
          {{ state.account.credentialConfigured ? "更换 Secret" : "配置 Secret" }}
        </AppButton>
        <AppButton v-if="canProbe" :disabled="actionsDisabled" @click="begin(state.verifiedAt ? 'refresh' : 'verify')">
          <template #icon><Link2 :size="16" /></template>
          {{ state.verifiedAt ? "重新检查" : "检查连接" }}
        </AppButton>
        <AppButton v-if="state.credential.storageStatus === 'legacy'" :disabled="actionsDisabled" @click="begin('migrate')">
          <template #icon><ShieldCheck :size="16" /></template>
          迁移加密存储
        </AppButton>
        <AppButton v-if="state.credential.storageStatus === 'encrypted'" :disabled="actionsDisabled" @click="begin('rotate')">
          <template #icon><ShieldCheck :size="16" /></template>
          更新存储加密
        </AppButton>
        <AppButton v-if="canDisconnect" danger :disabled="actionsDisabled" @click="begin('disconnect')">
          <template #icon><Unplug :size="16" /></template>
          断开连接
        </AppButton>
      </div>
    </template>
    <div v-if="job" class="account-connection-task" role="status">
      <span>{{ jobLabel }}</span>
      <AppButton v-if="trackingPaused" size="small" @click="resumeTracking">继续读取结果</AppButton>
      <RouterLink :to="{ path: '/tasks/detail', query: { jobId: job.jobId, workspaceId: props.workspaceId } }">查看任务</RouterLink>
    </div>
    <AppAlert v-if="error" type="warning" show-icon :message="error" />
    <AppAlert v-if="identityChanged" type="info" show-icon :message="`${state?.account.platformKey === 'wechat_mp' ? 'AppID' : '平台账号标识'} 已修改，账号资料尚未保存。`" />
    <AppModal
      :open="modalOpen"
      :title="actionMeta.title"
      :description="actionMeta.description"
      size="md"
      :closable="!busy"
      :mask-closable="!busy"
      @update:open="modalOpen = $event"
    >
      <div class="account-connection-confirm-target">
        {{ state?.account.platformKey === "wechat_mp" ? "AppID" : "平台账号标识" }}：{{ pending?.externalIdentity }}
      </div>
      <p v-if="pending?.target?.sceneKey">本次方案：{{ pending.target.sceneKey }}</p>
      <AppAlert v-if="pending?.target?.bootstrapValidUntil" type="info" show-icon
        :message="`候选连接检查截止：${pending.target.bootstrapValidUntil} UTC；不授予发布权限。`" />
      <AppFormItem v-if="pending?.kind === 'replace'" label="本次 Secret">
        <AppInputPassword
          v-model:value="secret"
          autocomplete="new-password"
          :maxlength="ACCOUNT_SECRET_MAX_LENGTH"
          :disabled="busy"
          aria-label="本次要保存的 Secret"
        />
      </AppFormItem>
      <AppAlert v-if="actionError" type="warning" show-icon :message="actionError" />
      <template #footer>
        <AppButton :disabled="busy" @click="close">返回</AppButton>
        <AppButton v-if="canReject" :disabled="busy" danger @click="reject">取消本次操作</AppButton>
        <AppButton type="primary" :danger="pending?.kind === 'disconnect'" :loading="busy" :disabled="inputDisabled" @click="submit">
          {{ actionMeta.confirm }}
        </AppButton>
      </template>
    </AppModal>
  </section>
</template>

<style scoped src="../styles/AccountConnectionPanel.css"></style>
