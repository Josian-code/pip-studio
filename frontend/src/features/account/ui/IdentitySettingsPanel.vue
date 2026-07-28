<script setup lang="ts">
import { AppButton, AppCard, AppCol, AppForm, AppFormItem, AppInput, AppInputPassword, AppRow } from "@/shared/ui";

const name = defineModel("name", {
  type: String,
  default: "",
});
const password = defineModel("password", {
  type: String,
  default: "",
});
const confirmPassword = defineModel("confirmPassword", {
  type: String,
  default: "",
});

interface IdentitySettingsPanelProps {
  saving?: boolean | undefined;
  currentUsername?: string | undefined;
}

withDefaults(defineProps<IdentitySettingsPanelProps>(), {
  saving: false,
  currentUsername: "未设置",
});

const emit = defineEmits<{
  save: [];
}>();
</script>

<template>
  <AppRow :gutter="[20, 20]">
    <AppCol class="identity-settings-column" :xs="24" :xl="14">
      <AppCard class="page-panel identity-settings-panel" :bordered="false" title="登录信息">
        <AppForm layout="vertical">
          <div class="form-grid-ant">
            <AppFormItem label="用户名" class="span-2">
              <AppInput v-model:value="name" size="large" disabled />
            </AppFormItem>
            <AppFormItem label="新密码">
              <AppInputPassword v-model:value="password" size="large" placeholder="不填写则保持原密码" />
            </AppFormItem>
            <AppFormItem label="确认新密码">
              <AppInputPassword v-model:value="confirmPassword" size="large" placeholder="再次输入新密码" />
            </AppFormItem>
          </div>
        </AppForm>
      </AppCard>

      <AppCard class="page-panel identity-save-panel" :bordered="false">
        <div class="identity-save-actions">
          <AppButton type="primary" size="large" :loading="saving" @click="emit('save')"> 保存密码 </AppButton>
        </div>
      </AppCard>
    </AppCol>

    <AppCol :xs="24" :xl="10">
      <AppCard class="page-panel" :bordered="false" title="账号说明">
        <div class="summary-grid single-column">
          <div class="summary-item">
            <strong>当前用户名</strong>
            <span>{{ currentUsername }}</span>
          </div>
          <div class="summary-item">
            <strong>密码修改规则</strong>
            <span>只有你主动输入新密码时才会更新，留空就保持原样。</span>
          </div>
        </div>
      </AppCard>
    </AppCol>
  </AppRow>
</template>

<style scoped src="../styles/IdentitySettingsPanel.css"></style>
