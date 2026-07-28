import { computed, ref } from "vue";
import { defineStore } from "pinia";

import {
  dismissShellDashboardAlert,
  fetchShellDashboardAlerts,
  fetchShellSession,
  switchShellActiveAccount,
} from "../sessionAdapter";

export interface ShellRecord {
  [key: string]: unknown;
}

type PlatformAccountId = number | string;

interface ShellPlatformAccount extends ShellRecord {
  id?: PlatformAccountId | undefined;
  name?: string | undefined;
  platformKey?: string | undefined;
  platformLabel?: string | undefined;
}

interface ShellWorkspace extends ShellRecord {
  defaultTimezone?: string | undefined;
  id?: PlatformAccountId | undefined;
  name?: string | undefined;
  status?: string | undefined;
}

interface ShellSession {
  activeWorkspaceId: PlatformAccountId | null;
  activeWorkspace: ShellWorkspace | null;
  authenticated: boolean;
  creditBalance: number | string | null;
  credits: number | string | null;
  memberRole: string;
  membershipName: string;
  permissions: string[];
  planName: string;
  points: number | string | null;
  quotaBalance: number | string | null;
  user: ShellRecord | null;
  activePlatformAccount: ShellPlatformAccount | null;
  platformAccounts: ShellPlatformAccount[];
  workspaces: ShellWorkspace[];
}

interface ShellAlert extends ShellRecord {
  id?: PlatformAccountId | undefined;
}

interface HeaderAccountOption {
  label: string;
  value: PlatformAccountId;
}

function isRecord(value: unknown): value is ShellRecord {
  return Boolean(value && typeof value === "object" && !Array.isArray(value));
}

function asShellPlatformAccount(value: unknown): ShellPlatformAccount | null {
  return isRecord(value) ? value : null;
}

function asShellWorkspace(value: unknown): ShellWorkspace | null {
  return isRecord(value) ? value : null;
}

function asPlatformAccountId(value: unknown): PlatformAccountId | null {
  return typeof value === "string" || typeof value === "number" ? value : null;
}

function asNumberLike(value: unknown): number | string | null {
  if (typeof value === "number" && Number.isFinite(value)) return value;
  if (typeof value === "string" && value.trim()) return value.trim();
  return null;
}

function hasPlatformAccountId(
  account: ShellPlatformAccount
): account is ShellPlatformAccount & { id: PlatformAccountId } {
  return asPlatformAccountId(account.id) !== null;
}

function stringList(value: unknown): string[] {
  return Array.isArray(value) ? value.map((item) => String(item || "").trim()).filter(Boolean) : [];
}

function createEmptySession(): ShellSession {
  return {
    activeWorkspaceId: null,
    activeWorkspace: null,
    authenticated: false,
    creditBalance: null,
    credits: null,
    memberRole: "",
    membershipName: "",
    permissions: [],
    planName: "",
    points: null,
    quotaBalance: null,
    user: null,
    activePlatformAccount: null,
    platformAccounts: [],
    workspaces: [],
  };
}

function normalizeSession(data: unknown): ShellSession {
  if (!isRecord(data)) {
    return createEmptySession();
  }
  const platformAccounts = Array.isArray(data["platformAccounts"])
    ? data["platformAccounts"].map(asShellPlatformAccount).filter((item): item is ShellPlatformAccount => Boolean(item))
    : [];
  const workspaces = Array.isArray(data["workspaces"])
    ? data["workspaces"].map(asShellWorkspace).filter((item): item is ShellWorkspace => Boolean(item))
    : [];
  const activeWorkspace = asShellWorkspace(data["activeWorkspace"]);
  return {
    activeWorkspaceId: asPlatformAccountId(data["activeWorkspaceId"]) || asPlatformAccountId(activeWorkspace?.id),
    activeWorkspace,
    authenticated: Boolean(data["authenticated"]),
    creditBalance: asNumberLike(data["creditBalance"]),
    credits: asNumberLike(data["credits"]),
    memberRole: String(data["memberRole"] || ""),
    membershipName: String(data["membershipName"] || ""),
    permissions: stringList(data["permissions"]),
    planName: String(data["planName"] || ""),
    points: asNumberLike(data["points"]),
    quotaBalance: asNumberLike(data["quotaBalance"]),
    user: isRecord(data["user"]) ? data["user"] : null,
    activePlatformAccount: asShellPlatformAccount(data["activePlatformAccount"]),
    platformAccounts,
    workspaces,
  };
}

function normalizeAlertsPayload(data: unknown) {
  const items =
    isRecord(data) && Array.isArray(data["items"])
      ? data["items"].filter((item): item is ShellAlert => isRecord(item))
      : [];
  const rawCount = isRecord(data) ? data["count"] : undefined;
  const count = Number(rawCount || items.filter((item) => item.id !== "healthy").length);
  return { items, count };
}

export const useShellStore = defineStore("shell", () => {
  const session = ref<ShellSession>(createEmptySession());
  const sessionReady = ref(false);
  const alerts = ref<ShellAlert[]>([]);
  const alertCount = ref(0);
  const headerAccountSwitching = ref(false);
  let sessionRefreshSeq = 0;

  const headerAccountOptions = computed<HeaderAccountOption[]>(() => {
    const rows = Array.isArray(session.value.platformAccounts) ? session.value.platformAccounts : [];
    if (rows.length) {
      return rows.filter(hasPlatformAccountId).map((item) => ({
        label: item.name || "未命名平台账号",
        value: item.id,
      }));
    }
    const activeAccount = session.value.activePlatformAccount;
    const activeAccountId = asPlatformAccountId(activeAccount?.id);
    return activeAccountId
      ? [
          {
            label: activeAccount?.name || "当前平台账号",
            value: activeAccountId,
          },
        ]
      : [];
  });

  const headerActiveAccountId = computed(() => {
    const activeId = asPlatformAccountId(session.value.activePlatformAccount?.id);
    return activeId ?? headerAccountOptions.value[0]?.value ?? null;
  });

  const headerActiveAccountLabel = computed(() => {
    const activeId = headerActiveAccountId.value;
    const matched = headerAccountOptions.value.find((item) => Number(item.value) === Number(activeId));
    return matched?.label || session.value.activePlatformAccount?.name || "未选择平台账号";
  });

  function clearAlerts() {
    alerts.value = [];
    alertCount.value = 0;
  }

  function markSessionReady() {
    sessionReady.value = true;
  }

  function resetSession() {
    sessionRefreshSeq += 1;
    session.value = createEmptySession();
    sessionReady.value = true;
    clearAlerts();
    headerAccountSwitching.value = false;
  }

  function setHeaderAccountSwitching(value: boolean) {
    headerAccountSwitching.value = value;
  }

  async function refreshSession() {
    const refreshSeq = ++sessionRefreshSeq;
    const data = await fetchShellSession();
    if (refreshSeq !== sessionRefreshSeq) {
      return null;
    }
    session.value = normalizeSession(data);
    sessionReady.value = true;
    return session.value;
  }

  async function refreshDashboardAlerts({ chromeHidden = false } = {}) {
    if (!session.value.authenticated || chromeHidden) {
      clearAlerts();
      return;
    }
    try {
      const data = await fetchShellDashboardAlerts();
      const normalized = normalizeAlertsPayload(data);
      alerts.value = normalized.items;
      alertCount.value = normalized.count;
    } catch {
      clearAlerts();
    }
  }

  async function dismissAlert(item: ShellAlert) {
    if (!item?.id) return;
    const data = await dismissShellDashboardAlert(item.id);
    const normalized = normalizeAlertsPayload(data);
    alerts.value = normalized.items;
    alertCount.value = normalized.count;
  }

  function switchActiveAccount(accountId: PlatformAccountId) {
    return switchShellActiveAccount(accountId);
  }

  return {
    alertCount,
    alerts,
    clearAlerts,
    dismissAlert,
    headerAccountOptions,
    headerAccountSwitching,
    headerActiveAccountId,
    headerActiveAccountLabel,
    markSessionReady,
    refreshDashboardAlerts,
    refreshSession,
    resetSession,
    session,
    sessionReady,
    setHeaderAccountSwitching,
    switchActiveAccount,
  };
});
