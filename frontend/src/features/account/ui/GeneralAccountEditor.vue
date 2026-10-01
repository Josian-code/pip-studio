<script setup lang="ts">
import { computed } from "vue";
import { AppAlert, AppButton, AppForm, AppFormItem, AppInput, AppTextarea } from "@/shared/ui";
import { useGeneralAccountEditor } from "../model/runtime/useGeneralAccountEditor";

const props = defineProps<{
  workspaceId: string | number | null;
  platformKey: string;
  platformName: string;
  accountId: string | number | null;
}>();
const emit = defineEmits<{ saved: [id: string]; cancel: [] }>();
const target = computed(() => props.workspaceId && props.platformKey
  ? {
    workspaceId: String(props.workspaceId),
    platformKey: props.platformKey,
    ...(props.accountId ? { accountId: String(props.accountId) } : {}),
  } : null);
const runtime = useGeneralAccountEditor(() => target.value, (id) => emit("saved", id));
const { identity, snapshot, form, profile, topicsText, loading, saving, error, saveRecord, saveProfile } = runtime;
const connectionStatus = computed(() => {
  const status = identity.value?.authStatus;
  const labels: Record<string, string> = {
    unconfigured: "未连接", missing_secret: "待配置凭据", configured: "已配置，待检查",
    credential_verified: "凭据已检查", authorized: "已授权", expired: "授权已过期", revoked: "已断开",
  };
  return status ? labels[status] || "状态待核实" : "未连接";
});
</script>

<template>
  <div class="general-account-editor">
    <header>
      <div>
        <span>{{ platformName }}</span>
        <h2>{{ accountId ? "账号资料" : "添加账号" }}</h2>
      </div>
      <AppButton :disabled="saving" @click="emit('cancel')">返回账号</AppButton>
    </header>
    <AppAlert v-if="error" type="warning" show-icon :message="error" />
    <AppForm layout="vertical" :aria-busy="loading || saving">
      <section>
        <h3>基础信息</h3>
        <div class="general-account-fields">
          <AppFormItem label="账号名称">
            <AppInput v-model:value="form.name" :maxlength="255" :disabled="loading || saving" />
          </AppFormItem>
          <AppFormItem label="平台账号标识">
            <AppInput v-model:value="form.externalAccountId" :maxlength="255" :disabled="loading || saving || identity?.credentialConfigured" />
          </AppFormItem>
          <AppFormItem label="默认署名">
            <AppInput v-model:value="form.authorName" :maxlength="128" :disabled="loading || saving" />
          </AppFormItem>
        </div>
        <p v-if="identity" class="account-status">连接状态：{{ connectionStatus }}。记录账号不代表已经授权或可以发送。</p>
        <AppButton type="primary" :loading="saving" :disabled="loading || !workspaceId || !form.name.trim()" @click="saveRecord">保存账号</AppButton>
      </section>
      <section v-if="snapshot">
        <h3>长期画像</h3>
        <div class="general-account-fields">
          <AppFormItem label="账号定位"><AppInput v-model:value="profile.positioning" :disabled="saving" /></AppFormItem>
          <AppFormItem label="侧重领域"><AppInput v-model:value="profile.domain" :disabled="saving" /></AppFormItem>
          <AppFormItem label="目标受众"><AppInput v-model:value="profile.audience" :disabled="saving" /></AppFormItem>
          <AppFormItem label="写作风格"><AppInput v-model:value="profile.writingStyle" :disabled="saving" /></AppFormItem>
          <AppFormItem label="视觉风格"><AppInput v-model:value="profile.visualStyle" :disabled="saving" /></AppFormItem>
          <AppFormItem label="写作人格"><AppInput v-model:value="profile.writingPersona" :disabled="saving" /></AppFormItem>
          <AppFormItem label="专题方向（每行一个）" class="wide">
            <AppTextarea v-model:value="topicsText" :disabled="saving" />
          </AppFormItem>
          <AppFormItem label="语气"><AppInput v-model:value="profile.constraints.tone" :disabled="saving" /></AppFormItem>
          <AppFormItem label="长期要求" class="wide">
            <AppTextarea v-model:value="profile.constraints.notes" :disabled="saving" />
          </AppFormItem>
        </div>
        <AppButton type="primary" :loading="saving" :disabled="loading || saving" @click="saveProfile">保存画像</AppButton>
      </section>
    </AppForm>
  </div>
</template>

<style scoped>
.general-account-editor { width: 100%; background: #fff; color: #17212b; }
header { display: flex; justify-content: space-between; align-items: center; gap: 16px; border-bottom: 1px solid #e5e9ed; padding-bottom: 16px; }
header span, .account-status { color: #5b6670; font-size: 13px; }
h2 { font-size: 22px; margin: 4px 0 0; }
h3 { font-size: 16px; margin: 0 0 18px; }
section { padding: 24px 0; border-bottom: 1px solid #e5e9ed; }
.general-account-fields { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 12px 20px; max-width: 860px; }
.wide { grid-column: 1 / -1; }
.account-status { margin: 4px 0 18px; }
@media (max-width: 640px) { .general-account-fields { grid-template-columns: 1fr; } header { align-items: flex-start; } }
</style>
