import { computed, onMounted, onScopeDispose, ref, watch } from "vue";
import { storeToRefs } from "pinia";
import { useRoute, useRouter } from "vue-router";
import type { RouteLocationNormalizedLoaded } from "vue-router";

import {
  deactivateUserAccount,
  deletePlatformAccount,
  getPlatformAccountDetail,
  getSettings,
  listUserInviteRecords,
  offlineOtherUserDevices,
  saveAccount as saveAccountApi,
  updateUserAccountProfile,
  updateUserSocialBinding,
} from "../../api";
import type {
  AccountId,
  NullableAccountId,
  SettingsPayload,
  SettingsQuery,
  UserAccountProfileUpdatePayload,
  UserInviteRecordsResult,
} from "../../api";
import { normalizePlatformKey } from "@/entities/platform";
import { updateProfile } from "@/features/user";
import { useSettingsStore } from "../state";
import {
  ACCOUNT_CUSTOM_STICKER_RATIO,
  ACCOUNT_DEFAULT_STICKER_IMAGE_HEIGHT,
  ACCOUNT_DEFAULT_STICKER_IMAGE_WIDTH,
  ACCOUNT_DEFAULT_STICKER_RATIO,
  ACCOUNT_MAX_STICKER_IMAGE_SIZE,
  ACCOUNT_MIN_STICKER_IMAGE_SIZE,
  ACCOUNT_STICKER_SIZE_PRESETS as stickerSizePresets,
  ACCOUNT_STICKER_SIZE_PRESET_VALUES as stickerSizePresetValues,
  BASE_TONE_OPTIONS as baseToneOptions,
} from "../../config";
import { composeNotesWithTailConfig, defaultTailConfig, parseTailConfigFromNotes } from "../../lib/accountTail";
import type { AccountConfigTab, AccountRecord } from "../../types";

const noopRefreshSession = async () => {};
const noopNotify = {
  warning: () => {},
  success: () => {},
  error: () => {},
};

type NotifyMethod = (content: string) => unknown;

type SettingsNotify = {
  error: NotifyMethod;
  info?: NotifyMethod | undefined;
  success: NotifyMethod;
  warning: NotifyMethod;
};

type SettingsRuntimeOptions = {
  refreshShellSession?: (() => Promise<unknown> | unknown) | undefined;
  notify?: SettingsNotify | undefined;
};

type AccountFormField =
  | "accountId"
  | "audience"
  | "defaultTheme"
  | "name"
  | "notes"
  | "stickerDefaultCaptionWords"
  | "stickerDefaultHeight"
  | "stickerDefaultImageCount"
  | "stickerDefaultRatioPreset"
  | "stickerDefaultWidth"
  | "stickerNotes"
  | "styleProfile"
  | "tone"
  | "topics"
  | "wechatAppId"
  | "wechatAuthor"
  | "wechatSecret"
  | "writingPersona";

type TailConfig = {
  followEnabled: boolean;
  riskMode: "auto" | "on" | "off";
  followText: string;
  riskText: string;
};

type RedirectError = Error & {
  redirectTo?: string | undefined;
};

function errorMessage(error: unknown): string {
  return error instanceof Error ? error.message : "";
}

function errorSuggestedPath(error: unknown): string {
  return error instanceof Error && "redirectTo" in error ? String((error as RedirectError).redirectTo || "") : "";
}

function settingsPayload(value: SettingsPayload | null): SettingsPayload {
  return value || {};
}

function workspaceIdFromSettings(payload: SettingsPayload) {
  const session = payload.session || {};
  const workspaceId = session["activeWorkspaceId"];
  return typeof workspaceId === "string" || typeof workspaceId === "number" ? workspaceId : null;
}

/**
 * 生成设置数据重载 key。只有后端设置接口实际消费的查询参数才触发重载。
 */
export function settingsRouteLoadKey(route: Pick<RouteLocationNormalizedLoaded, "path" | "query">): string {
  return JSON.stringify([
    route.path,
    String(route.query["accountId"] ?? ""),
    String(route.query["mode"] ?? ""),
    String(route.query["platformKey"] ?? ""),
  ]);
}

function clampAccountStickerSize(value: unknown, fallback: number) {
  const parsed = Number(value);
  if (!Number.isFinite(parsed)) return fallback;
  return Math.max(ACCOUNT_MIN_STICKER_IMAGE_SIZE, Math.min(ACCOUNT_MAX_STICKER_IMAGE_SIZE, Math.round(parsed)));
}

function accountStickerSizeFromRatio(value: unknown) {
  const ratio = String(value || ACCOUNT_DEFAULT_STICKER_RATIO);
  const preset = stickerSizePresets.find((item) => item.value === ratio && "width" in item && "height" in item);
  if (preset?.width && preset?.height) {
    return { width: preset.width, height: preset.height };
  }
  const [rawWidth, rawHeight] = ratio.split(":");
  return {
    width: clampAccountStickerSize(rawWidth, ACCOUNT_DEFAULT_STICKER_IMAGE_WIDTH),
    height: clampAccountStickerSize(rawHeight, ACCOUNT_DEFAULT_STICKER_IMAGE_HEIGHT),
  };
}

export function useSettingsRuntime(options: SettingsRuntimeOptions = {}) {
  const route = useRoute();
  const router = useRouter();
  const refreshShellSession = options.refreshShellSession || noopRefreshSession;
  const notify: SettingsNotify = options.notify || noopNotify;
  const settingsStore = useSettingsStore();
  settingsStore.resetRuntimeState();
  const {
    accountConfigTab: accountConfigTabRef,
    accountForm: accountFormRef,
    activeTab: activeTabRef,
    identityForm: identityFormRef,
    personaDetailExpanded: personaDetailExpandedRef,
    state: stateRef,
    tailConfig: tailConfigRef,
  } = storeToRefs(settingsStore);
  const activeTab = activeTabRef;
  const accountConfigTab = accountConfigTabRef;
  const personaDetailExpanded = personaDetailExpandedRef;
  const state = stateRef.value;
  const identityForm = identityFormRef.value;
  const accountForm = accountFormRef.value;
  const tailConfig = tailConfigRef.value;
  const deletingAccountId = ref<AccountId | null>(null);
  const accountListRevision = ref(0);
  let loadSequence = 0;
  let disposed = false;

  const payload = computed(() => settingsPayload(state.payload));
  const workspaceId = computed(() => workspaceIdFromSettings(payload.value));
  const accountFormMode = computed(() => payload.value.accountFormMode || "edit");
  const accountPlatformFilter = computed(() => normalizePlatformKey(route.query["platform"], "all"));
  const accountView = computed(() => (route.query["view"] === "matrix" ? "accounts" : String(route.query["view"] || "accounts")));
  const themeOptions = computed(() => payload.value.themes || []);
  const personaOptions = computed(() => payload.value.personas || []);
  const selectedAccount = computed(() => payload.value.selectedAccount || null);
  const showAccountEditor = computed(() => route.query["mode"] === "new" || Boolean(route.query["accountId"]));
  const editorPlatformKey = computed(() => {
    if (route.query["mode"] === "new") return String(route.query["platformKey"] || "wechat_mp");
    return payload.value.selectedAccount?.platformKey || "wechat_mp";
  });
  const editorPlatformName = computed(() => payload.value.selectedAccount?.platformLabel || editorPlatformKey.value);
  const personaQuickOptions = computed(() =>
    personaOptions.value.map((item) => ({ label: item.label, value: item.label }))
  );
  const selectedPersonaDetail = computed(() => {
    const text = String(accountForm.writingPersona || "").trim();
    if (!text) return null;
    return personaOptions.value.find((item) => item.name === text || item.label === text) || null;
  });
  const selectedPersonaAvoids = computed(() =>
    Array.isArray(selectedPersonaDetail.value?.avoid) ? selectedPersonaDetail.value.avoid.filter(Boolean) : []
  );
  const toneQuickOptions = computed(() => baseToneOptions);

  function tabFromRoute() {
    if (route.query["accountId"] || route.query["mode"] === "new") {
      return "accounts";
    }
    const section = String(route.query["section"] || "").toLowerCase();
    if (section === "models") return "models";
    if (section === "accounts" || section === "channels") return "accounts";
    return "identity";
  }

  function normalizeStickerRatioFromDimensions(width: unknown, height: unknown) {
    const safeWidth = clampAccountStickerSize(width, ACCOUNT_DEFAULT_STICKER_IMAGE_WIDTH);
    const safeHeight = clampAccountStickerSize(height, ACCOUNT_DEFAULT_STICKER_IMAGE_HEIGHT);
    return `${safeWidth}:${safeHeight}`;
  }

  function setAccountStickerSizeFromRatio(value: unknown) {
    const ratioValue = String(value || "");
    if (ratioValue === ACCOUNT_CUSTOM_STICKER_RATIO) {
      accountForm.stickerDefaultRatioPreset = ACCOUNT_CUSTOM_STICKER_RATIO;
      return;
    }
    const { width, height } = accountStickerSizeFromRatio(ratioValue);
    const ratio = `${width}:${height}`;
    accountForm.stickerDefaultWidth = width;
    accountForm.stickerDefaultHeight = height;
    accountForm.stickerDefaultRatio = ratio;
    accountForm.stickerDefaultRatioPreset = stickerSizePresetValues.has(ratio) ? ratio : ACCOUNT_CUSTOM_STICKER_RATIO;
  }

  function syncAccountStickerCustomSize() {
    accountForm.stickerDefaultWidth = clampAccountStickerSize(
      accountForm.stickerDefaultWidth,
      ACCOUNT_DEFAULT_STICKER_IMAGE_WIDTH
    );
    accountForm.stickerDefaultHeight = clampAccountStickerSize(
      accountForm.stickerDefaultHeight,
      ACCOUNT_DEFAULT_STICKER_IMAGE_HEIGHT
    );
    accountForm.stickerDefaultRatio = normalizeStickerRatioFromDimensions(
      accountForm.stickerDefaultWidth,
      accountForm.stickerDefaultHeight
    );
  }

  function updateAccountFormField(field: AccountFormField, value: unknown) {
    (accountForm as Record<AccountFormField, unknown>)[field] = value;
  }

  function updateTailConfigField(field: keyof TailConfig, value: unknown) {
    (tailConfig as Record<keyof TailConfig, unknown>)[field] = value;
  }

  function personaDisplayValue(value: unknown) {
    const text = String(value || "").trim();
    if (!text) return "";
    const matched = personaOptions.value.find((item) => item.name === text || item.label === text);
    return matched?.label || text;
  }

  function personaStoredValue(value: unknown) {
    const text = String(value || "").trim();
    if (!text) return "";
    const matched = personaOptions.value.find((item) => item.label === text || item.name === text);
    return matched?.name || text;
  }

  function themeStoredValue(value: unknown) {
    const fallback = themeOptions.value[0]?.name || "professional-clean";
    const text = String(value || "").trim();
    if (!text) return fallback;
    const matched = themeOptions.value.find((item) => item.name === text || item.value === text || item.label === text);
    return matched?.name || matched?.value || fallback;
  }

  function applyTailConfig(nextValue: Partial<TailConfig> = {}) {
    Object.assign(tailConfig, defaultTailConfig(), nextValue || {});
  }

  function emptyAccountForm() {
    return {
      accountId: null,
      name: "",
      wechatAppId: "",
      wechatSecret: "",
      wechatAuthor: "",
      topics: "",
      styleProfile: "",
      writingPersona: personaDisplayValue(personaOptions.value[0]?.name || "industry-observer"),
      defaultTheme: themeStoredValue(""),
      audience: "",
      tone: "",
      notes: "",
      stickerDefaultImageCount: 3,
      stickerDefaultRatio: ACCOUNT_DEFAULT_STICKER_RATIO,
      stickerDefaultRatioPreset: ACCOUNT_DEFAULT_STICKER_RATIO,
      stickerDefaultWidth: ACCOUNT_DEFAULT_STICKER_IMAGE_WIDTH,
      stickerDefaultHeight: ACCOUNT_DEFAULT_STICKER_IMAGE_HEIGHT,
      stickerDefaultCaptionWords: 120,
      stickerNotes: "",
    };
  }

  function hydrateForms(data: SettingsPayload) {
    state.payload = data;
    personaDetailExpanded.value = false;

    const user = data.user || {};
    Object.assign(identityForm, {
      name: user.username || user.name || "",
      password: "",
      confirmPassword: "",
    });

    const selected = data.selectedAccount || {};
    if (route.query["mode"] === "new") {
      Object.assign(accountForm, emptyAccountForm());
      accountConfigTab.value = accountConfigTabFromQuery();
      applyTailConfig();
      return;
    }
    if (route.query["accountId"]) {
      const parsedNotes = parseTailConfigFromNotes(selected.notes || "");
      const stickerSize = parseStickerRatio(selected.stickerDefaultRatio || ACCOUNT_DEFAULT_STICKER_RATIO);
      const stickerRatio = `${stickerSize.width}:${stickerSize.height}`;
      Object.assign(accountForm, {
        accountId: selected.id || null,
        name: selected.name || "",
        wechatAppId: selected.wechatAppId || "",
        wechatSecret: selected.wechatSecret || "",
        wechatAuthor: selected.wechatAuthor || "",
        topics: Array.isArray(selected.topics) ? selected.topics.join("\n") : "",
        styleProfile: selected.styleProfile || "",
        writingPersona: personaDisplayValue(
          selected.writingPersona || personaOptions.value[0]?.name || "industry-observer"
        ),
        defaultTheme: themeStoredValue(selected.defaultTheme),
        audience: selected.audience || "",
        tone: selected.tone || "",
        notes: parsedNotes.cleanedNotes || "",
        stickerDefaultImageCount: Number(selected.stickerDefaultImageCount || 3),
        stickerDefaultRatio: stickerRatio,
        stickerDefaultRatioPreset: stickerSizePresetValues.has(stickerRatio)
          ? stickerRatio
          : ACCOUNT_CUSTOM_STICKER_RATIO,
        stickerDefaultWidth: stickerSize.width,
        stickerDefaultHeight: stickerSize.height,
        stickerDefaultCaptionWords: Number(selected.stickerDefaultCaptionWords || 120),
        stickerNotes: selected.stickerNotes || "",
      });
      accountConfigTab.value = "wechat";
      applyTailConfig(parsedNotes.config);
      return;
    }
    Object.assign(accountForm, emptyAccountForm());
    accountConfigTab.value = "wechat";
    applyTailConfig();
  }

  function parseStickerRatio(value: unknown) {
    return accountStickerSizeFromRatio(value || ACCOUNT_DEFAULT_STICKER_RATIO);
  }

  async function loadSettingsPayload(query: SettingsQuery = {}) {
    const settings = await getSettings(query, false);
    const workspaceId = workspaceIdFromSettings(settings);
    const accountDetail = await getPlatformAccountDetail(query, workspaceId);

    return {
      ...settings,
      selectedAccount: accountDetail.account || settings.selectedAccount,
      selectedAccountId: accountDetail.selectedAccountId || settings.selectedAccountId,
      accountFormMode: accountDetail.accountFormMode || settings.accountFormMode,
      user: {
        ...(settings.user || {}),
      },
    };
  }

  async function refreshSettingsPayload(query: SettingsQuery = {}) {
    const sequence = loadSequence;
    const routeKey = settingsRouteLoadKey(route);
    const data = await loadSettingsPayload(query);
    if (disposed || sequence !== loadSequence || routeKey !== settingsRouteLoadKey(route)) return data;
    hydrateForms(data);
    await refreshShellSession();
    return data;
  }

  async function saveIdentityProfile(payload: { password?: string }) {
    await updateProfile(payload);
    const settings = await loadSettingsPayload();
    return {
      ...settings,
      message: "用户配置已保存。",
    };
  }

  async function updateAccountProfile(payload: UserAccountProfileUpdatePayload) {
    const result = await updateUserAccountProfile(payload);
    const settings = await refreshSettingsPayload();
    await refreshShellSession();
    return {
      ...settings,
      message: result.message || "账户资料已更新",
    };
  }

  async function toggleSocialBinding(provider: "qq" | "wechat", bind: boolean) {
    const result = await updateUserSocialBinding({ provider, bind });
    await refreshSettingsPayload();
    await refreshShellSession();
    return result;
  }

  async function offlineOtherDevices() {
    const result = await offlineOtherUserDevices();
    await refreshSettingsPayload();
    return result;
  }

  async function loadInviteRecords(): Promise<UserInviteRecordsResult> {
    return listUserInviteRecords();
  }

  async function deactivateAccount() {
    const result = await deactivateUserAccount();
    await refreshShellSession();
    return result;
  }

  async function load() {
    const sequence = ++loadSequence;
    const routeKey = settingsRouteLoadKey(route);
    const current = () => !disposed && sequence === loadSequence && routeKey === settingsRouteLoadKey(route);
    activeTab.value = tabFromRoute();
    state.loading = true;
    state.error = "";

    try {
      const query: SettingsQuery = {
        accountId: route.query["accountId"] ? String(route.query["accountId"]) : undefined,
        mode: route.query["mode"] ? String(route.query["mode"]) : undefined,
      };
      await refreshSettingsPayload(query);
    } catch (error) {
      if (!current()) return;
      const redirectTo = errorSuggestedPath(error);
      if (redirectTo) {
        router.replace(redirectTo);
        return;
      }
      state.error = errorMessage(error) || "个人中心加载失败";
    } finally {
      if (current()) state.loading = false;
    }
  }

  function accountConfigTabFromQuery(): AccountConfigTab {
    const queryTab = String(route.query["configTab"] || "");
    if (queryTab === "sticker" || queryTab === "video" || queryTab === "podcast") {
      return queryTab;
    }
    return "wechat";
  }

  function openNewAccount(configTab: AccountConfigTab = "wechat") {
    activeTab.value = "accounts";
    const nextQuery: Record<string, string> = { section: "accounts", mode: "new" };
    if (configTab !== "wechat") {
      nextQuery["configTab"] = configTab;
    }
    router.replace({ path: "/settings", query: nextQuery });
  }

  function openPlatformAccount(platformKey: string, configTab: AccountConfigTab = "wechat") {
    if (normalizePlatformKey(platformKey) === "wechat-official") {
      openNewAccount(configTab);
      return;
    }
    router.replace({ path: "/settings", query: { section: "accounts", mode: "new", platformKey } });
  }

  function changeAccountView(view: "accounts" | "matrix") {
    const nextQuery: Record<string, string> = { section: "accounts" };
    if (view === "matrix") {
      notify.info?.("矩阵管理暂未开放");
      router.replace({ path: "/settings", query: nextQuery });
      return;
    } else if (route.query["platform"]) {
      nextQuery["platform"] = String(route.query["platform"]);
    }
    router.replace({ path: "/settings", query: nextQuery });
  }

  function editAccount(accountId: NullableAccountId) {
    activeTab.value = "accounts";
    router.replace({ path: "/settings", query: { section: "accounts", accountId: String(accountId) } });
  }

  function cancelNewAccount() {
    router.replace({ path: "/settings", query: { section: "accounts" } });
  }

  async function saveIdentity() {
    if (!identityForm.password) {
      notify.warning("请先填写新密码");
      return;
    }
    if (identityForm.password && identityForm.password !== identityForm.confirmPassword) {
      notify.warning("两次输入的新密码不一致");
      return;
    }

    state.savingIdentity = true;
    try {
      const payload: { password: string } = { password: identityForm.password };
      const result = await saveIdentityProfile(payload);
      hydrateForms(result);
      await refreshShellSession();
      notify.success("个人信息已保存");
    } catch (error) {
      notify.error(errorMessage(error) || "保存个人信息失败");
    } finally {
      state.savingIdentity = false;
    }
  }

  async function saveAccount() {
    if (state.savingAccount || state.loading || disposed) return;
    if (!accountForm.name.trim()) {
      notify.warning("请先填写公众号名称");
      return;
    }

    state.savingAccount = true;
    const sequence = loadSequence;
    const routeKey = settingsRouteLoadKey(route);
    const current = () => !disposed && sequence === loadSequence && routeKey === settingsRouteLoadKey(route);
    const creating = !accountForm.accountId;
    try {
      const result = await saveAccountApi({
        ...accountForm,
        workspaceId: workspaceId.value,
        stickerDefaultRatio: normalizeStickerRatioFromDimensions(
          accountForm.stickerDefaultWidth,
          accountForm.stickerDefaultHeight
        ),
        notes: composeNotesWithTailConfig(accountForm.notes, tailConfig as TailConfig),
        writingPersona: personaStoredValue(accountForm.writingPersona),
      });
      if (!current()) return;
      const selectedAccountId = result.selectedAccountId || null;
      await refreshShellSession();
      if (!current()) return;
      notify.success(result.message || "公众号配置已保存");
      await router.replace({
        path: "/settings",
        query: creating && selectedAccountId
          ? { section: "accounts", accountId: String(selectedAccountId) }
          : { section: "accounts" },
      });
    } catch (error) {
      if (current()) notify.error(errorMessage(error) || "保存公众号失败");
    } finally {
      if (!disposed) state.savingAccount = false;
    }
  }

  async function deleteAccount(accountId: NullableAccountId) {
    if (accountId == null) {
      notify.warning("缺少账号 ID");
      return;
    }

    deletingAccountId.value = accountId;
    try {
      await deletePlatformAccount(accountId, workspaceId.value);
      await refreshSettingsPayload();
      accountListRevision.value += 1;
      notify.success("账号已删除");
      await router.replace({
        path: "/settings",
        query: { section: "accounts" },
      });
    } catch (error) {
      notify.error(errorMessage(error) || "删除账号失败");
    } finally {
      deletingAccountId.value = null;
    }
  }

  watch(
    () => settingsRouteLoadKey(route),
    () => {
      load();
    }
  );

  watch(
    () => tabFromRoute(),
    (nextTab) => {
      activeTab.value = nextTab;
    },
    { immediate: true }
  );

  onMounted(load);
  onScopeDispose(() => {
    disposed = true;
    loadSequence += 1;
  });

  return {
    accountConfigTab,
    accountForm,
    accountFormMode,
    accountPlatformFilter,
    accountListRevision,
    accountView,
    activeTab,
    cancelNewAccount,
    changeAccountView,
    deleteAccount,
    deletingAccountId,
    editAccount,
    editorPlatformKey,
    editorPlatformName,
    identityForm,
    deactivateAccount,
    loadInviteRecords,
    offlineOtherDevices,
    openNewAccount,
    openPlatformAccount,
    personaDetailExpanded,
    personaQuickOptions,
    saveAccount,
    saveIdentity,
    selectedAccount,
    selectedPersonaAvoids,
    selectedPersonaDetail,
    setAccountStickerSizeFromRatio,
    showAccountEditor,
    state,
    syncAccountStickerCustomSize,
    tailConfig,
    themeOptions,
    toneQuickOptions,
    toggleSocialBinding,
    updateAccountProfile,
    updateAccountFormField,
    updateTailConfigField,
    workspaceId,
  };
}
