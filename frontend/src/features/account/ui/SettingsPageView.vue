<script setup lang="ts">
import { computed, ref, watch } from "vue";
import { Pencil, Search, Trash2 } from "lucide-vue-next";
import { PlatformGrid, normalizePlatformKey, platformEntries } from "@/entities/platform";
import type { PlatformEntry } from "@/entities/platform";
import {
  AppAlert,
  AppButton,
  AppConfirmModal,
  AppInput,
  AppModal,
  AppTooltip,
  AppWorkspaceLoading,
} from "@/shared/ui";
import type { PlatformAccountSummary, SettingsOption, SettingsPayload } from "../api";
import type { AccountConfigTab, AccountRecord } from "../types";
import AccountConfigEditor from "./AccountConfigEditor.vue";
import AccountSummaryCard from "./AccountSummaryCard.vue";
import GeneralAccountEditor from "./GeneralAccountEditor.vue";
import AccountProfileSettingsPanel from "./AccountProfileSettingsPanel.vue";
import { useSettingsAccountDirectory } from "../model/runtime/useSettingsAccountDirectory";

type AccountForm = AccountRecord & {
  accountId?: string | number | null | undefined;
  audience?: string | undefined;
  defaultTheme?: string | undefined;
  name?: string | undefined;
  notes?: string | undefined;
  stickerDefaultCaptionWords?: number | undefined;
  stickerDefaultHeight?: number | undefined;
  stickerDefaultImageCount?: number | undefined;
  stickerDefaultRatioPreset?: string | undefined;
  stickerDefaultWidth?: number | undefined;
  stickerNotes?: string | undefined;
  styleProfile?: string | undefined;
  tone?: string | undefined;
  topics?: string | undefined;
  wechatAppId?: string | undefined;
  wechatSecret?: string | undefined;
  wechatAuthor?: string | undefined;
  writingPersona?: string | undefined;
};

type IdentityForm = {
  name: string;
  password: string;
  confirmPassword: string;
};

type SettingsState = {
  error: string;
  loading: boolean;
  payload: SettingsPayload | null;
  savingAccount: boolean;
  savingIdentity: boolean;
};

type TailConfig = {
  followEnabled?: boolean | undefined;
  followText?: string | undefined;
  riskMode?: string | undefined;
  riskText?: string | undefined;
};

type AccountFormField = keyof AccountForm;

const accountPickerOpen = ref(false);
const accountOrderKeys = ref<string[]>([]);
const draggedAccountKey = ref("");
const dragOverAccountKey = ref("");
const lastAccountDragAt = ref(0);
const pendingAccountDelete = ref<PlatformAccountSummary | null>(null);
const matrixManagementEnabled: boolean = false;

const props = defineProps<{
  workspaceId?: string | number | null | undefined;
  accountConfigTab: AccountConfigTab;
  accountForm: AccountForm;
  accountFormMode: string;
  accountListRevision: number;
  editorPlatformKey: string;
  editorPlatformName: string;
  accountPlatformFilter: string;
  accountView: string;
  activeTab: string;
  deletingAccountId?: string | number | null | undefined;
  identityForm: IdentityForm;
  personaQuickOptions: SettingsOption[];
  showAccountEditor: boolean;
  state: SettingsState;
  tailConfig: TailConfig;
  themeOptions: SettingsOption[];
  toneQuickOptions: SettingsOption[];
}>();

const emit = defineEmits<{
  (event: "connection-changed"): void;
  (event: "cancel-new-account"): void;
  (event: "change-account-view", view: "accounts" | "matrix"): void;
  (event: "delete-account", accountId: string | number | null): void;
  (event: "edit-account", accountId: string | number | null): void;
  (event: "open-new-account"): void;
  (event: "open-platform-account", platformKey: string, configTab?: AccountConfigTab): void;
  (event: "profile-action", action: string): void;
  (event: "save-account"): void;
  (event: "save-identity"): void;
  (event: "set-account-sticker-size-from-ratio", value: unknown): void;
  (event: "sync-account-sticker-custom-size"): void;
  (event: "update:accountConfigTab", value: AccountConfigTab): void;
  (event: "update:identityConfirmPassword", value: string): void;
  (event: "update:identityName", value: string): void;
  (event: "update:identityPassword", value: string): void;
  (event: "update-account-form-field", field: AccountFormField, value: unknown): void;
  (event: "update-tail-config-field", field: keyof TailConfig, value: unknown): void;
}>();

const selectedPlatformKey = computed(() => normalizePlatformKey(props.accountPlatformFilter, "all"));
const accountDirectory = useSettingsAccountDirectory(() => ({
  workspaceId: props.workspaceId,
  platformKey: selectedPlatformKey.value,
  visible: props.activeTab === "accounts" && !props.showAccountEditor,
  revision: props.accountListRevision,
}));
const {
  records: accountOptions, totalCount: accountTotalCount, page: accountPage,
  query: accountSearchText, loading: accountDirectoryLoading, error: accountDirectoryError,
  goTo: goToAccountPage,
} = accountDirectory;
const generalEditor = computed(() => normalizePlatformKey(props.editorPlatformKey) !== "wechat-official");
const activePlatform = computed(() => platformEntries.find((item) => item.key === selectedPlatformKey.value) || null);
const accountPlatformEntries = computed(() => platformEntries.filter((item) => item.key !== "other"));
const showMatrixView = computed(() => matrixManagementEnabled && props.accountView === "matrix");
const activePlatformLabel = computed(() => activePlatform.value?.label
  || (selectedPlatformKey.value === "all" ? "全部平台" : selectedPlatformKey.value));
const isPlatformFiltered = computed(() => selectedPlatformKey.value !== "all");
const accountSearchPlaceholder = computed(() =>
  isPlatformFiltered.value ? `搜索${activePlatformLabel.value}账号` : "搜索平台或账号名称"
);
const addAccountLabel = computed(() => (isPlatformFiltered.value ? `新增${activePlatformLabel.value}` : "添加账号"));
const pendingAccountDeleteName = computed(() => pendingAccountDelete.value?.name || "未命名账号");
const pendingAccountDeleteOpen = computed({
  get: () => Boolean(pendingAccountDelete.value),
  set: (open) => {
    if (!open) pendingAccountDelete.value = null;
  },
});
const orderedFilteredAccounts = computed(() => {
  const visibleAccounts = accountOptions.value;
  if (!accountOrderKeys.value.length) return visibleAccounts;

  const originalIndex = new Map(visibleAccounts.map((item, index) => [accountItemKey(item), index]));
  const orderIndex = new Map(accountOrderKeys.value.map((key, index) => [key, index]));
  return [...visibleAccounts].sort((left, right) => {
    const leftKey = accountItemKey(left);
    const rightKey = accountItemKey(right);
    const leftOrder = orderIndex.has(leftKey)
      ? Number(orderIndex.get(leftKey))
      : Number.MAX_SAFE_INTEGER + Number(originalIndex.get(leftKey) || 0);
    const rightOrder = orderIndex.has(rightKey)
      ? Number(orderIndex.get(rightKey))
      : Number.MAX_SAFE_INTEGER + Number(originalIndex.get(rightKey) || 0);
    return leftOrder - rightOrder;
  });
});
const accountCountLabel = computed(() => {
  if (!accountTotalCount.value) {
    return isPlatformFiltered.value ? `暂无${activePlatformLabel.value}账号` : "暂无账号";
  }
  return `${accountTotalCount.value} 个账号`;
});

function accountItemKey(item: PlatformAccountSummary) {
  return item.id;
}

function accountPlatformKey(item: PlatformAccountSummary) {
  return normalizePlatformKey(item.platformKey);
}

function accountPlatformEntry(item: PlatformAccountSummary) {
  return platformEntries.find((entry) => entry.key === accountPlatformKey(item)) || null;
}

function reorderAccountCards(sourceKey: string, targetKey: string) {
  if (!sourceKey || !targetKey || sourceKey === targetKey) return;

  const allKeys = accountOptions.value.map(accountItemKey);
  const availableKeys = new Set(allKeys);
  const nextOrder = accountOrderKeys.value.filter((key) => availableKeys.has(key));
  const existingKeys = new Set(nextOrder);
  allKeys.forEach((key) => {
    if (!existingKeys.has(key)) nextOrder.push(key);
  });

  const sourceIndex = nextOrder.indexOf(sourceKey);
  const targetIndex = nextOrder.indexOf(targetKey);
  if (sourceIndex < 0 || targetIndex < 0) return;

  const [movedKey] = nextOrder.splice(sourceIndex, 1);
  if (!movedKey) return;
  nextOrder.splice(targetIndex, 0, movedKey);
  accountOrderKeys.value = nextOrder;
}

function handleAccountDragStart(event: DragEvent, item: PlatformAccountSummary) {
  const target = event.target instanceof Element ? event.target : null;
  if (target?.closest("[data-account-card-action]")) {
    event.preventDefault();
    return;
  }
  const key = accountItemKey(item);
  draggedAccountKey.value = key;
  event.dataTransfer?.setData("text/plain", key);
  if (event.dataTransfer) {
    event.dataTransfer.effectAllowed = "move";
  }
}

function handleAccountDragOver(event: DragEvent, item: PlatformAccountSummary) {
  if (!draggedAccountKey.value) return;
  const key = accountItemKey(item);
  if (key === draggedAccountKey.value) return;
  event.preventDefault();
  dragOverAccountKey.value = key;
  if (event.dataTransfer) {
    event.dataTransfer.dropEffect = "move";
  }
}

function handleAccountDrop(event: DragEvent, item: PlatformAccountSummary) {
  event.preventDefault();
  const sourceKey = event.dataTransfer?.getData("text/plain") || draggedAccountKey.value;
  reorderAccountCards(sourceKey, accountItemKey(item));
  handleAccountDragEnd();
}

function handleAccountDragEnd() {
  if (draggedAccountKey.value) {
    lastAccountDragAt.value = Date.now();
  }
  draggedAccountKey.value = "";
  dragOverAccountKey.value = "";
}

function openAccountEditor(item: PlatformAccountSummary) {
  if (Date.now() - lastAccountDragAt.value < 250) return;
  emit("edit-account", item.id || null);
}

function openAccountDelete(item: PlatformAccountSummary) {
  if (!item.id) return;
  pendingAccountDelete.value = item;
}

function closeAccountDelete() {
  pendingAccountDelete.value = null;
}

function confirmAccountDelete() {
  const accountId = pendingAccountDelete.value?.id || null;
  if (!accountId) return;
  emit("delete-account", accountId);
  pendingAccountDelete.value = null;
}

function openAccountPicker() {
  accountPickerOpen.value = true;
}

function selectPlatformAccount(platform: PlatformEntry | string) {
  const platformKey = normalizePlatformKey(typeof platform === "string" ? platform : platform.key);
  if (platformKey === "wechat-official") {
    accountPickerOpen.value = false;
    openWechatConfig();
    return;
  }
  accountPickerOpen.value = false;
  emit("open-platform-account", platformKey);
}

function openWechatConfig() {
  accountPickerOpen.value = false;
  emit("update:accountConfigTab", "wechat");
  emit("open-platform-account", "wechat-official", "wechat");
}

function switchAccountView(view: "accounts" | "matrix") {
  emit("change-account-view", view);
}

function forwardAccountField(field: AccountFormField, value: unknown) {
  emit("update-account-form-field", field, value);
}

function forwardTailField(field: keyof TailConfig, value: unknown) {
  emit("update-tail-config-field", field, value);
}

watch(
  () => accountOptions.value.map(accountItemKey).join("|"),
  () => {
    const availableKeys = new Set(accountOptions.value.map(accountItemKey));
    accountOrderKeys.value = accountOrderKeys.value.filter((key) => availableKeys.has(key));
  },
  { immediate: true }
);
</script>

<template>
  <div class="settings-page-vue">
    <AppAlert v-if="state.error" type="error" show-icon :message="state.error" />

    <AppWorkspaceLoading v-if="state.loading && !state.payload" />

    <template v-else-if="activeTab === 'accounts'">
      <section v-if="showAccountEditor" class="settings-section settings-section-account-editor">
        <GeneralAccountEditor
          v-if="generalEditor"
          :workspace-id="workspaceId ?? null"
          :platform-key="editorPlatformKey"
          :platform-name="editorPlatformName"
          :account-id="accountForm.accountId ?? null"
          @saved="emit('edit-account', $event)"
          @cancel="emit('cancel-new-account')"
        />
        <AccountConfigEditor
          v-else
          :workspace-id="workspaceId"
          :account-config-tab="accountConfigTab"
          :account-form="accountForm"
          :tail-config="tailConfig"
          :account-form-mode="accountFormMode"
          :saving="state.savingAccount"
          :loading="state.loading"
          :theme-options="themeOptions"
          :persona-quick-options="personaQuickOptions"
          :tone-quick-options="toneQuickOptions"
          @update:account-config-tab="emit('update:accountConfigTab', $event)"
          @set-sticker-size-from-ratio="emit('set-account-sticker-size-from-ratio', $event)"
          @sync-sticker-custom-size="emit('sync-account-sticker-custom-size')"
          @cancel="emit('cancel-new-account')"
          @save="emit('save-account')"
          @connection-changed="emit('connection-changed')"
          @update-account-field="forwardAccountField"
          @update-tail-field="forwardTailField"
        />
      </section>

      <section v-else class="settings-account-manager" aria-label="社交媒体管理" :aria-busy="state.loading">
        <div class="settings-account-topbar studio-workspace-tabbar">
          <nav class="settings-account-tabs studio-workspace-tabs" aria-label="社交媒体管理导航">
            <button type="button" :class="{ active: !showMatrixView }" @click="switchAccountView('accounts')">
              <span class="settings-account-tab-label studio-workspace-tab-label">账号管理</span>
            </button>
            <button
              type="button"
              :class="{ active: showMatrixView }"
              :disabled="!matrixManagementEnabled"
              title="暂未开放"
              @click="switchAccountView('matrix')"
            >
              <span class="settings-account-tab-label studio-workspace-tab-label">矩阵管理</span>
            </button>
            <button type="button" disabled>
              <span class="settings-account-tab-label studio-workspace-tab-label">自动化管理</span>
            </button>
          </nav>
        </div>

        <template v-if="showMatrixView">
          <div class="settings-matrix-empty">
            <div>
              <strong>矩阵管理</strong>
              <p>把不同平台、同一内容方向的账号组织为发布矩阵，后续创作完成后可直接选择矩阵分发。</p>
            </div>
            <AppButton type="primary" disabled>新建矩阵</AppButton>
          </div>
        </template>

        <template v-else>
          <AppAlert v-if="accountDirectoryError" type="warning" show-icon :message="accountDirectoryError" />
          <div v-if="accountDirectoryLoading" class="settings-account-platform-empty compact">正在读取账号</div>
          <template v-else-if="accountTotalCount">
            <div class="settings-account-toolbar">
              <div class="settings-account-toolbar-title">
                <strong>{{ activePlatformLabel }}</strong>
                <span>{{ accountCountLabel }}</span>
              </div>
              <div class="settings-account-tools">
                <label class="settings-account-search studio-workspace-search" aria-label="搜索平台或账号名称">
                  <Search aria-hidden="true" />
                  <AppInput
                    v-model:value="accountSearchText"
                    type="search"
                    :placeholder="accountSearchPlaceholder"
                    aria-label="搜索平台或账号名称"
                  />
                </label>
                <AppButton type="primary" class="settings-account-add-button" @click="openAccountPicker">
                  {{ addAccountLabel }}
                </AppButton>
              </div>
            </div>
            <div class="settings-account-card-grid">
              <AccountSummaryCard
                v-for="item in orderedFilteredAccounts"
                :key="accountItemKey(item)"
                :account="item"
                :platform-entry="accountPlatformEntry(item)"
                :dragging="draggedAccountKey === accountItemKey(item)"
                :drop-target="dragOverAccountKey === accountItemKey(item)"
                :draggable="true"
                @activate="openAccountEditor(item)"
                @drag-start="handleAccountDragStart($event, item)"
                @drag-over="handleAccountDragOver($event, item)"
                @drop="handleAccountDrop($event, item)"
                @drag-end="handleAccountDragEnd"
              >
                <template #actions>
                  <AppTooltip title="编辑账号" placement="top">
                    <AppButton
                      type="link"
                      size="small"
                      class="studio-action-icon studio-action-icon--edit settings-account-edit-action"
                      data-account-card-action
                      draggable="false"
                      aria-label="编辑账号"
                      @click.stop="openAccountEditor(item)"
                    >
                      <template #icon>
                        <Pencil />
                      </template>
                    </AppButton>
                  </AppTooltip>
                  <AppTooltip title="删除账号" placement="top">
                    <AppButton
                      type="link"
                      danger
                      size="small"
                      class="studio-action-icon studio-action-icon--danger settings-account-delete-action"
                      data-account-card-action
                      draggable="false"
                      :disabled="!item.id || deletingAccountId === item.id"
                      aria-label="删除账号"
                      @click.stop="openAccountDelete(item)"
                    >
                      <template #icon>
                        <Trash2 />
                      </template>
                    </AppButton>
                  </AppTooltip>
                </template>
              </AccountSummaryCard>
            </div>
            <div v-if="accountTotalCount > 20" class="platform-directory-pager">
              <AppButton :disabled="accountDirectoryLoading || accountPage <= 1" @click="goToAccountPage(accountPage - 1)">上一页</AppButton>
              <span>{{ accountPage }} / {{ Math.ceil(accountTotalCount / 20) }}</span>
              <AppButton :disabled="accountDirectoryLoading || accountPage * 20 >= accountTotalCount" @click="goToAccountPage(accountPage + 1)">下一页</AppButton>
            </div>
          </template>
          <div v-else class="settings-account-hub" aria-label="添加账号">
            <div class="settings-platform-center">
              <strong>选择平台，添加你的社交媒体账号</strong>
              <p>先选择平台，再填写账号信息和授权配置。</p>
              <PlatformGrid :entries="accountPlatformEntries" @select="selectPlatformAccount" />
            </div>
          </div>
        </template>
      </section>

      <AppModal v-model:open="accountPickerOpen" title="添加账号" :width="1120" centered :footer="null">
        <div class="settings-platform-picker">
          <PlatformGrid class="settings-platform-grid-modal"
            :entries="accountPlatformEntries" @select="selectPlatformAccount" />
        </div>
      </AppModal>

      <AppConfirmModal
        v-model:open="pendingAccountDeleteOpen"
        title="确认删除账号吗？"
        description="删除后这个账号不会再出现在当前工作区的账号列表中。"
        ok-text="确认删除"
        cancel-text="取消"
        :confirm-loading="Boolean(deletingAccountId)"
        :target="pendingAccountDeleteName"
        target-label="将要删除"
        @cancel="closeAccountDelete"
        @confirm="confirmAccountDelete"
      />
    </template>

    <template v-else-if="activeTab === 'models'">
      <slot name="model-settings" />
    </template>

    <AccountProfileSettingsPanel
      v-else-if="state.payload"
      :identity-form="identityForm"
      :payload="state.payload"
      :saving="state.savingIdentity"
      @profile-action="emit('profile-action', $event)"
      @save-identity="emit('save-identity')"
      @update:identity-confirm-password="emit('update:identityConfirmPassword', $event)"
      @update:identity-name="emit('update:identityName', $event)"
      @update:identity-password="emit('update:identityPassword', $event)"
    />
  </div>
</template>

<style scoped src="../styles/SettingsPageView.css"></style>
