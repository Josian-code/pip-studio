<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from "vue";
import {
  ChevronRight,
  Check,
  CreditCard,
  HelpCircle,
  LogOut,
  Moon,
  Settings,
  Sparkles,
  UserPlus,
} from "lucide-vue-next";

import { appendQuery } from "@/shared/lib/query";
import {
  AUTH_ACCOUNTS_CHANGED_EVENT,
  readAuthAccounts,
  type AuthAccountSnapshot,
} from "@/shared/api/auth-token";
import { AppButton, AppMenu, AppMenuItem, AppPopover } from "@/shared/ui";
import type { ShellLayoutSession } from "../types";

interface AccountMenuProps {
  placement?: string | undefined;
  session?: ShellLayoutSession | undefined;
}

const props = withDefaults(defineProps<AccountMenuProps>(), {
  placement: "rightBottom",
  session: () => ({ user: null }),
});

const emit = defineEmits<{
  go: [path: string];
  "utility-menu": [action: string];
}>();

const accountSwitcherOpen = ref(false);
const addedAccounts = ref<AuthAccountSnapshot[]>([]);
const displayName = computed(() => props.session.user?.nickname || props.session.user?.name || "未登录");
const userInitial = computed(() => (displayName.value || "U").slice(0, 1).toUpperCase());
const userEmail = computed(() => String(props.session.user?.["email"] || "未绑定邮箱"));
const userAvatar = computed(() => String(props.session.user?.["avatarUrl"] || props.session.user?.["avatar"] || ""));
const userRoleLabel = computed(() => (props.session.user?.role === "admin" ? "管理员" : "个人中心"));
const currentUserId = computed(() => props.session.user?.["id"]);
const visibleAddedAccounts = computed(() =>
  addedAccounts.value.filter((item) => {
    if (currentUserId.value === undefined || currentUserId.value === null || item.userId === undefined) return true;
    return String(item.userId) !== String(currentUserId.value);
  })
);

function settingsPath(section: string) {
  return appendQuery("/settings", { section });
}

function modelSettingsPath(modelType: string) {
  return appendQuery("/settings", { section: "models", modelType });
}

function toggleAccountSwitcher() {
  accountSwitcherOpen.value = !accountSwitcherOpen.value;
}

function go(path: string, close?: () => void) {
  accountSwitcherOpen.value = false;
  emit("go", path);
  close?.();
}

function openAccountAdd(close?: () => void) {
  accountSwitcherOpen.value = false;
  emit("utility-menu", "account-add");
  close?.();
}

function openAccountManage(close?: () => void) {
  accountSwitcherOpen.value = false;
  emit("utility-menu", "account-manage");
  close?.();
}

function refreshAddedAccounts() {
  addedAccounts.value = readAuthAccounts();
}

function accountInitial(account: AuthAccountSnapshot) {
  return (account.displayName || account.loginName || "U").slice(0, 1).toUpperCase();
}

onMounted(() => {
  refreshAddedAccounts();
  window.addEventListener(AUTH_ACCOUNTS_CHANGED_EVENT, refreshAddedAccounts);
});

onBeforeUnmount(() => {
  window.removeEventListener(AUTH_ACCOUNTS_CHANGED_EVENT, refreshAddedAccounts);
});
</script>

<template>
  <AppPopover trigger="click" :placement="placement" overlay-class-name="studio-account-popover">
    <template #default="{ open }">
      <AppButton
        class="studio-user-mini"
        :class="{ open }"
        type="text"
        aria-label="个人中心"
        @click="accountSwitcherOpen = false"
      >
        <span class="studio-user-avatar">{{ userInitial }}</span>
        <div>
          <strong>{{ displayName }}</strong>
          <span>{{ userRoleLabel }}</span>
        </div>
      </AppButton>
    </template>
    <template #content="{ close }">
      <div class="studio-account-menu">
        <div class="studio-account-menu-head">
          <span>账户</span>
          <div
            class="studio-account-profile"
            role="button"
            tabindex="0"
            @click="toggleAccountSwitcher"
            @keydown.enter.prevent="toggleAccountSwitcher"
            @keydown.space.prevent="toggleAccountSwitcher"
          >
            <span class="studio-account-avatar" aria-hidden="true">
              <img v-if="userAvatar" :src="userAvatar" alt="" draggable="false" />
              <span v-else>{{ userInitial }}</span>
            </span>
            <span class="studio-account-identity">
              <strong>{{ displayName }}</strong>
              <small>{{ userEmail }}</small>
            </span>
            <ChevronRight />
          </div>
        </div>

        <AppMenu class="studio-account-menu-section" aria-label="账户设置">
          <AppMenuItem @click="go(settingsPath('profile'), close)">
            <Settings />
            <span>我的账户</span>
            <ChevronRight class="studio-account-chevron" />
          </AppMenuItem>
          <AppMenuItem @click="emit('utility-menu', 'theme')">
            <Moon />
            <span>主题</span>
            <ChevronRight class="studio-account-chevron" />
          </AppMenuItem>
          <AppMenuItem @click="emit('utility-menu', 'protocol')">
            <HelpCircle />
            <span>帮助和资源</span>
            <ChevronRight class="studio-account-chevron" />
          </AppMenuItem>
          <AppMenuItem @click="go(modelSettingsPath('llm'), close)">
            <Sparkles />
            <span>模型配置</span>
          </AppMenuItem>
          <AppMenuItem @click="emit('utility-menu', 'changelog')">
            <CreditCard />
            <span>购买记录</span>
          </AppMenuItem>
        </AppMenu>

        <AppMenu class="studio-account-menu-section" aria-label="账户操作">
          <AppMenuItem class="danger" @click="emit('utility-menu', 'logout')">
            <LogOut />
            <span>退出</span>
          </AppMenuItem>
        </AppMenu>
      </div>

      <div v-if="accountSwitcherOpen" class="studio-account-switcher-popover">
        <strong>账号管理</strong>
        <AppMenuItem class="studio-account-current">
          <span class="studio-account-avatar small">
            <img v-if="userAvatar" :src="userAvatar" alt="" draggable="false" />
            <span v-else>{{ userInitial }}</span>
          </span>
          <span class="studio-account-identity">
            <strong>{{ displayName }}</strong>
            <small>{{ userEmail }}</small>
          </span>
          <Check />
        </AppMenuItem>
        <AppMenuItem
          v-for="account in visibleAddedAccounts"
          :key="`${account.userId || account.loginName || account.tokenValue}`"
          class="studio-account-saved"
          disabled
        >
          <span class="studio-account-avatar small">
            <img v-if="account.avatarUrl" :src="account.avatarUrl" alt="" draggable="false" />
            <span v-else>{{ accountInitial(account) }}</span>
          </span>
          <span class="studio-account-identity">
            <strong>{{ account.displayName }}</strong>
            <small>{{ account.loginName || "已认证账号" }}</small>
          </span>
          <small class="studio-account-saved-state">已添加</small>
        </AppMenuItem>
        <AppMenuItem @click="openAccountAdd(close)">
          <UserPlus />
          <span>添加账号</span>
        </AppMenuItem>
        <AppMenuItem @click="openAccountManage(close)">
          <Settings />
          <span>管理账号</span>
        </AppMenuItem>
      </div>
    </template>
  </AppPopover>
</template>
