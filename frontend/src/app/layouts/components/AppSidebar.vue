<script setup lang="ts">
import type { NavGroup } from "@/app/config/navigation";
import { SidebarCollapseIcon, SidebarExpandIcon, StudioNavFallbackIcon, StudioTrashIcon } from "@/app/config/icons";
import { AppButton, AppLayoutSider, AppMenu, AppMenuItem, AppTooltip } from "@/shared/ui";
import WorkspaceSwitch from "./WorkspaceSwitch.vue";
import AccountMenu from "./AccountMenu.vue";
import AlertCenter from "./AlertCenter.vue";
import type { ShellLayoutAlert, ShellLayoutSession } from "../types";

const brandIconSrc = `${import.meta.env.BASE_URL}assets/images/brand-assets/pip-brand-icon.png`;

interface AppSidebarProps {
  showWorkspaceSwitch?: boolean | undefined;
  managementConsoleActive?: boolean | undefined;
  activeNavKey?: string | undefined;
  alertCount?: number | undefined;
  alerts?: ShellLayoutAlert[] | undefined;
  menuOpen?: boolean | undefined;
  navGroups?: NavGroup[] | undefined;
  session?: ShellLayoutSession | undefined;
}

withDefaults(defineProps<AppSidebarProps>(), {
  activeNavKey: "",
  alertCount: 0,
  alerts: () => [],
  menuOpen: false,
  navGroups: () => [],
  session: () => ({ user: null }),
});

const emit = defineEmits<{
  go: [path: string];
  "start-new-chat": [];
  "switch-workspace-mode": [];
  "nav-click": [path: string];
  "dismiss-alert": [item: ShellLayoutAlert];
  "open-alert": [item: ShellLayoutAlert];
  "toggle-menu": [];
  "utility-menu": [action: string];
}>();
</script>

<template>
  <AppLayoutSider :width="84" class="studio-sider" :trigger="null">
    <div class="studio-sider-inner">
      <AppButton class="studio-sider-brand" type="text" aria-label="返回 Pip Studio 门户" @click="emit('go', '/')">
        <span class="studio-brand-badge" aria-hidden="true">
          <img class="studio-brand-icon" :src="brandIconSrc" alt="" draggable="false" />
        </span>
      </AppButton>

      <AppButton
        class="studio-menu-toggle"
        :class="{ open: menuOpen }"
        type="text"
        size="icon"
        :aria-label="menuOpen ? '收起菜单' : '展开菜单'"
        :aria-expanded="menuOpen ? 'true' : 'false'"
        @click="emit('toggle-menu')"
      >
        <component :is="menuOpen ? SidebarCollapseIcon : SidebarExpandIcon" />
      </AppButton>

      <AppMenu class="studio-nav" aria-label="主导航">
        <template v-for="group in navGroups" :key="group.label">
          <div v-if="group.label" class="studio-nav-label">{{ group.label }}</div>
          <AppMenuItem
            v-for="item in group.items"
            :key="item.key"
            class="studio-nav-item"
            :class="{ active: activeNavKey === item.key }"
            :aria-disabled="item.disabled ? 'true' : undefined"
            :aria-current="activeNavKey === item.key ? 'page' : undefined"
            @click="!item.disabled && emit('nav-click', item.path)"
          >
            <component
              :is="
                activeNavKey === item.key
                  ? item.activeIcon || item.icon || StudioNavFallbackIcon
                  : item.icon || StudioNavFallbackIcon
              "
              class="studio-nav-icon"
            />
            <span>{{ item.label }}</span>
            <span class="studio-nav-note">{{ item.note }}</span>
          </AppMenuItem>
        </template>
        <WorkspaceSwitch
          v-if="showWorkspaceSwitch"
          :management-console-active="managementConsoleActive"
          @switch-workspace-mode="emit('switch-workspace-mode')"
        />
      </AppMenu>

      <div class="studio-sider-footer">
        <AppTooltip title="回收站" placement="right">
          <AppButton
            class="studio-side-tool studio-trash-button"
            type="text"
            size="icon"
            aria-label="回收站"
            @click="emit('utility-menu', 'trash')"
          >
            <span class="studio-side-icon-slot">
              <StudioTrashIcon />
            </span>
            <span>回收站</span>
          </AppButton>
        </AppTooltip>
        <AlertCenter
          :alerts="alerts"
          :alert-count="alertCount"
          @dismiss="emit('dismiss-alert', $event)"
          @open="emit('open-alert', $event)"
        />
        <AccountMenu
          :session="session"
          placement="rightBottom"
          @go="emit('go', $event)"
          @utility-menu="emit('utility-menu', $event)"
        />
      </div>
    </div>
  </AppLayoutSider>
</template>
