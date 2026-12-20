<script setup lang="ts">
import { computed, defineAsyncComponent, provide, watch } from "vue";
import { useRoute, useRouter } from "vue-router";

import { getSettingsNavKey, getShellHeader } from "@/app/config/header";
import { navGroups, resolveShellNavGroups } from "@/app/config/navigation";
import { PortalAuthModal, usePortalAuthRuntime } from "@/features/portal";
import { useAssistantStore } from "@/features/agent/assistant/model";
import { useShellRuntime } from "@/features/shell";
import { appMessage } from "@/shared/lib/notification";
import { getStudioSessionStorageItem, setStudioSessionStorageItem } from "@/shared/lib/storage";
import { MotionProvider } from "@/shared/ui";

const AppShell = defineAsyncComponent(() => import("@/app/layouts/DefaultLayout.vue"));
const ADMIN_OVERVIEW_PATH = "/admin/inspiration/news/overview";
const FRONTEND_FALLBACK_PATH = "/ideas";
const ADMIN_RETURN_PATH_KEY = "pip-studio:admin:return-path";

const route = useRoute();
const router = useRouter();
let refreshShellSessionForAuth: () => Promise<unknown> | unknown = async () => {};
const accountAddAuth = usePortalAuthRuntime({
  flow: "accountAdd",
  onAccountAdded: () => appMessage.success("账号已添加"),
  refreshShellSession: () => refreshShellSessionForAuth(),
  replaceRoute: (target) => router.replace(target),
});
const accountAddAuthMode = computed(() => accountAddAuth.mode.value);
const accountAddAuthOpen = computed(() => accountAddAuth.open.value);
const accountAddAuthSubmitting = computed(() => accountAddAuth.submitting.value);

const {
  activeNavKey,
  alertCount,
  alerts,
  assistantPanelOpen,
  chromeHidden,
  creationLauncherOpen,
  dismissAlert,
  go,
  handleNavClick,
  handleUtilityMenu,
  menuPanelOpen,
  mobileNavOpen,
  openAlert,
  refreshDashboardAlerts,
  refreshSession,
  session,
  startNewChatFromRail,
} = useShellRuntime({
  route,
  router,
  navGroups,
  getSettingsNavKey,
  getShellHeader,
  notify: appMessage,
  openAccountAdd: () => accountAddAuth.openAuthModal("register"),
});

const assistant = useAssistantStore();
watch(session, (next) => {
  void assistant.bind(next.authenticated ? String(next.user?.["id"] ?? "") : "",
    String(next.activeWorkspaceId ?? ""), next.permissions);
}, { immediate: true });
watch(() => [route.path, route.query["newChat"], assistant.workspaceId] as const, ([path, intent, workspaceId]) => {
  if (path !== "/dashboard" || !intent || !workspaceId) return;
  assistant.blank();
  const query = { ...route.query };
  delete query["newChat"];
  void router.replace({ path, query, hash: route.hash });
}, { immediate: true });
watch(() => route.path, (path, previous) => {
  // 窄屏下助手覆盖整个页面。导航时先露出目标页面，对话仍由同一个 store 保留。
  if (window.matchMedia?.("(max-width: 900px)").matches) {
    assistantPanelOpen.value = false;
    return;
  }
  if (previous === "/dashboard" && !path.startsWith("/admin")
      && (assistant.active.turns.length || assistant.active.draft || assistant.active.refs.length)) {
    assistantPanelOpen.value = true;
  }
});
provide("openAssistant", () => { assistantPanelOpen.value = true; });

refreshShellSessionForAuth = refreshSession;
const isAdminSession = computed(() => String(session.value?.user?.["role"] || "").toLowerCase() === "admin");
const isManagementConsole = computed(() => route.path.startsWith("/admin"));
const shellNavGroups = computed(() => resolveShellNavGroups(session.value, route.path));

watch(isManagementConsole, (active) => {
  if (active) {
    menuPanelOpen.value = false;
    mobileNavOpen.value = false;
    assistantPanelOpen.value = false;
    creationLauncherOpen.value = false;
  }
});

function isFrontendReturnPath(path: string) {
  return path.startsWith("/") && !path.startsWith("//") && !path.startsWith("/admin");
}

function readAdminReturnPath() {
  const stored = getStudioSessionStorageItem(ADMIN_RETURN_PATH_KEY);
  return isFrontendReturnPath(stored) ? stored : FRONTEND_FALLBACK_PATH;
}

function switchWorkspaceMode() {
  if (!isAdminSession.value) return;
  if (isManagementConsole.value) {
    go(readAdminReturnPath());
    return;
  }
  if (isFrontendReturnPath(route.fullPath)) {
    setStudioSessionStorageItem(ADMIN_RETURN_PATH_KEY, route.fullPath);
  }
  go(ADMIN_OVERVIEW_PATH);
}

provide("shellSession", session);
provide("refreshShellSession", refreshSession);
provide("refreshDashboardAlerts", refreshDashboardAlerts);
provide("openCreationLauncher", () => {
  creationLauncherOpen.value = true;
});
</script>

<template>
  <MotionProvider v-if="chromeHidden && !isManagementConsole">
    <router-view />
  </MotionProvider>

  <div v-else-if="isManagementConsole" class="admin-app-host h-screen min-h-screen overflow-hidden">
    <router-view />
  </div>

  <MotionProvider v-else>
    <AppShell
      v-model:assistant-panel-open="assistantPanelOpen"
      v-model:creation-launcher-open="creationLauncherOpen"
      v-model:menu-panel-open="menuPanelOpen"
      v-model:mobile-nav-open="mobileNavOpen"
      :nav-groups="shellNavGroups"
      :active-nav-key="activeNavKey"
      :session="session"
      :alerts="alerts"
      :alert-count="alertCount"
      :is-home="route.path === '/dashboard'"
      :route-query="route.query"
      :show-workspace-switch="isAdminSession"
      :management-console-active="isManagementConsole"
      @go="go"
      @start-new-chat="startNewChatFromRail"
      @nav-click="handleNavClick"
      @dismiss-alert="dismissAlert"
      @open-alert="openAlert"
      @utility-menu="handleUtilityMenu"
      @switch-workspace-mode="switchWorkspaceMode"
    />

    <div class="portal-home studio-account-auth-host">
      <PortalAuthModal
        :errors="accountAddAuth.errors"
        :form="accountAddAuth.form"
        :mode="accountAddAuthMode"
        :open="accountAddAuthOpen"
        :submitting="accountAddAuthSubmitting"
        @close="accountAddAuth.closeAuthModal"
        @submit="accountAddAuth.submitAuth"
        @switch-mode="accountAddAuth.switchAuthMode"
        @update-field="accountAddAuth.updateAuthField"
      />
    </div>
  </MotionProvider>
</template>
