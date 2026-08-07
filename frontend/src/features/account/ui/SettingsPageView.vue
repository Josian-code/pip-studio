<script setup lang="ts">
import { computed, ref, watch } from "vue";
import { CalendarClock, CircleUserRound, Pencil, QrCode, Search, Target, Trash2 } from "lucide-vue-next";
import { PlatformGrid, PlatformLogo, normalizePlatformKey, platformEntries } from "@/entities/platform";
import type { PlatformEntry } from "@/entities/platform";
import {
  AppAlert,
  AppButton,
  AppConfirmModal,
  AppInput,
  AppModal,
  AppSelect,
  AppTooltip,
  AppWorkspaceLoading,
} from "@/shared/ui";
import type { SettingsAccountListItem, SettingsOption, SettingsPayload } from "../api";
import type { AccountConfigTab, AccountRecord } from "../types";
import AccountConfigEditor from "./AccountConfigEditor.vue";
import AccountProfileSettingsPanel from "./AccountProfileSettingsPanel.vue";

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
  wechatAuthor?: string | undefined;
  wechatSecret?: string | undefined;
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
type LooseRecord = Record<string, unknown>;

const accountSearchText = ref("");
const accountOwnerFilter = ref("all");
const accountPickerOpen = ref(false);
const accountOrderKeys = ref<string[]>([]);
const accountPublisherFilter = ref("all");
const accountStatusFilter = ref("all");
const draggedAccountKey = ref("");
const dragOverAccountKey = ref("");
const lastAccountDragAt = ref(0);
const pendingAccountDelete = ref<SettingsAccountListItem | null>(null);
const wechatAuthOpen = ref(false);
const matrixManagementEnabled: boolean = false;
const defaultPlatformEntry = (platformEntries.find((entry) => entry.key === "wechat-official") ||
  platformEntries[0]) as PlatformEntry;
const accountStatusFilterOptions = [
  { label: "全部状态", value: "all" },
  { label: "已启用", value: "active" },
  { label: "未启用", value: "inactive" },
];
const accountOwnerFilterOptions = [{ label: "全部负责人", value: "all" }];
const accountPublisherFilterOptions = [{ label: "选择发布人", value: "all" }];
const workspaceSelectPopupClass = "studio-workspace-select-popover";

function asRecord(value: unknown): LooseRecord {
  return value && typeof value === "object" ? (value as LooseRecord) : {};
}

const props = defineProps<{
  accountConfigTab: AccountConfigTab;
  accountForm: AccountForm;
  accountFormMode: string;
  accountPlatformFilter: string;
  accountOptions: SettingsAccountListItem[];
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
const activePlatform = computed(() => platformEntries.find((item) => item.key === selectedPlatformKey.value) || null);
const accountPlatformEntries = computed(() => platformEntries.filter((item) => item.key !== "other"));
const showMatrixView = computed(() => matrixManagementEnabled && props.accountView === "matrix");
const activePlatformLabel = computed(() => activePlatform.value?.label || "全部平台");
const isPlatformFiltered = computed(() => selectedPlatformKey.value !== "all" && Boolean(activePlatform.value));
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
const filteredPlatformEntries = computed(() => {
  const keyword = accountSearchText.value.trim().toLowerCase();
  if (!keyword) return accountPlatformEntries.value;
  return accountPlatformEntries.value.filter((item) => {
    const text = `${item.label} ${item.description || ""}`.toLowerCase();
    return text.includes(keyword);
  });
});
const filteredAccounts = computed(() => {
  const byPlatform =
    selectedPlatformKey.value === "all"
      ? props.accountOptions
      : props.accountOptions.filter((item) => accountPlatformKey(item) === selectedPlatformKey.value);
  const keyword = accountSearchText.value.trim().toLowerCase();
  if (!keyword) return byPlatform;
  return byPlatform.filter((item) => {
    const text = `${item.name || ""} ${item.wechatAuthor || ""} ${item.topics?.join(" ") || ""}`.toLowerCase();
    return text.includes(keyword);
  });
});
const orderedFilteredAccounts = computed(() => {
  const visibleAccounts = filteredAccounts.value;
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
  if (!props.accountOptions.length) {
    return isPlatformFiltered.value ? `暂无${activePlatformLabel.value}账号` : "暂无账号";
  }
  if (isPlatformFiltered.value) {
    return `${filteredAccounts.value.length} 个账号`;
  }
  return `${filteredAccounts.value.length}/${props.accountOptions.length} 个账号`;
});

function accountItemKey(item: SettingsAccountListItem) {
  const record = asRecord(item);
  return String(
    item.id ||
      record["accountId"] ||
      `${accountPlatformKey(item)}:${item.name || "未命名账号"}:${item.wechatAuthor || ""}`
  );
}

function accountPlatformKey(item: SettingsAccountListItem) {
  const record = asRecord(item);
  return normalizePlatformKey(item.platformKey || record["platform"]);
}

function accountPlatformEntry(item: SettingsAccountListItem) {
  return platformEntries.find((entry) => entry.key === accountPlatformKey(item)) || defaultPlatformEntry;
}

function accountInitial(item: SettingsAccountListItem) {
  return String(item.name || item.wechatAuthor || "公")
    .trim()
    .slice(0, 1);
}

function accountTopicLabel(item: SettingsAccountListItem) {
  const topics = Array.isArray(item.topics) ? item.topics.filter(Boolean) : [];
  return topics.length ? topics.slice(0, 2).join(" / ") : item.audience || "未设置定位";
}

function accountPlanLabel(item: SettingsAccountListItem) {
  return item.active ? "当前使用" : "可切换账号";
}

function accountAvatarUrl(item: SettingsAccountListItem) {
  const maybeAvatar = item as SettingsAccountListItem & {
    avatar?: unknown;
    avatarUrl?: unknown;
  };
  return String(maybeAvatar.avatarUrl || maybeAvatar.avatar || "").trim();
}

function reorderAccountCards(sourceKey: string, targetKey: string) {
  if (!sourceKey || !targetKey || sourceKey === targetKey) return;

  const allKeys = props.accountOptions.map(accountItemKey);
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

function handleAccountDragStart(event: DragEvent, item: SettingsAccountListItem) {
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

function handleAccountDragOver(event: DragEvent, item: SettingsAccountListItem) {
  if (!draggedAccountKey.value) return;
  const key = accountItemKey(item);
  if (key === draggedAccountKey.value) return;
  event.preventDefault();
  dragOverAccountKey.value = key;
  if (event.dataTransfer) {
    event.dataTransfer.dropEffect = "move";
  }
}

function handleAccountDrop(event: DragEvent, item: SettingsAccountListItem) {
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

function openAccountEditor(item: SettingsAccountListItem) {
  if (Date.now() - lastAccountDragAt.value < 250) return;
  emit("edit-account", item.id || null);
}

function openAccountDelete(item: SettingsAccountListItem) {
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
  if (isPlatformFiltered.value) {
    openSelectedPlatformAccount();
    return;
  }
  accountPickerOpen.value = true;
}

function openSelectedPlatformAccount() {
  if (!activePlatform.value) {
    accountPickerOpen.value = true;
    return;
  }
  if (activePlatform.value.key === "wechat-official") {
    openWechatConfig();
    return;
  }
  emit("open-platform-account", activePlatform.value.key);
}

function selectPlatformAccount(platform: PlatformEntry | string) {
  const platformKey = normalizePlatformKey(typeof platform === "string" ? platform : platform.key);
  accountPickerOpen.value = false;
  if (platformKey === "wechat-official") {
    wechatAuthOpen.value = true;
    return;
  }
  emit("open-platform-account", platformKey);
}

function openWechatConfig() {
  wechatAuthOpen.value = false;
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
  () => props.accountOptions.map(accountItemKey).join("|"),
  () => {
    const availableKeys = new Set(props.accountOptions.map(accountItemKey));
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
        <AccountConfigEditor
          :account-config-tab="accountConfigTab"
          :account-form="accountForm"
          :tail-config="tailConfig"
          :account-form-mode="accountFormMode"
          :saving="state.savingAccount"
          :theme-options="themeOptions"
          :persona-quick-options="personaQuickOptions"
          :tone-quick-options="toneQuickOptions"
          @update:account-config-tab="emit('update:accountConfigTab', $event)"
          @set-sticker-size-from-ratio="emit('set-account-sticker-size-from-ratio', $event)"
          @sync-sticker-custom-size="emit('sync-account-sticker-custom-size')"
          @cancel="emit('cancel-new-account')"
          @save="emit('save-account')"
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
              <AppSelect
                v-model:value="accountStatusFilter"
                class="settings-account-filter-select studio-workspace-select"
                aria-label="账号状态筛选"
                :options="accountStatusFilterOptions"
                :popup-class-name="workspaceSelectPopupClass"
              />
              <AppSelect
                v-model:value="accountOwnerFilter"
                class="settings-account-filter-select studio-workspace-select"
                aria-label="负责人筛选"
                :options="accountOwnerFilterOptions"
                :popup-class-name="workspaceSelectPopupClass"
              />
              <AppSelect
                v-model:value="accountPublisherFilter"
                class="settings-account-filter-select settings-account-filter-select--wide studio-workspace-select"
                aria-label="发布人筛选"
                :options="accountPublisherFilterOptions"
                :popup-class-name="workspaceSelectPopupClass"
              />
              <AppButton type="primary" class="settings-account-add-button" @click="openAccountPicker">
                {{ addAccountLabel }}
              </AppButton>
            </div>
          </div>

          <div v-if="!accountOptions.length" class="settings-account-hub" aria-label="添加账号">
            <div v-if="isPlatformFiltered" class="settings-account-platform-empty">
              <strong>{{ activePlatformLabel }}</strong>
              <p>还没有配置{{ activePlatformLabel }}账号，先完成授权和账号基础配置。</p>
              <AppButton type="primary" @click="openAccountPicker">{{ addAccountLabel }}</AppButton>
            </div>
            <div v-else class="settings-platform-center">
              <PlatformGrid :entries="filteredPlatformEntries" @select="selectPlatformAccount" />
            </div>
          </div>

          <div v-else class="settings-account-card-grid">
            <template v-if="orderedFilteredAccounts.length">
              <article
                v-for="item in orderedFilteredAccounts"
                :key="accountItemKey(item)"
                class="settings-account-card"
                :class="{
                  'is-dragging': draggedAccountKey === accountItemKey(item),
                  'is-drop-target': dragOverAccountKey === accountItemKey(item),
                }"
                draggable="true"
                role="button"
                tabindex="0"
                :aria-label="`编辑${item.name || '未命名公众号'}账号，拖动可排序`"
                @click="openAccountEditor(item)"
                @keydown.enter.prevent="openAccountEditor(item)"
                @keydown.space.prevent="openAccountEditor(item)"
                @dragstart="handleAccountDragStart($event, item)"
                @dragover="handleAccountDragOver($event, item)"
                @drop="handleAccountDrop($event, item)"
                @dragend="handleAccountDragEnd"
              >
                <PlatformLogo
                  class="settings-account-platform-watermark"
                  :entry="accountPlatformEntry(item)"
                  aria-hidden="true"
                />
                <div class="settings-account-card-top">
                  <span class="settings-account-avatar" aria-hidden="true">
                    <img v-if="accountAvatarUrl(item)" :src="accountAvatarUrl(item)" alt="" draggable="false" />
                    <span v-else>{{ accountInitial(item) }}</span>
                  </span>
                  <div class="settings-account-title">
                    <strong>{{ item.name || "未命名公众号" }}</strong>
                    <span>{{ item.active ? "当前账号" : accountPlatformEntry(item).label }}</span>
                  </div>
                </div>

                <dl class="settings-account-meta">
                  <div>
                    <dt>
                      <CircleUserRound />
                      <span>负责人</span>
                    </dt>
                    <dd>{{ item.wechatAuthor || "未设置" }}</dd>
                  </div>
                  <div>
                    <dt>
                      <Target />
                      <span>定位</span>
                    </dt>
                    <dd>{{ accountTopicLabel(item) }}</dd>
                  </div>
                  <div>
                    <dt>
                      <CalendarClock />
                      <span>计划</span>
                    </dt>
                    <dd>{{ accountPlanLabel(item) }}</dd>
                  </div>
                </dl>

                <div
                  class="settings-account-card-foot"
                  data-account-card-action
                  @click.stop
                  @dragstart.stop
                  @mousedown.stop
                >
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
                </div>
              </article>
            </template>
            <div v-else class="settings-account-platform-empty compact">
              <strong>暂无{{ activePlatformLabel }}账号</strong>
              <p>当前筛选下没有账号，新增后会显示在这里。</p>
              <AppButton type="primary" @click="openAccountPicker">{{ addAccountLabel }}</AppButton>
            </div>
          </div>
        </template>
      </section>

      <AppModal v-model:open="accountPickerOpen" title="添加账号" :width="1120" centered :footer="null">
        <div class="settings-platform-picker">
          <PlatformGrid
            class="settings-platform-grid-modal"
            :entries="accountPlatformEntries"
            @select="selectPlatformAccount"
          />
        </div>
      </AppModal>

      <AppModal v-model:open="wechatAuthOpen" title="微信授权" :width="520" centered :footer="null">
        <div class="settings-wechat-auth">
          <div class="settings-wechat-qr-panel">
            <div class="settings-wechat-qr" aria-label="微信扫码授权二维码">
              <QrCode aria-hidden="true" />
            </div>
            <strong>扫码授权微信公众号</strong>
            <p>这里后续展示实时授权二维码。当前先用模拟扫码进入配置页面。</p>
            <AppButton type="primary" @click="openWechatConfig">模拟扫码成功，进入配置</AppButton>
          </div>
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
