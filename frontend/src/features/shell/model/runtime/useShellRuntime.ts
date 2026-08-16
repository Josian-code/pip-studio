import { computed, ref, watch } from "vue";
import { storeToRefs } from "pinia";
import type { RouteLocationNormalizedLoaded, Router } from "vue-router";

import { logout as logoutSession } from "@/features/user";
import { MORE_NAV_PATH, type NavGroup } from "@/app/config/navigation";
import type { ShellHeader } from "@/app/config/header";
import { useShellStore } from "../state";
import type { ShellRecord } from "../state";

const fallbackHeader = { title: "Pip Studio", desc: "内容生产工作台。" };
const PORTAL_PATH = "/";
const fallbackNotify = {
  error: () => {},
  info: () => {},
  success: () => {},
};

type AccountId = number | string;

type NotifyMethod = (content: string) => unknown;

type ShellNotify = {
  error: NotifyMethod;
  info: NotifyMethod;
  success: NotifyMethod;
};

interface ShellAlert extends ShellRecord {
  id?: AccountId | undefined;
  path?: string | undefined;
}

type ShellRoute = RouteLocationNormalizedLoaded;

type ShellRuntimeOptions = {
  route: ShellRoute;
  router: Router;
  navGroups?: NavGroup[] | undefined;
  getSettingsNavKey?: ((route: ShellRoute) => string) | undefined;
  getShellHeader?: ((route: ShellRoute, settingsNavKey: string) => ShellHeader) | undefined;
  notify?: ShellNotify | undefined;
  openAccountAdd?: (() => void) | undefined;
};

type UtilityMenuAction = "logout" | "protocol" | "changelog" | "theme" | string;
type ShellNavClickSource = "panel" | "sidebar";

const DASHBOARD_PATH = "/dashboard";
const DRAFTS_PATH = "/drafts";
const AI_TOOLS_PATH = "/ai-tools";
const ADMIN_PATH = "/admin";
const IDEAS_PATH = "/ideas";
const SETTINGS_ACCOUNTS_NAV_KEY = "/settings?section=accounts";
const SETTINGS_MODELS_NAV_KEY = "/settings?section=models";
const SETTINGS_PROFILE_NAV_KEY = "/settings?section=profile";

function errorMessage(error: unknown): string {
  return error instanceof Error ? error.message : "";
}

function shouldOpenMenuPanel(path: string) {
  const navKey = navKeyFromPath(path);
  if (navKey === DRAFTS_PATH && path.includes("tool=ai-reducer")) {
    return false;
  }
  return (
    navKey === ADMIN_PATH ||
    navKey === DASHBOARD_PATH ||
    navKey === DRAFTS_PATH ||
    navKey === AI_TOOLS_PATH ||
    navKey === IDEAS_PATH ||
    navKey === SETTINGS_ACCOUNTS_NAV_KEY
  );
}

function settingsNavKeyFromPath(path: string) {
  const query = path.includes("?") ? path.slice(path.indexOf("?") + 1) : "";
  const params = new URLSearchParams(query);
  const section = String(params.get("section") || "");
  if (["accounts", "channels"].includes(section) || params.get("accountId") || params.get("mode") === "new") {
    return SETTINGS_ACCOUNTS_NAV_KEY;
  }
  if (section === "models") {
    return SETTINGS_MODELS_NAV_KEY;
  }
  return SETTINGS_PROFILE_NAV_KEY;
}

function navKeyFromPath(path: string) {
  if (path === MORE_NAV_PATH) return MORE_NAV_PATH;
  if (path.startsWith(ADMIN_PATH)) return ADMIN_PATH;
  if (path === DASHBOARD_PATH) return DASHBOARD_PATH;
  if (path.startsWith(DRAFTS_PATH)) return DRAFTS_PATH;
  if (path.startsWith(IDEAS_PATH)) return IDEAS_PATH;
  if (path.startsWith(AI_TOOLS_PATH)) return AI_TOOLS_PATH;
  if (path.startsWith("/settings")) return settingsNavKeyFromPath(path);
  return path;
}

export function useShellRuntime({
  route,
  router,
  navGroups = [],
  getSettingsNavKey = () => "",
  getShellHeader = () => fallbackHeader,
  notify = fallbackNotify,
  openAccountAdd,
}: ShellRuntimeOptions) {
  const shellStore = useShellStore();
  const {
    alertCount,
    alerts,
    headerAccountOptions,
    headerAccountSwitching,
    headerActiveAccountId,
    headerActiveAccountLabel,
    session,
    sessionReady,
  } = storeToRefs(shellStore);
  const assistantPanelOpen = ref(false);
  const creationLauncherOpen = ref(false);
  const menuPanelOpen = ref(false);
  const mobileNavOpen = ref(false);

  const chromeHidden = computed(() =>
    route.path.startsWith(ADMIN_PATH) || Boolean(route.meta.public || route.meta.bare)
  );
  const settingsNavKey = computed(() => getSettingsNavKey(route));
  const activeNavKey = computed(() => {
    if (route.path.startsWith("/admin")) {
      return "/admin";
    }
    if (route.path.startsWith("/articles/")) {
      return "/articles/new";
    }
    if (route.path.startsWith("/stickers/")) {
      return "/articles/new";
    }
    if (route.path.startsWith("/settings")) {
      return settingsNavKey.value;
    }
    const items = navGroups.flatMap((group) => group.items);
    const match = items.find(
      (item) => !item.path.includes("?") && item.path !== "/dashboard" && route.path.startsWith(item.path)
    );
    return match ? match.key : route.path === "/dashboard" ? "/dashboard" : "";
  });
  const shellHeader = computed(() => getShellHeader(route, settingsNavKey.value));
  const currentSection = computed(() => shellHeader.value.title);
  const commandHint = computed(() => shellHeader.value.desc);
  const headerBackTarget = computed(() => shellHeader.value.backTo || "");
  const showHeaderBack = computed(() => !chromeHidden.value);

  function go(path: string) {
    mobileNavOpen.value = false;
    menuPanelOpen.value = shouldOpenMenuPanel(path);
    creationLauncherOpen.value = false;
    router.push(path);
  }

  function goHeaderBack() {
    if (headerBackTarget.value) {
      router.push(headerBackTarget.value);
      return;
    }
    if (window.history.length > 1) {
      router.back();
      return;
    }
    router.push({ path: "/dashboard" });
  }

  function startNewChatFromRail() {
    mobileNavOpen.value = false;
    menuPanelOpen.value = false;
    creationLauncherOpen.value = false;
    router.push({ path: "/dashboard", query: { newChat: String(Date.now()) } });
  }

  async function refreshDashboardAlerts() {
    return shellStore.refreshDashboardAlerts({ chromeHidden: chromeHidden.value });
  }

  async function dismissAlert(item: ShellAlert | null | undefined) {
    if (!item?.id) return;
    try {
      await shellStore.dismissAlert(item);
    } catch (error) {
      notify.error(errorMessage(error) || "消息删除失败");
    }
  }

  async function refreshSession() {
    const data = await shellStore.refreshSession();
    if (!data) {
      return;
    }
    await refreshDashboardAlerts();
  }

  async function switchHeaderAccount(accountId: AccountId) {
    if (!accountId || Number(accountId) === Number(headerActiveAccountId.value || 0)) return;
    shellStore.setHeaderAccountSwitching(true);
    try {
      await shellStore.switchActiveAccount(accountId);
      await refreshSession();
      window.dispatchEvent(new CustomEvent("pip-studio-platform-account-switched", { detail: { accountId } }));
      notify.success("已切换当前平台账号");
    } catch (error) {
      notify.error(errorMessage(error) || "切换平台账号失败");
    } finally {
      shellStore.setHeaderAccountSwitching(false);
    }
  }

  async function logout() {
    try {
      await logoutSession();
      shellStore.resetSession();
      await router.replace({ path: PORTAL_PATH });
    } catch (error) {
      notify.error(errorMessage(error) || "退出失败");
    }
  }

  function handleNavClick(path: string, source: ShellNavClickSource = "panel") {
    if (path === MORE_NAV_PATH) {
      mobileNavOpen.value = false;
      menuPanelOpen.value = false;
      creationLauncherOpen.value = false;
      return;
    }
    mobileNavOpen.value = false;
    if (path === "/articles/new") {
      menuPanelOpen.value = false;
      creationLauncherOpen.value = true;
      return;
    }
    if (source === "sidebar" && shouldOpenMenuPanel(path) && navKeyFromPath(path) === activeNavKey.value) {
      menuPanelOpen.value = !menuPanelOpen.value;
      creationLauncherOpen.value = false;
      return;
    }
    go(path);
  }

  function openAlert(item: ShellAlert | null | undefined) {
    if (item?.path) {
      go(item.path);
    }
  }

  function handleUtilityMenu(action: UtilityMenuAction) {
    if (action === "logout") {
      logout();
      return;
    }
    if (action === "account-add" && openAccountAdd) {
      openAccountAdd();
      return;
    }
    const labels: Record<string, string> = {
      "account-add": "添加账号",
      "account-manage": "账号管理",
      trash: "回收站",
      protocol: "平台协议",
      changelog: "更新日志",
      theme: "浅色模式",
    };
    notify.info(`${labels[action] || "这个功能"}稍后接入`);
  }

  function toggleMenuPanel() {
    menuPanelOpen.value = !menuPanelOpen.value;
  }

  watch(
    () => route.fullPath,
    () => {
      mobileNavOpen.value = false;
      menuPanelOpen.value = shouldOpenMenuPanel(route.fullPath || route.path);
      creationLauncherOpen.value = false;
      refreshDashboardAlerts();
    },
    { immediate: true }
  );

  return {
    activeNavKey,
    alertCount,
    alerts,
    assistantPanelOpen,
    chromeHidden,
    commandHint,
    creationLauncherOpen,
    currentSection,
    dismissAlert,
    go,
    goHeaderBack,
    handleNavClick,
    handleUtilityMenu,
    headerAccountOptions,
    headerAccountSwitching,
    headerActiveAccountId,
    headerActiveAccountLabel,
    menuPanelOpen,
    mobileNavOpen,
    openAlert,
    refreshDashboardAlerts,
    refreshSession,
    session,
    sessionReady,
    showHeaderBack,
    startNewChatFromRail,
    switchHeaderAccount,
    toggleMenuPanel,
  };
}
