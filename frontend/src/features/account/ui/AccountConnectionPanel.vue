<script setup lang="ts">
import { computed, ref, watch } from "vue";
import { KeyRound, Link2, ShieldCheck, Unplug } from "lucide-vue-next";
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
  parametersManaged?: boolean;
  revision?: number;
}>();
const emit = defineEmits<{ changed: []; "identity-locked": [value: boolean]; "busy-change": [value: boolean] }>();
const target = computed<AccountSnapshotQuery | null>(() => props.workspaceId && props.accountId
  ? { workspaceId: String(props.workspaceId), accountId: String(props.accountId) } : null);
const runtime = useAccountConnectionRuntime({
  target: () => target.value,
  disabled: () => Boolean(props.disabled),
  reportedIdentity: () => props.reportedIdentity,
  onChanged: () => emit("changed"),
  parametersManaged: () => Boolean(props.parametersManaged),
});
const {
  state, pending, loading, busy, error, actionError, secret, job, trackingPaused,
  actionsDisabled, inputDisabled, identityChanged, identityLocked, canProbe, canReplace, canDisconnect,
  begin, close, reject, submit, reload, resumeTracking, confirmationOpen, canReject,
  selectedSceneKey, optionGroups, selectionNeeded, showSelection, optionsLoading, optionsError, hasMoreOptions, loadOptions,
  recovery, recoverOperation, productDescription, connectionAvailable, probeOperation,
} = runtime;
const maintenanceOpen = ref(false);
const modalOpen = computed({ get: () => confirmationOpen.value, set: (value) => { if (!value) close(); } });
const identityLabel = computed(() => productDescription.value?.identityLabel || "平台账号标识");
const secretLabel = computed(() => productDescription.value?.secretLabel || "连接凭据");
const confirmationDescription = computed(() => pending.value ? pending.value.productDescription : productDescription.value);
const actionMeta = computed(() => {
  const kind = pending.value?.kind || "verify";
  const base = CONNECTION_ACTIONS[kind];
  const description = confirmationDescription.value;
  if (kind === "replace") return { ...base, title: `配置${description?.secretLabel || "连接凭据"}`,
    description: `为下方账号标识保存本次${description?.secretLabel || "凭据"}，旧连接验证将失效。不会修改平台端凭据，也不会自动发送内容。` };
  if (kind === "verify" || kind === "refresh") return { ...base,
    description: description?.verificationMeaning || base.description };
  if (kind === "disconnect") return { ...base,
    description: description?.disconnectMeaning || base.description };
  return base;
});
const hasMaintenance = computed(() => state.value?.credential.storageStatus === "legacy"
  || state.value?.credential.storageStatus === "encrypted");
function beginMaintenance(kind: "migrate" | "rotate") {
  maintenanceOpen.value = false;
  void begin(kind);
}
/** 存储状态与授权状态分开表达。 */
const storageLabels = {
  missing: "未配置凭据", legacy: "历史存储待迁移", encrypted: "已加密存储",
  keyUnavailable: "存储密钥不可用", unavailable: "存储不可用",
} as const;
const probeHint = computed(() => {
  if (!state.value) return "";
  if (job.value?.status === "failed") return "本次检测未通过";
  if (job.value?.status === "queued" || job.value?.status === "running") return "正在检测，请稍候…";
  if (state.value.account.authStatus === "revoked") return "连接已停用，请重新保存连接参数后检测。";
  if (!state.value.account.externalAccountId || !state.value.account.credentialConfigured) {
    return `请先填写并保存${identityLabel.value}和${secretLabel.value}。`;
  }
  if (!state.value.credential.canReadEncrypted) return "连接凭据暂不可用，请检查凭据存储。";
  if (!connectionAvailable.value) return "当前连接方式暂不支持在线检测。";
  if (state.value.credentialCurrentlyValid) return "最近检测通过";
  if (state.value.verifiedAt) return "上次检测已过期，请重新检测。";
  return "参数已保存，可以检测是否有效。";
});
const jobLabel = computed(() => {
  switch (job.value?.status) {
    case "queued": return "等待检查";
    case "running": return "正在检查";
    case "completed": return "检查任务已完成";
    case "failed": return job.value.message || "检测未通过，请查看任务详情";
    case "canceled": return "检查任务已取消";
    default: return "正在读取任务状态";
  }
});
watch(identityLocked, (value) => emit("identity-locked", value), { immediate: true });
watch(busy, (value) => emit("busy-change", value), { flush: "sync" });
watch(() => props.revision, () => { void reload(); });
watch(target, () => { maintenanceOpen.value = false; });
watch(
  [() => props.secretDraft, () => confirmationOpen.value],
  ([draft, open]) => {
    const value = String(draft || "").trim();
    if (open && pending.value?.kind === "replace" && value && value !== "***" && !secret.value) {
      secret.value = value;
    }
  }
);
</script>

<template>
  <section class="account-connection-panel" aria-label="账号连接" :aria-busy="loading || busy">
    <p v-if="!target" class="text-studio-secondary">保存账号后可以检测连接。</p>
    <p v-else-if="loading && !state">正在读取连接配置</p>
    <template v-if="state">
      <div v-if="productDescription && !parametersManaged" class="account-connection-description">
        <strong>{{ productDescription.displayName }}</strong>
        <p>{{ productDescription.description }}</p>
      </div>
      <div class="account-connection-actions">
        <AppTooltip :title="productDescription?.verificationMeaning || '使用已保存的参数检测平台接口是否可用，不发送作品。'">
          <AppButton :disabled="actionsDisabled || !canProbe || !probeOperation" :loading="busy" @click="probeOperation && begin(probeOperation)">
            <template #icon><Link2 :size="16" /></template>
            检测连接
          </AppButton>
        </AppTooltip>
        <span class="text-studio-secondary">{{ probeHint }}</span>
        <span v-if="state.verifiedAt" class="text-[12px] text-studio-secondary">{{ state.verifiedAt }} UTC</span>
      </div>
      <details v-if="!parametersManaged" class="border-t border-studio-line pt-3">
        <summary class="cursor-pointer text-[12px] leading-5 text-studio-secondary">查看连接详情</summary>
        <dl class="mt-3">
          <div><dt>{{ identityLabel }}</dt><dd>{{ state.account.externalAccountId || "未填写" }}</dd></div>
          <div><dt>凭据存储</dt><dd>{{ storageLabels[state.credential.storageStatus] }}</dd></div>
          <div><dt>平台核实身份</dt><dd>{{ state.account.identityBinding === 'providerVerified' ? state.account.verifiedExternalIdentity || '未记录' : '尚未核实' }}</dd></div>
          <div><dt>已授权权限</dt><dd>{{ state.account.scopes.length ? state.account.scopes.join('、') : '尚未获取' }}</dd></div>
          <div><dt>授权有效期</dt><dd>{{ state.account.authExpiresAt ? `${state.account.authExpiresAt} UTC` : '尚未获取' }}</dd></div>
          <div v-if="state.credentialValidUntil"><dt>检查有效期</dt><dd>{{ state.credentialValidUntil }} UTC</dd></div>
        </dl>
        <p v-if="productDescription" class="account-connection-evidence">{{ productDescription.verificationMeaning }}</p>
      </details>
      <p v-if="!connectionAvailable && !parametersManaged" class="text-[14px] leading-5 text-studio-secondary">连接功能尚未开放，可先维护账号画像。</p>
      <AppFormItem v-if="showSelection && !parametersManaged" label="本次连接方案">
        <AppSelect v-model:value="selectedSceneKey" :options="optionGroups" :loading="optionsLoading"
          :disabled="actionsDisabled || Boolean(pending) || Boolean(recovery)" placeholder="选择连接方案" />
      </AppFormItem>
      <AppAlert v-if="connectionAvailable && selectionNeeded && !showSelection && !optionsLoading"
        type="info" show-icon message="当前没有满足规则的连接方案，暂不能配置或检查凭据。已有资料保留，可稍后重新读取方案。" />
      <AppButton v-if="hasMoreOptions && !parametersManaged" size="small" :loading="optionsLoading" :disabled="busy" @click="loadOptions(false)">
        更多连接方案
      </AppButton>
      <AppAlert v-if="optionsError" type="warning" show-icon :message="optionsError" />
      <AppButton v-if="optionsError" size="small" :disabled="optionsLoading || busy" @click="loadOptions(true)">重新读取方案</AppButton>
      <p v-if="productDescription && !parametersManaged && state.manualSecretSupported && !state.account.externalAccountId" class="account-connection-evidence">
        请先填写并保存{{ identityLabel }}，再配置{{ secretLabel }}。
      </p>
      <AppButton v-if="recovery && !confirmationOpen" :loading="busy" @click="recoverOperation">核对原操作</AppButton>
      <div v-if="canReplace && !parametersManaged || canDisconnect || hasMaintenance" class="account-connection-actions">
      <AppButton v-if="canReplace && !parametersManaged" :disabled="actionsDisabled" @click="begin('replace')">
          <template #icon><KeyRound :size="16" /></template>
          {{ state.account.credentialConfigured ? `更换${secretLabel}` : `配置${secretLabel}` }}
        </AppButton>
        <AppButton v-if="canDisconnect" danger :disabled="actionsDisabled" @click="begin('disconnect')">
          <template #icon><Unplug :size="16" /></template>
          断开连接
        </AppButton>
        <AppButton v-if="hasMaintenance" type="text" :disabled="actionsDisabled" @click="maintenanceOpen = true">
          维护凭据存储
        </AppButton>
      </div>
      <p v-if="state.credential.storageStatus === 'legacy'" class="account-connection-evidence">历史凭据需先迁移为加密存储。</p>
    </template>
    <div v-if="job" class="account-connection-task" role="status">
      <span>{{ jobLabel }}</span>
      <AppButton v-if="trackingPaused" size="small" @click="resumeTracking">继续读取结果</AppButton>
      <RouterLink :to="{ path: '/tasks/detail', query: { jobId: job.jobId, workspaceId: props.workspaceId } }">查看任务</RouterLink>
    </div>
    <AppAlert v-if="error" type="warning" show-icon :message="error" />
    <AppButton v-if="error" :disabled="busy || loading" @click="reload">重新读取检测结果</AppButton>
    <AppAlert v-if="identityChanged" type="info" show-icon :message="`${identityLabel} 已修改，账号资料尚未保存。`" />
    <AppModal v-model:open="maintenanceOpen" title="凭据存储维护" size="md" :footer="null">
      <p>这些操作只维护 Pip Studio 中的凭据存储，不改变平台凭据、授权或发送权限。</p>
      <div class="account-connection-maintenance">
        <AppButton v-if="state?.credential.storageStatus === 'legacy'" :disabled="actionsDisabled" @click="beginMaintenance('migrate')">
          <template #icon><ShieldCheck :size="16" /></template>
          迁移加密存储
        </AppButton>
        <AppButton v-if="state?.credential.storageStatus === 'encrypted'" :disabled="actionsDisabled" @click="beginMaintenance('rotate')">
          <template #icon><ShieldCheck :size="16" /></template>
          更新存储加密
        </AppButton>
      </div>
    </AppModal>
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
        {{ confirmationDescription?.identityLabel || "平台账号标识" }}：{{ pending?.externalIdentity }}
      </div>
      <p v-if="pending?.target?.sceneKey">本次方案：{{ pending.sceneName || confirmationDescription?.displayName || "原连接方案" }}</p>
      <AppAlert v-if="pending?.target?.bootstrapValidUntil" type="info" show-icon
        :message="`候选连接检查截止：${pending.target.bootstrapValidUntil} UTC；不授予发布权限。`" />
      <AppFormItem v-if="pending?.kind === 'replace'" :label="`本次${confirmationDescription?.secretLabel || '连接凭据'}`">
        <AppInputPassword
          v-model:value="secret"
          autocomplete="new-password"
          :maxlength="ACCOUNT_SECRET_MAX_LENGTH"
          :disabled="busy"
          :aria-label="`本次要保存的${confirmationDescription?.secretLabel || '连接凭据'}`"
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
