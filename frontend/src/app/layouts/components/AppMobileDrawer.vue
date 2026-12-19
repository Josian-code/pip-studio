<script setup lang="ts">
import { computed } from "vue";

import type { NavGroup } from "@/app/config/navigation";
import { StudioNavFallbackIcon } from "@/app/config/icons";
import { InspirationMenuPanel } from "@/features/inspiration";
import { AppDrawer, AppMenu, AppMenuItem } from "@/shared/ui";
import WorkspaceSwitch from "./WorkspaceSwitch.vue";
import AccountMenu from "./AccountMenu.vue";
import UtilityMenu from "./UtilityMenu.vue";
import type { ShellLayoutSession } from "../types";

const brandIconSrc = `${import.meta.env.BASE_URL}assets/images/brand-assets/pip-brand-icon.png`;

interface AppMobileDrawerProps {
  showWorkspaceSwitch?: boolean | undefined;
  managementConsoleActive?: boolean | undefined;
  activeNavKey?: string | undefined;
  navGroups?: NavGroup[] | undefined;
  open?: boolean | undefined;
  session?: ShellLayoutSession | undefined;
}

const props = withDefaults(defineProps<AppMobileDrawerProps>(), {
  activeNavKey: "",
  navGroups: () => [],
  open: false,
  session: () => ({ user: null }),
});

const emit = defineEmits<{
  "update:open": [open: boolean];
  go: [path: string];
  "start-new-chat": [];
  "switch-workspace-mode": [];
  "nav-click": [path: string];
  "utility-menu": [action: string];
}>();

const drawerOpen = computed({
  get: () => props.open,
  set: (value) => emit("update:open", value),
});
</script>

<template>
  <AppDrawer v-model:open="drawerOpen" placement="left" width="320" class="studio-mobile-drawer" :closable="false">
    <div class="studio-brand drawer-brand" @click="emit('go', '/dashboard')">
      <div class="studio-brand-badge" aria-hidden="true">
        <img class="studio-brand-icon" :src="brandIconSrc" alt="" draggable="false" />
      </div>
      <div>
        <strong>Pip Studio</strong>
        <span>越来越懂你的创作平台</span>
      </div>
    </div>
    <AppMenu class="studio-nav drawer-menu" aria-label="主导航">
      <template v-for="group in navGroups" :key="group.label">
        <div v-if="group.label" class="studio-nav-label">{{ group.label }}</div>
        <AppMenuItem
          v-for="item in group.items"
          :key="item.key"
          class="studio-nav-item"
          :class="{ active: activeNavKey === item.key }"
          :aria-disabled="item.disabled ? 'true' : undefined"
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
    <InspirationMenuPanel
      v-if="activeNavKey === '/ideas'"
      class="studio-mobile-inspiration-menu"
      :workspace-id="session.activeWorkspaceId"
      @nav-click="emit('nav-click', $event)"
    />
    <div class="studio-drawer-footer">
      <AccountMenu
        :session="session"
        placement="topLeft"
        @go="emit('go', $event)"
        @utility-menu="emit('utility-menu', $event)"
      />
      <UtilityMenu
        placement="topLeft"
        button-class="studio-more-tool drawer-more-tool"
        show-label
        @action="emit('utility-menu', $event)"
      />
    </div>
  </AppDrawer>
</template>
