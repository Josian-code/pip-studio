<script setup lang="ts">
import { computed } from "vue";

import { portalNavItems } from "../../config/portal-content";
import { resolvePortalUserNavSummary } from "../../model/portalSession";
import type { PortalAuthMode } from "../../model/usePortalAuthRuntime";
import { AppPopover } from "@/shared/ui";

import "../styles/portal-nav.css";

const brandIconSrc = `${import.meta.env.BASE_URL}assets/images/brand-assets/pip-brand-icon.png`;

const props = defineProps<{
  session?: unknown;
}>();

const emit = defineEmits<{
  "go-dashboard": [];
  "go-route": [path: string];
  logout: [];
  "open-auth": [mode: PortalAuthMode];
}>();

type PortalUserMenuItem = {
  label: string;
  path?: string | undefined;
  action?: "logout" | undefined;
  danger?: boolean | undefined;
};

const userMenuItems: PortalUserMenuItem[] = [
  { label: "主页", path: "/dashboard" },
  { label: "设置", path: "/settings?section=profile" },
  { label: "账户", path: "/settings?section=accounts" },
  { label: "社交媒体", path: "/settings?section=accounts" },
  { label: "运营", path: "/operation/overview" },
  { label: "订阅", path: "/settings?section=models" },
  { label: "登出", action: "logout", danger: true },
];

const userNav = computed(() => resolvePortalUserNavSummary(props.session));

function handleUserMenuItem(item: PortalUserMenuItem, close: () => void): void {
  close();
  if (item.action === "logout") {
    emit("logout");
    return;
  }
  if (item.path === "/dashboard") {
    emit("go-dashboard");
    return;
  }
  if (item.path) {
    emit("go-route", item.path);
  }
}
</script>

<template>
  <nav class="site-nav" id="siteNav" aria-label="主导航">
    <a class="brand" href="#top" aria-label="Pip Studio 首页">
      <span class="brand-mark" aria-hidden="true">
        <img class="brand-logo" :src="brandIconSrc" alt="" draggable="false" />
      </span>
      <span class="brand-copy">
        <strong>Pip Studio</strong>
        <small>AI 个人 IP 创作运营工作室</small>
      </span>
    </a>
    <div class="nav-links">
      <a v-for="item in portalNavItems" :key="item.href" :href="item.href">{{ item.label }}</a>
    </div>
    <div class="nav-actions">
      <AppPopover
        v-if="userNav.authenticated"
        trigger="click"
        placement="bottomRight"
        overlay-class-name="portal-user-popover"
      >
        <template #default="{ open }">
          <button
            class="nav-user"
            :class="{ open }"
            type="button"
            aria-haspopup="menu"
            aria-label="打开账户菜单"
            :aria-expanded="open ? 'true' : 'false'"
          >
            <span class="nav-user-avatar" aria-hidden="true">
              <img v-if="userNav.avatarUrl" :src="userNav.avatarUrl" alt="" draggable="false" />
              <span v-else>{{ userNav.avatarInitial }}</span>
            </span>
            <span class="nav-user-copy">
              <strong>{{ userNav.accountName }}</strong>
            </span>
          </button>
        </template>
        <template #content="{ close }">
          <div class="portal-user-menu" role="menu" aria-label="账户菜单">
            <div class="portal-user-menu-head">
              <span class="portal-user-menu-avatar" aria-hidden="true">
                <img v-if="userNav.avatarUrl" :src="userNav.avatarUrl" alt="" draggable="false" />
                <span v-else>{{ userNav.avatarInitial }}</span>
              </span>
              <strong>{{ userNav.accountName }}</strong>
            </div>
            <button
              v-for="item in userMenuItems"
              :key="`${item.action || 'route'}:${item.path || item.label}`"
              class="portal-user-menu-item"
              :class="{ danger: item.danger }"
              type="button"
              role="menuitem"
              @click="handleUserMenuItem(item, close)"
            >
              {{ item.label }}
            </button>
          </div>
        </template>
      </AppPopover>
      <template v-else>
        <button class="nav-register" type="button" aria-haspopup="dialog" @click="emit('open-auth', 'register')">
          注册
        </button>
        <button class="nav-login" type="button" aria-haspopup="dialog" @click="emit('open-auth', 'login')">登录</button>
      </template>
      <button class="nav-menu" type="button" aria-label="打开菜单"><span></span></button>
    </div>
  </nav>
</template>
