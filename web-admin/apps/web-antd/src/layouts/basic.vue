<script lang="ts" setup>
import type { NotificationItem } from '@vben/layouts';

import { computed, ref, watch } from 'vue';
import { useRouter } from 'vue-router';

import {
  AuthenticationLoginExpiredModal,
  VbenIconButton,
} from '@vben/common-ui';
import { useWatermark } from '@vben/hooks';
import { LayoutGrid, LockKeyhole } from '@vben/icons';
import {
  BasicLayout,
  LockScreen,
  Notification,
  UserDropdown,
} from '@vben/layouts';
import { preferences, usePreferences } from '@vben/preferences';
import { useAccessStore, useUserStore } from '@vben/stores';

import { getPipFrontendBase } from '#/lib/pip-entry';
import { $t } from '#/locales';
import { useAuthStore } from '#/store';
import LoginForm from '#/views/_core/authentication/login.vue';

const notifications = ref<NotificationItem[]>([]);
const userDropdownRef = ref<null | {
  openLockScreen: () => void;
}>(null);
const userStore = useUserStore();
const authStore = useAuthStore();
const accessStore = useAccessStore();
const router = useRouter();
const { destroyWatermark, updateWatermark } = useWatermark();
const { isDark } = usePreferences();

const showDot = computed(() =>
  notifications.value.some((item) => !item.isRead),
);

const frontendBase = getPipFrontendBase(import.meta.env.BASE_URL);
const menus = computed(() => [
  {
    handler: () => router.push({ name: 'Profile' }),
    icon: 'lucide:user',
    text: $t('page.auth.profile'),
  },
]);

const avatar = computed(() => {
  return userStore.userInfo?.avatar || preferences.app.defaultAvatar;
});

async function handleLogout() {
  await authStore.logout(false);
}

function handleReturnToClient() {
  window.location.assign(`${frontendBase}#/ideas`);
}

function handleOpenLockScreen() {
  userDropdownRef.value?.openLockScreen();
}

function handleNoticeClear() {
  notifications.value = [];
}

function markRead(id: number | string) {
  const item = notifications.value.find((notification) => {
    return notification.id === id;
  });
  if (item) item.isRead = true;
}

function remove(id: number | string) {
  notifications.value = notifications.value.filter((item) => item.id !== id);
}

function handleMakeAll() {
  notifications.value.forEach((item) => {
    item.isRead = true;
  });
}

function handleNoticeClick(item: NotificationItem) {
  if (!item.link) return;
  if (/^https?:\/\//.test(item.link)) {
    window.open(item.link, '_blank', 'noopener,noreferrer');
    return;
  }
  router.push({
    path: item.link,
    query: item.query ?? {},
    state: item.state,
  });
}

function handleNoticeViewAll() {
  // 当前后端尚未提供通知列表接口，保留 Vben 官方“查看全部”交互出口。
}

watch(
  () => ({
    content: preferences.app.watermarkContent,
    enable: preferences.app.watermark,
    isDark: isDark.value,
  }),
  async ({ content, enable, isDark: isDarkValue }) => {
    if (!enable) {
      destroyWatermark();
      return;
    }
    const watermarkColor = isDarkValue
      ? 'rgba(255, 255, 255, 0.12)'
      : 'rgba(0, 0, 0, 0.12)';
    await updateWatermark({
      advancedStyle: {
        colorStops: [
          { color: watermarkColor, offset: 0 },
          { color: watermarkColor, offset: 1 },
        ],
        type: 'linear',
      },
      content:
        content ||
        `${userStore.userInfo?.username} - ${userStore.userInfo?.realName}`,
    });
  },
  { immediate: true },
);
</script>

<template>
  <BasicLayout @clear-preferences-and-logout="handleLogout">
    <template #header-right-170>
      <VbenIconButton
        aria-label="返回客户端"
        class="mr-1"
        tooltip="返回客户端"
        @click="handleReturnToClient"
      >
        <LayoutGrid class="size-4" />
      </VbenIconButton>
    </template>

    <template #header-right-180>
      <VbenIconButton
        aria-label="锁定屏幕"
        class="mr-1"
        tooltip="锁定屏幕"
        @click="handleOpenLockScreen"
      >
        <LockKeyhole class="size-4" />
      </VbenIconButton>
    </template>

    <template #user-dropdown>
      <UserDropdown
        ref="userDropdownRef"
        :avatar
        :description="userStore.userInfo?.desc"
        :menus
        :show-lock-screen-menu="false"
        :text="userStore.userInfo?.realName"
        tag-text="Admin"
        @clear-preferences-and-logout="handleLogout"
        @logout="handleLogout"
      />
    </template>

    <template #notification>
      <Notification
        :dot="showDot"
        :notifications="notifications"
        @clear="handleNoticeClear"
        @make-all="handleMakeAll"
        @on-click="handleNoticeClick"
        @read="(item) => item.id && markRead(item.id)"
        @remove="(item) => item.id && remove(item.id)"
        @view-all="handleNoticeViewAll"
      />
    </template>

    <template #extra>
      <AuthenticationLoginExpiredModal
        v-model:open="accessStore.loginExpired"
        :avatar
      >
        <LoginForm />
      </AuthenticationLoginExpiredModal>
    </template>

    <template #lock-screen>
      <LockScreen :avatar @to-login="handleLogout" />
    </template>
  </BasicLayout>
</template>
