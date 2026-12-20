<script setup lang="ts">
import { computed, inject, ref, unref, watch, type MaybeRef } from "vue";
import { Search, Trash2 } from "lucide-vue-next";
import {
  AppAlert,
  AppButton,
  AppInput,
  AppModal,
  AppSelect,
  AppSegmented,
  AppWorkspaceLoading,
} from "@/shared/ui";
import type { PlatformAccountSummary, SettingsOption, SettingsPayload, WorkspacePlatformSummary } from "../api";
import type { AccountConfigTab, AccountRecord } from "../types";
import AccountSummaryCard from "./AccountSummaryCard.vue";
import AccountDirectoryTable from "./AccountDirectoryTable.vue";
import GeneralAccountEditor from "./GeneralAccountEditor.vue";
import AccountProfileSettingsPanel from "./AccountProfileSettingsPanel.vue";
import { ACCOUNT_DIRECTORY_PAGE_SIZE, useSettingsAccountDirectory } from "../model/runtime/useSettingsAccountDirectory";
import { useWorkspacePlatformContext } from "../model/runtime/useWorkspacePlatformContext";
import { useAccountDirectoryStore } from "../model/state/account-directory.store";
import { useAccountDirectoryActions } from "../model/runtime/useAccountDirectoryActions";
import { accountPlatformKey, platformAccountAddBlocker, platformDirectoryEntry } from "../lib/platformDirectory";
import AccountPlatformPicker from "./AccountPlatformPicker.vue";
import PublisherGuide from "@/shared/ui/PublisherGuide.vue";

type AccountForm = AccountRecord & {
  accountId?: string | number | null | undefined;
  audience?: string | undefined;
  positioning?: string | undefined;
  domain?: string | undefined;
  languageTag?: string | undefined;
  visualStyle?: string | undefined;
  avoidTerms?: string | undefined;
  mustPreserve?: string | undefined;
  profileNotes?: string | undefined;
  profileVersion?: number | undefined;
  profileIdentityVersion?: number | undefined;
  profileSchemaVersion?: number | undefined;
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

type AccountFormField = keyof AccountForm;

const accountPickerOpen = ref(false);
const listLayout = ref("cards");
/** 列表视图共用服务端分页和筛选，不各自读取账号。 */
const listLayoutOptions = [{ label: "卡片", value: "cards" }, { label: "表格", value: "table" }];
const accountOrderKeys = ref<string[]>([]);
const draggedAccountKey = ref("");
const dragOverAccountKey = ref("");
const lastAccountDragAt = ref(0);
const matrixManagementEnabled: boolean = false;

const props = defineProps<{
  workspaceId?: string | number | null | undefined;
  accountConfigTab: AccountConfigTab;
  accountForm: AccountForm;
  accountFormMode: string;
  accountListRevision: number;
  editorPlatformKey: string;
  editorPlatformName: string;
  editorPlatformLoading: boolean;
  editorPlatformError: string;
  editorPlatformBlocker: string;
  accountPlatformFilter: string;
  accountView: string;
  activeTab: string;
  deletingAccountId?: string | number | null | undefined;
  identityForm: IdentityForm;
  personaQuickOptions: SettingsOption[];
  showAccountEditor: boolean;
  state: SettingsState;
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
  (event: "reload-editor-platform"): void;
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
}>();

const directoryStore = useAccountDirectoryStore();
const shellSession = inject<MaybeRef<{ permissions?: string[]; activePlatformAccount?: { id?: string | number } | null } | null> | null>("shellSession", null);
const session = computed(() => unref(shellSession));
const permissions = computed(() => session.value?.permissions ?? []);
const canManage = computed(() => permissions.value.includes("account.manage"));
const workspaceDefaultAccountId = computed(() => session.value?.activePlatformAccount?.id == null ? null : String(session.value.activePlatformAccount.id));
const actions = useAccountDirectoryActions({
  workspaceId: () => props.workspaceId == null ? "" : String(props.workspaceId),
  defaultAccountId: () => workspaceDefaultAccountId.value,
  canManage: () => canManage.value,
  onChanged: () => { directoryStore.refresh(); emit("connection-changed"); },
});
const { pendingDelete, replacementDefaultAccountId, error: actionError, busy: actionBusy, loading: actionLoading } = actions;
const replacementPicker = useSettingsAccountDirectory(() => ({
  workspaceId: props.workspaceId, platformKey: "all", visible: Boolean(pendingDelete.value?.identity?.workspaceDefault),
  revision: directoryStore.revision,
}));
const replacementPicked = ref<PlatformAccountSummary | null>(null);
const replacementOptions = computed(() => {
  const candidates = replacementPicker.records.value.filter((account) => account.id !== pendingDelete.value?.account.id);
  if (replacementPicked.value && !candidates.some((item) => item.id === replacementPicked.value?.id)) candidates.unshift(replacementPicked.value);
  return [{ label: "清除空间默认", value: "" }, ...candidates.map((item) => ({ label: `${item.name || "未命名账号"} · ${item.platformName}`, value: item.id }))];
});
const selectedPlatformKey = computed(() => accountPlatformKey(props.accountPlatformFilter) || "all");
const accountDirectory = useSettingsAccountDirectory(() => ({
  workspaceId: props.workspaceId,
  platformKey: selectedPlatformKey.value,
  visible: props.activeTab === "accounts" && !props.showAccountEditor,
  revision: props.accountListRevision,
}));
const {
  records: accountOptions, totalCount: accountTotalCount, workspaceHasAccounts, page: accountPage,
  query: accountSearchText, loading: accountDirectoryLoading, error: accountDirectoryError,
  clearFilters: clearAccountFilters,
  goTo: goToAccountPage,
  load: reloadAccountDirectory,
  search: searchAccountDirectory,
} = accountDirectory;
const accountPageCount = computed(() => Math.max(1, Math.ceil(accountTotalCount.value / ACCOUNT_DIRECTORY_PAGE_SIZE)));
const activePlatformContext = useWorkspacePlatformContext(() => ({
  workspaceId: props.workspaceId, platformKey: selectedPlatformKey.value,
  visible: props.activeTab === "accounts" && !props.showAccountEditor && selectedPlatformKey.value !== "all",
  revision: directoryStore.revision,
}));
const showMatrixView = computed(() => matrixManagementEnabled && props.accountView === "matrix");
const activePlatformLabel = computed(() => activePlatformContext.platform.value?.name
  || (selectedPlatformKey.value === "all" ? "全部平台" : selectedPlatformKey.value));
const isPlatformFiltered = computed(() => selectedPlatformKey.value !== "all");
const hasAccountFilters = computed(() => Boolean(accountSearchText.value.trim()));
const showAccountToolbar = computed(() => workspaceHasAccounts.value === true);
const accountSearchPlaceholder = computed(() =>
  isPlatformFiltered.value ? `搜索${activePlatformLabel.value}账号` : "搜索平台或账号名称"
);
const addAccountLabel = computed(() => (isPlatformFiltered.value ? `新增${activePlatformLabel.value}` : "添加账号"));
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

function accountItemKey(item: PlatformAccountSummary) {
  return item.id;
}

function accountPlatformEntry(item: PlatformAccountSummary) {
  return platformDirectoryEntry({ platformKey: item.platformKey, name: item.platformName });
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
  if (props.workspaceId != null) directoryStore.select(String(props.workspaceId), item.id);
  emit("edit-account", item.id || null);
}

function openAccountDelete(item: PlatformAccountSummary) {
  replacementPicked.value = null;
  actions.openDelete(item);
}
function selectReplacement(value: unknown) {
  replacementDefaultAccountId.value = String(value ?? "");
  replacementPicked.value = replacementPicker.records.value.find((item) => item.id === value) ?? null;
}

function openAccountPicker() {
  if (!canManage.value) return;
  if (isPlatformFiltered.value) {
    const platform = activePlatformContext.platform.value;
    if (platform && !platformAccountAddBlocker(platform)) emit("open-platform-account", platform.platformKey);
    return;
  }
  accountPickerOpen.value = true;
}

function selectPlatformAccount(platform: WorkspacePlatformSummary, configTab?: AccountConfigTab) {
  accountPickerOpen.value = false;
  if (configTab) emit("open-platform-account", platform.platformKey, configTab);
  else emit("open-platform-account", platform.platformKey);
}

function accountSaved() {
  clearAccountFilters();
  directoryStore.refresh();
  emit("cancel-new-account");
}

function switchAccountView(view: "accounts" | "matrix") {
  emit("change-account-view", view);
}

watch(
  () => accountOptions.value.map(accountItemKey).join("|"),
  () => {
    const availableKeys = new Set(accountOptions.value.map(accountItemKey));
    accountOrderKeys.value = accountOrderKeys.value.filter((key) => availableKeys.has(key));
  },
  { immediate: true }
);
watch(() => props.workspaceId, () => {
  accountPickerOpen.value = false;
  replacementPicked.value = null;
  accountOrderKeys.value = [];
  handleAccountDragEnd();
});
</script>

<template>
  <div class="settings-page-vue" :class="{ 'settings-page-account-editor': activeTab === 'accounts' && showAccountEditor }">
    <AppAlert v-if="state.error" type="error" show-icon :message="state.error" />

    <AppWorkspaceLoading v-if="state.loading && !state.payload" />

    <template v-else-if="activeTab === 'accounts'">
      <section v-if="showAccountEditor" class="settings-section settings-section-account-editor">
        <AppWorkspaceLoading v-if="state.loading || editorPlatformLoading" />
        <div v-else-if="editorPlatformError || (accountFormMode === 'new' && editorPlatformBlocker)" class="settings-account-platform-empty">
          <p role="alert">{{ editorPlatformError || editorPlatformBlocker }}</p>
          <AppButton v-if="editorPlatformError" @click="emit('reload-editor-platform')">重新读取平台</AppButton>
          <AppButton @click="emit('cancel-new-account')">返回账号</AppButton>
        </div>
        <GeneralAccountEditor
          v-else
          :workspace-id="workspaceId ?? null"
          :platform-key="editorPlatformKey"
          :platform-name="editorPlatformName"
          :account-id="accountForm.accountId ?? null"
          :theme-options="themeOptions"
          :config-tab="accountConfigTab"
          @saved="accountSaved"
          @cancel="emit('cancel-new-account')"
          @connection-changed="emit('connection-changed')"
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
          <div v-if="activePlatformContext.error.value" class="settings-account-platform-empty compact">
            <p role="alert">{{ activePlatformContext.error.value }}</p>
            <AppButton :loading="activePlatformContext.loading.value" @click="activePlatformContext.load">重新读取平台</AppButton>
          </div>
          <div v-if="showAccountToolbar" class="settings-account-search-area" aria-label="账号搜索与筛选">
            <div class="settings-account-toolbar">
              <div class="settings-account-toolbar-title">
                <strong>{{ activePlatformLabel }}</strong>
              </div>
              <div class="flex flex-wrap items-center justify-end gap-3">
                <PublisherGuide :platform-key="selectedPlatformKey" />
                <AppSegmented v-model:value="listLayout" :options="listLayoutOptions" aria-label="账号列表视图" />
                <AppButton v-if="canManage" type="primary" class="settings-account-add-button"
                  :disabled="isPlatformFiltered && (activePlatformContext.loading.value || !activePlatformContext.platform.value || Boolean(platformAccountAddBlocker(activePlatformContext.platform.value)))"
                  @click="openAccountPicker">{{ addAccountLabel }}</AppButton>
              </div>
            </div>
              <form class="settings-account-tools" role="search" aria-label="搜索社交账号" @submit.prevent="searchAccountDirectory">
                <div class="studio-workspace-search-group settings-account-search-group">
                  <label class="settings-account-search studio-workspace-search" aria-label="搜索平台或账号名称">
                    <Search aria-hidden="true" />
                    <AppInput
                      v-model:value="accountSearchText"
                      type="search"
                      :placeholder="accountSearchPlaceholder"
                      aria-label="搜索平台或账号名称"
                    />
                  </label>
                  <AppButton type="primary" html-type="submit" class="settings-account-search-button">搜索</AppButton>
                </div>
                <AppButton v-if="hasAccountFilters" @click="clearAccountFilters">重置</AppButton>
              </form>

          </div>
          <div v-if="accountDirectoryLoading" class="settings-account-platform-empty compact" role="status">正在读取账号</div>
          <div v-else-if="accountDirectoryError" class="settings-account-platform-empty compact">
            <AppButton @click="reloadAccountDirectory">重新读取账号</AppButton>
          </div>
          <template v-else-if="accountTotalCount">
            <AccountDirectoryTable v-if="listLayout === 'table'" :accounts="accountOptions" :deleting-account-id="deletingAccountId"
              :can-manage="canManage" :busy="actionBusy"
              @edit="openAccountEditor" @delete="openAccountDelete" />
            <div v-else class="settings-account-card-grid">
              <AccountSummaryCard
                v-for="item in orderedFilteredAccounts"
                :key="accountItemKey(item)"
                :account="item"
                :activation-label="`配置${item.name || '未命名'}账号`"
                :platform-entry="accountPlatformEntry(item)"
                :dragging="draggedAccountKey === accountItemKey(item)"
                :drop-target="dragOverAccountKey === accountItemKey(item)"
                :selected="directoryStore.selectedAccount?.workspaceId === String(workspaceId) && directoryStore.selectedAccount?.accountId === item.id"
                :draggable="true"
                @activate="openAccountEditor(item)"
                @drag-start="handleAccountDragStart($event, item)"
                @drag-over="handleAccountDragOver($event, item)"
                @drop="handleAccountDrop($event, item)"
                @drag-end="handleAccountDragEnd"
              >
                <template v-if="canManage" #top-actions>
                  <AppButton type="text" size="small" danger :icon="Trash2" :disabled="actionBusy"
                    :aria-label="`删除${item.name || '未命名'}账号`" title="删除账号" @click="openAccountDelete(item)" />
                </template>
              </AccountSummaryCard>
            </div>
            <div v-if="accountTotalCount > ACCOUNT_DIRECTORY_PAGE_SIZE" class="platform-directory-pager">
              <AppButton :disabled="accountDirectoryLoading || accountPage <= 1" @click="goToAccountPage(accountPage - 1)">上一页</AppButton>
              <span>{{ accountPage }} / {{ accountPageCount }}</span>
              <AppButton :disabled="accountDirectoryLoading || accountPage >= accountPageCount" @click="goToAccountPage(accountPage + 1)">下一页</AppButton>
            </div>
          </template>
          <div v-else-if="workspaceHasAccounts" class="settings-account-platform-empty compact" role="status">
            <p>{{ hasAccountFilters ? "没有匹配的账号" : "暂无已配置账号" }}</p>
            <AppButton v-if="hasAccountFilters" @click="clearAccountFilters">清空筛选</AppButton>
            <AppButton v-else-if="canManage" @click="openAccountPicker">{{ addAccountLabel }}</AppButton>
          </div>
          <div v-else-if="workspaceHasAccounts === false" class="settings-account-hub" aria-label="添加账号">
            <PublisherGuide v-if="!showAccountToolbar" />
            <h2 v-if="!canManage">当前工作空间暂无账号</h2>
            <p v-if="!canManage">请联系工作空间管理员添加账号。</p>
            <AccountPlatformPicker class="account-platform-workspace" :title="canManage ? '选择平台，添加账号' : undefined" :workspace-id="workspaceId" :visible="!accountPickerOpen" :readonly="!canManage" @select="selectPlatformAccount" />
          </div>
        </template>
      </section>

      <AppModal v-model:open="accountPickerOpen" title="添加账号" width="min(1400px, calc(100vw - 32px))" centered :footer="null"
        class="flex flex-col" body-class="p-3 sm:px-9 [scrollbar-width:none] [&::-webkit-scrollbar]:hidden">
        <template #header-content><span class="sr-only">添加账号</span></template>
        <AccountPlatformPicker title="选择平台，添加账号" :workspace-id="workspaceId" :visible="accountPickerOpen" @select="selectPlatformAccount" />
      </AppModal>

      <AppModal :open="Boolean(pendingDelete)" title="删除账号" size="md" description="账号将从空间目录移除；已有作品、发送记录和已提交任务继续按原记录保留。"
        :closable="!actionBusy" :mask-closable="!actionBusy" @update:open="!$event && actions.close()">
        <p class="mb-4 text-[14px] font-medium leading-5">{{ pendingDelete?.account.name }}</p>
        <p v-if="actionLoading" role="status">正在核对删除目标</p>
        <div v-if="pendingDelete?.identity?.workspaceDefault" class="space-y-3">
          <p class="text-[14px] leading-5 text-studio-secondary">这是空间默认账号。请选择替代账号或明确清除空间默认，删除与默认修改会一起提交。</p>
          <AppInput v-model:value="replacementPicker.query.value" type="search" placeholder="搜索替代账号" aria-label="搜索替代默认账号" />
          <AppSelect :value="replacementDefaultAccountId" :options="replacementOptions" :loading="replacementPicker.loading.value"
            :disabled="actionBusy" aria-label="删除后的空间默认" @update:value="selectReplacement" />
          <AppAlert v-if="replacementPicker.error.value" type="warning" show-icon :message="replacementPicker.error.value" />
          <div v-if="replacementPicker.totalCount.value > ACCOUNT_DIRECTORY_PAGE_SIZE" class="flex items-center gap-3">
            <AppButton size="small" :disabled="replacementPicker.page.value <= 1 || replacementPicker.loading.value" @click="replacementPicker.goTo(replacementPicker.page.value - 1)">上一页</AppButton>
            <span class="text-[12px]">{{ replacementPicker.page.value }} / {{ Math.ceil(replacementPicker.totalCount.value / ACCOUNT_DIRECTORY_PAGE_SIZE) }}</span>
            <AppButton size="small" :disabled="replacementPicker.page.value * ACCOUNT_DIRECTORY_PAGE_SIZE >= replacementPicker.totalCount.value || replacementPicker.loading.value" @click="replacementPicker.goTo(replacementPicker.page.value + 1)">下一页</AppButton>
          </div>
        </div>
        <AppAlert v-if="actionError" type="warning" show-icon :message="actionError" class="mt-3" />
        <AppButton v-if="actionError" class="mt-3" :disabled="actionBusy || actionLoading" @click="actions.readDeleteIdentity">核对最新目标后再确认</AppButton>
        <template #footer>
          <AppButton :disabled="actionBusy" @click="actions.close">取消</AppButton>
          <AppButton type="primary" danger :loading="actionBusy" :disabled="actionLoading || !pendingDelete?.identity" @click="actions.confirmDelete">确认删除{{ pendingDelete?.identity?.workspaceDefault ? replacementDefaultAccountId ? '并替换空间默认' : '并清除空间默认' : '' }}</AppButton>
        </template>
      </AppModal>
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
