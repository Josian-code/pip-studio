<script setup lang="ts">
import { computed, inject, ref } from "vue";
import { useRoute, useRouter } from "vue-router";
import { ModelSettingsSection, normalizeModelSettingType } from "@/features/ai";
import { AssistantProviders, useAssistantStore } from "@/features/agent/assistant";
import { clearAuthToken } from "@/shared/api/auth-token";
import { appMessage as message } from "@/shared/lib/notification";
import { AppButton, AppInput, AppModal } from "@/shared/ui";

import SettingsPageView from "./SettingsPageView.vue";
import type { UserInviteRecord } from "../api";
import { useSettingsRuntime } from "../model/runtime/useSettingsRuntime";

const refreshShellSession = inject("refreshShellSession", async () => {});
const route = useRoute();
const router = useRouter();

type ProfileDialogAction = "avatar" | "email" | "intro" | "nickname" | "password" | "phone";
type ConfirmAction = "deactivate" | "devices";
type LooseRecord = Record<string, unknown>;

const assistant = useAssistantStore();
const devicesOpen = ref(false);
const profileDialogOpen = ref(false);
const profileDialogAction = ref<ProfileDialogAction>("nickname");
const profileDialogValue = ref("");
const profileDialogSaving = ref(false);
const confirmDialogOpen = ref(false);
const confirmAction = ref<ConfirmAction>("devices");
const confirmSaving = ref(false);
const inviteRecordsOpen = ref(false);
const inviteRecordsLoading = ref(false);
const inviteRecords = ref<UserInviteRecord[]>([]);
const inviteRecordsLink = ref("");

const modelType = computed(() => {
  return normalizeModelSettingType(route.query["modelType"]);
});

function changeModelType(nextModelType: ReturnType<typeof normalizeModelSettingType>) {
  router.replace({
    path: "/settings",
    query: {
      section: "models",
      modelType: nextModelType,
    },
  });
}

const {
  accountConfigTab,
  accountForm,
  accountFormMode,
  accountListRevision,
  accountPlatformFilter,
  accountView,
  activeTab,
  cancelNewAccount,
  changeAccountView,
  deleteAccount,
  deletingAccountId,
  editAccount,
  editorPlatformKey,
  editorPlatformName,
  editorPlatformLoading,
  editorPlatformError,
  editorPlatformBlocker,
  reloadEditorPlatform,
  identityForm,
  deactivateAccount,
  loadInviteRecords,
  offlineOtherDevices,
  openNewAccount,
  openPlatformAccount,
  personaQuickOptions,
  saveAccount,
  saveIdentity,
  setAccountStickerSizeFromRatio,
  showAccountEditor,
  state,
  syncAccountStickerCustomSize,
  themeOptions,
  toneQuickOptions,
  toggleSocialBinding,
  updateAccountProfile,
  updateAccountFormField,
  workspaceId,
} = useSettingsRuntime({
  refreshShellSession,
  notify: message,
});

const currentUserRecord = computed<LooseRecord>(() => {
  const user = state.payload?.user;
  return user && typeof user === "object" ? (user as LooseRecord) : {};
});

const profileDialogMeta = computed(() => {
  const action = profileDialogAction.value;
  const meta: Record<
    ProfileDialogAction,
    {
      field: "avatarUrl" | "email" | "intro" | "nickname" | "password" | "phone";
      placeholder: string;
      title: string;
      type: string;
    }
  > = {
    avatar: { field: "avatarUrl", placeholder: "输入头像图片地址", title: "更换头像", type: "url" },
    email: { field: "email", placeholder: "输入邮箱", title: "绑定邮箱", type: "email" },
    intro: { field: "intro", placeholder: "输入个人简介", title: "编辑个人简介", type: "text" },
    nickname: { field: "nickname", placeholder: "输入昵称", title: "修改昵称", type: "text" },
    password: { field: "password", placeholder: "输入新密码", title: "更换密码", type: "password" },
    phone: { field: "phone", placeholder: "输入手机号", title: "绑定手机号", type: "tel" },
  };
  return meta[action];
});

const confirmDialogMeta = computed(() => {
  if (confirmAction.value === "deactivate") {
    return {
      title: "确认注销账号吗？",
      description: "注销后当前登录身份不可用，历史业务和审计记录会按平台规则保留。",
      okText: "继续注销",
      danger: true,
    };
  }
  return {
    title: "下线其他设备吗？",
    description: "当前设备会保留登录状态，其他在线设备需要重新登录。",
    okText: "下线",
    danger: false,
  };
});

function textValue(...keys: string[]) {
  for (const key of keys) {
    const value = currentUserRecord.value[key];
    if (typeof value === "string" || typeof value === "number") {
      const text = String(value).trim();
      if (text) return text;
    }
  }
  return "";
}

function openProfileDialog(action: ProfileDialogAction) {
  profileDialogAction.value = action;
  const currentValues: Record<ProfileDialogAction, string> = {
    avatar: textValue("avatarUrl", "avatar"),
    email: textValue("email"),
    intro: textValue("intro", "bio", "description", "signature"),
    nickname: textValue("nickname", "displayName"),
    password: "",
    phone: textValue("phone", "mobile"),
  };
  profileDialogValue.value = currentValues[action] || "";
  profileDialogOpen.value = true;
}

async function submitProfileDialog() {
  const value = profileDialogValue.value.trim();
  if (!value) {
    message.warning("请先填写内容");
    return;
  }
  profileDialogSaving.value = true;
  try {
    const meta = profileDialogMeta.value;
    await updateAccountProfile({ [meta.field]: value });
    profileDialogOpen.value = false;
    message.success("账户资料已更新");
  } catch (error) {
    message.error(error instanceof Error ? error.message : "账户资料更新失败");
  } finally {
    profileDialogSaving.value = false;
  }
}

async function copyInviteLink() {
  const link = textValue("inviteLink") || inviteRecordsLink.value;
  if (!link) {
    message.warning("邀请链接暂不可用");
    return;
  }
  try {
    await navigator.clipboard?.writeText(link);
    message.success("邀请链接已复制");
  } catch {
    message.info(link);
  }
}

async function openInviteRecords() {
  inviteRecordsOpen.value = true;
  inviteRecordsLoading.value = true;
  try {
    const result = await loadInviteRecords();
    inviteRecordsLink.value = result.inviteLink || textValue("inviteLink");
    inviteRecords.value = Array.isArray(result.records) ? result.records : [];
  } catch (error) {
    message.error(error instanceof Error ? error.message : "邀请记录加载失败");
  } finally {
    inviteRecordsLoading.value = false;
  }
}

async function toggleSocial(provider: "qq" | "wechat") {
  const bound = provider === "wechat" ? Boolean(textValue("wechatOpenId", "wechatName")) : Boolean(textValue("qqOpenId", "qqName"));
  try {
    const result = await toggleSocialBinding(provider, !bound);
    message.success(result.message || (bound ? "已解绑" : "已绑定"));
  } catch (error) {
    message.error(error instanceof Error ? error.message : "社交账号状态更新失败");
  }
}

function openConfirmDialog(action: ConfirmAction) {
  confirmAction.value = action;
  confirmDialogOpen.value = true;
}

async function submitConfirmDialog() {
  confirmSaving.value = true;
  try {
    if (confirmAction.value === "devices") {
      const result = await offlineOtherDevices();
      message.success(result.message || "设备已下线");
      confirmDialogOpen.value = false;
      return;
    }
    const result = await deactivateAccount();
    message.success(result.message || "账号已注销");
    clearAuthToken();
    confirmDialogOpen.value = false;
    await router.replace("/");
  } catch (error) {
    message.error(error instanceof Error ? error.message : "操作失败");
  } finally {
    confirmSaving.value = false;
  }
}

function handleProfileAction(action: string) {
  if (action === "avatar" || action === "email" || action === "intro" || action === "nickname" || action === "password" || action === "phone") {
    openProfileDialog(action);
    return;
  }
  if (action === "wechat" || action === "qq") {
    toggleSocial(action);
    return;
  }
  if (action === "devices") {
    openConfirmDialog("devices");
    return;
  }
  if (action === "invite") {
    copyInviteLink();
    return;
  }
  if (action === "invite-records") {
    openInviteRecords();
    return;
  }
  if (action === "deactivate") {
    openConfirmDialog("deactivate");
    return;
  }
  if (action === "subscription" || action === "renew") {
    message.info("订阅管理需要接入支付和权益模块后开放");
    return;
  }
  message.info("暂不支持");
}
</script>

<template>
  <SettingsPageView
    :workspace-id="workspaceId"
    v-model:account-config-tab="accountConfigTab"
    v-model:identity-confirm-password="identityForm.confirmPassword"
    v-model:identity-name="identityForm.name"
    v-model:identity-password="identityForm.password"
    :account-form="accountForm"
    :account-form-mode="accountFormMode"
    :account-list-revision="accountListRevision"
    :editor-platform-key="editorPlatformKey"
    :editor-platform-name="editorPlatformName"
    :editor-platform-loading="editorPlatformLoading"
    :editor-platform-error="editorPlatformError"
    :editor-platform-blocker="editorPlatformBlocker"
    :account-platform-filter="accountPlatformFilter"
    :account-view="accountView"
    :active-tab="activeTab"
    :deleting-account-id="deletingAccountId"
    :identity-form="identityForm"
    :persona-quick-options="personaQuickOptions"
    :show-account-editor="showAccountEditor"
    :state="state"
    :theme-options="themeOptions"
    :tone-quick-options="toneQuickOptions"
    @cancel-new-account="cancelNewAccount"
    @change-account-view="changeAccountView"
    @delete-account="deleteAccount"
    @edit-account="editAccount"
    @open-new-account="openNewAccount"
    @open-platform-account="openPlatformAccount"
    @profile-action="handleProfileAction"
    @save-account="saveAccount"
    @connection-changed="refreshShellSession"
    @reload-editor-platform="reloadEditorPlatform"
    @save-identity="saveIdentity"
    @set-account-sticker-size-from-ratio="setAccountStickerSizeFromRatio"
    @sync-account-sticker-custom-size="syncAccountStickerCustomSize"
    @update-account-form-field="updateAccountFormField"
  >
    <template #model-settings>
      <div v-if="assistant.workspaceId" class="mb-4 flex flex-wrap items-center justify-between gap-3">
        <span class="text-sm text-muted-foreground">平台助手使用这里的文本模型。本机助手沿用电脑上的配置。</span>
        <AppButton @click="devicesOpen = true">已连接的电脑</AppButton>
        <AssistantProviders v-if="devicesOpen" :key="assistant.identityVersion" devices-only @close="devicesOpen = false" />
      </div>
      <ModelSettingsSection
        :key="String(workspaceId)"
        :model-type="modelType"
        :notify="message"
        :refresh-shell-session="refreshShellSession"
        :workspace-id="workspaceId"
        @change-model-type="changeModelType"
        @text-model-changed="assistant.detect()"
      />
    </template>
  </SettingsPageView>

  <AppModal
    v-model:open="profileDialogOpen"
    :title="profileDialogMeta.title"
    :ok-text="profileDialogAction === 'password' ? '更换' : '保存'"
    :confirm-loading="profileDialogSaving"
    :width="460"
    centered
    @ok="submitProfileDialog"
  >
    <div class="settings-profile-action-form">
      <AppInput
        v-model:value="profileDialogValue"
        :type="profileDialogMeta.type"
        :placeholder="profileDialogMeta.placeholder"
        @keydown.enter.prevent="submitProfileDialog"
      />
    </div>
  </AppModal>

  <AppModal
    v-model:open="confirmDialogOpen"
    :title="confirmDialogMeta.title"
    :description="confirmDialogMeta.description"
    :footer="null"
    :width="480"
    centered
  >
    <template #footer>
      <AppButton @click="confirmDialogOpen = false">取消</AppButton>
      <AppButton
        :danger="confirmDialogMeta.danger"
        :loading="confirmSaving"
        type="primary"
        @click="submitConfirmDialog"
      >
        {{ confirmDialogMeta.okText }}
      </AppButton>
    </template>
  </AppModal>

  <AppModal v-model:open="inviteRecordsOpen" title="邀请记录" :footer="null" :width="560" centered>
    <div class="settings-invite-records">
      <div class="settings-invite-link">
        <span>{{ inviteRecordsLink || textValue("inviteLink") || "邀请链接暂不可用" }}</span>
        <AppButton size="small" @click="copyInviteLink">复制</AppButton>
      </div>
      <div v-if="inviteRecordsLoading" class="settings-invite-empty">正在加载邀请记录</div>
      <div v-else-if="!inviteRecords.length" class="settings-invite-empty">暂无邀请记录</div>
      <ul v-else class="settings-invite-list">
        <li v-for="item in inviteRecords" :key="String(item.id || item.createdAt)">
          <strong>{{ item.inviteeName || "未命名用户" }}</strong>
          <span>{{ item.status || "pending" }}</span>
          <small>{{ item.joinedAt || item.createdAt || "暂无时间" }}</small>
        </li>
      </ul>
    </div>
  </AppModal>
</template>

<style scoped>
.settings-profile-action-form {
  display: grid;
  gap: 10px;
}

.settings-invite-records {
  display: grid;
  gap: 14px;
}

.settings-invite-link {
  display: grid;
  grid-template-columns: minmax(0, 1fr) auto;
  align-items: center;
  gap: 10px;
  border: 1px solid rgb(15 23 42 / 10%);
  border-radius: 10px;
  background: #fff;
  padding: 10px 12px;
}

.settings-invite-link span {
  overflow: hidden;
  color: #111827;
  font-size: 14px;
  font-weight: 500;
  line-height: 20px;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.settings-invite-empty {
  color: rgb(15 23 42 / 54%);
  font-size: 14px;
  line-height: 20px;
  padding: 10px 0;
}

.settings-invite-list {
  display: grid;
  gap: 8px;
  margin: 0;
  padding: 0;
}

.settings-invite-list li {
  display: grid;
  grid-template-columns: minmax(0, 1fr) auto auto;
  align-items: center;
  gap: 10px;
  border: 1px solid rgb(15 23 42 / 8%);
  border-radius: 10px;
  padding: 10px 12px;
}

.settings-invite-list strong,
.settings-invite-list span,
.settings-invite-list small {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.settings-invite-list strong {
  color: #111827;
  font-size: 14px;
  font-weight: 600;
  line-height: 20px;
}

.settings-invite-list span,
.settings-invite-list small {
  color: rgb(15 23 42 / 54%);
  font-size: 12px;
  font-weight: 500;
  line-height: 16px;
}
</style>
