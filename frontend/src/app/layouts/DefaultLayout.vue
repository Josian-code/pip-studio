<script setup lang="ts">
import { computed } from "vue";

import { TaskPanel, useWorkspaceTasks } from "@/features/execution/task";
import type { NavGroup } from "@/app/config/navigation";
import { AppLayout, AppLayoutContent } from "@/shared/ui";
import AppAssistantPanel from "./components/AppAssistantPanel.vue";
import CreationLauncher from "./components/CreationLauncher.vue";
import AppHeader from "./components/AppHeader.vue";
import AppMenuPanel from "./components/AppMenuPanel.vue";
import AppMobileDrawer from "./components/AppMobileDrawer.vue";
import AppSidebar from "./components/AppSidebar.vue";
import type { ShellLayoutAlert, ShellLayoutSession } from "./types";
import { workspaceViewKey } from "./workspaceViewKey";

type NavClickSource = "panel" | "sidebar";

interface DefaultLayoutProps {
  activeNavKey?: string | undefined;
  alertCount?: number | undefined;
  alerts?: ShellLayoutAlert[] | undefined;
  assistantPanelOpen?: boolean | undefined;
  creationLauncherOpen?: boolean | undefined;
  isHome?: boolean | undefined;
  menuPanelOpen?: boolean | undefined;
  managementConsoleActive?: boolean | undefined;
  mobileNavOpen?: boolean | undefined;
  navGroups?: NavGroup[] | undefined;
  routeQuery?: Record<string, unknown> | undefined;
  session?: ShellLayoutSession | undefined;
  showWorkspaceSwitch?: boolean | undefined;
}

const props = withDefaults(defineProps<DefaultLayoutProps>(), {
  activeNavKey: "",
  alertCount: 0,
  alerts: () => [],
  assistantPanelOpen: false,
  creationLauncherOpen: false,
  isHome: false,
  menuPanelOpen: false,
  managementConsoleActive: false,
  mobileNavOpen: false,
  navGroups: () => [],
  routeQuery: () => ({}),
  session: () => ({ authenticated: false, user: null }),
  showWorkspaceSwitch: false,
});

const emit = defineEmits<{
  "update:assistantPanelOpen": [open: boolean];
  "update:creationLauncherOpen": [open: boolean];
  "update:menuPanelOpen": [open: boolean];
  "update:mobileNavOpen": [open: boolean];
  go: [path: string];
  "start-new-chat": [];
  "nav-click": [path: string, source?: NavClickSource];
  "dismiss-alert": [item: ShellLayoutAlert];
  "open-alert": [item: ShellLayoutAlert];
  "utility-menu": [action: string];
  "switch-workspace-mode": [];
}>();

const tasks = useWorkspaceTasks();

const drawerOpen = computed({
  get: () => props.mobileNavOpen,
  set: (value) => emit("update:mobileNavOpen", value),
});

const menuPanelOpen = computed({
  get: () => props.menuPanelOpen,
  set: (value) => emit("update:menuPanelOpen", value),
});

const assistantPanelOpen = computed({
  get: () => props.assistantPanelOpen,
  set: (value) => emit("update:assistantPanelOpen", value),
});

const creationLauncherOpen = computed({
  get: () => props.creationLauncherOpen,
  set: (value) => emit("update:creationLauncherOpen", value),
});

function openCreationPath(path: string) {
  emit("go", path);
}
function switchWorkspaceMode() {
  drawerOpen.value = false;
  emit("switch-workspace-mode");
}
</script>

<template>
  <AppLayout
    class="studio-shell"
    :class="{
      'studio-shell-menu-open': menuPanelOpen,
      'studio-shell-assistant-open': assistantPanelOpen && !isHome,
    }"
  >
    <AppSidebar
      :show-workspace-switch="showWorkspaceSwitch"
      :management-console-active="managementConsoleActive"
      @switch-workspace-mode="switchWorkspaceMode"
      :nav-groups="navGroups"
      :active-nav-key="activeNavKey"
      :session="session"
      :alerts="alerts"
      :alert-count="alertCount"
      @go="emit('go', $event)"
      @start-new-chat="emit('start-new-chat')"
      @nav-click="emit('nav-click', $event, 'sidebar')"
      @dismiss-alert="emit('dismiss-alert', $event)"
      @open-alert="emit('open-alert', $event)"
      @utility-menu="emit('utility-menu', $event)"
    />

    <TaskPanel :assistant-open="assistantPanelOpen && !isHome" />

    <Transition name="studio-side-menu">
      <AppMenuPanel
        v-if="menuPanelOpen"
        v-show="!tasks.open"
        :active-nav-key="activeNavKey"
        :route-query="routeQuery"
        :session="session"
        @close="menuPanelOpen = false"
        @nav-click="emit('nav-click', $event, 'panel')"
      />
    </Transition>

    <div class="studio-workspace-frame">
      <AppLayout class="studio-main-layout" :class="{ 'studio-main-layout-home': isHome }">
        <AppHeader @open-mobile-nav="drawerOpen = true" />

        <AppLayoutContent class="studio-content">
          <router-view v-slot="{ Component, route: viewRoute }">
            <keep-alive :max="2">
              <component :is="Component" v-if="viewRoute.meta?.creatorKeepAlive" :key="viewRoute.name" />
            </keep-alive>
            <component :is="Component" v-if="!viewRoute.meta?.creatorKeepAlive" :key="workspaceViewKey(viewRoute)" />
          </router-view>
        </AppLayoutContent>
      </AppLayout>
    </div>

    <AppAssistantPanel v-if="!isHome" v-model:open="assistantPanelOpen" />
    <CreationLauncher v-model:open="creationLauncherOpen" :session="session" @nav-click="openCreationPath" />
  </AppLayout>

  <AppMobileDrawer
    :show-workspace-switch="showWorkspaceSwitch"
    :management-console-active="managementConsoleActive"
    @switch-workspace-mode="switchWorkspaceMode"
    v-model:open="drawerOpen"
    :nav-groups="navGroups"
    :active-nav-key="activeNavKey"
    :session="session"
    @go="emit('go', $event)"
    @start-new-chat="emit('start-new-chat')"
    @nav-click="emit('nav-click', $event)"
    @utility-menu="emit('utility-menu', $event)"
  />
</template>
