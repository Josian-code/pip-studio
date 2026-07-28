import { reactive, ref } from "vue";
import { defineStore } from "pinia";

import type { NullableAccountId, SettingsPayload } from "../../api";
import type { AccountConfigTab, AccountRecord } from "../../types";

interface SettingsState {
  loading: boolean;
  error: string;
  payload: SettingsPayload | null;
  savingIdentity: boolean;
  savingAccount: boolean;
}

interface IdentityForm {
  name: string;
  password: string;
  confirmPassword: string;
}

interface AccountForm extends AccountRecord {
  accountId: NullableAccountId;
  name: string;
  wechatAppId: string;
  wechatSecret: string;
  wechatAuthor: string;
  topics: string;
  styleProfile: string;
  writingPersona: string;
  defaultTheme: string;
  audience: string;
  tone: string;
  notes: string;
  stickerDefaultImageCount: number;
  stickerDefaultRatio: string;
  stickerDefaultRatioPreset: string;
  stickerDefaultWidth: number;
  stickerDefaultHeight: number;
  stickerDefaultCaptionWords: number;
  stickerNotes: string;
}

interface TailConfig extends AccountRecord {
  followEnabled: boolean;
  riskMode: string;
  followText: string;
  riskText: string;
}

function createSettingsState(): SettingsState {
  return {
    loading: true,
    error: "",
    payload: null,
    savingIdentity: false,
    savingAccount: false,
  };
}

function createIdentityForm(): IdentityForm {
  return {
    name: "",
    password: "",
    confirmPassword: "",
  };
}

function createAccountForm(): AccountForm {
  return {
    accountId: null,
    name: "",
    wechatAppId: "",
    wechatSecret: "",
    wechatAuthor: "",
    topics: "",
    styleProfile: "",
    writingPersona: "行业观察者",
    defaultTheme: "professional-clean",
    audience: "",
    tone: "",
    notes: "",
    stickerDefaultImageCount: 3,
    stickerDefaultRatio: "1280:1707",
    stickerDefaultRatioPreset: "1280:1707",
    stickerDefaultWidth: 1280,
    stickerDefaultHeight: 1707,
    stickerDefaultCaptionWords: 120,
    stickerNotes: "",
  };
}

function createTailConfig(): TailConfig {
  return {
    followEnabled: false,
    riskMode: "auto",
    followText: "",
    riskText: "",
  };
}

export const useSettingsStore = defineStore("accountSettings", () => {
  const activeTab = ref("identity");
  const accountConfigTab = ref<AccountConfigTab>("wechat");
  const personaDetailExpanded = ref(false);
  const state = reactive<SettingsState>(createSettingsState());
  const identityForm = reactive<IdentityForm>(createIdentityForm());
  const accountForm = reactive<AccountForm>(createAccountForm());
  const tailConfig = reactive<TailConfig>(createTailConfig());

  function resetRuntimeState() {
    activeTab.value = "identity";
    accountConfigTab.value = "wechat";
    personaDetailExpanded.value = false;
    Object.assign(state, createSettingsState());
    Object.assign(identityForm, createIdentityForm());
    Object.assign(accountForm, createAccountForm());
    Object.assign(tailConfig, createTailConfig());
  }

  return {
    accountConfigTab,
    accountForm,
    activeTab,
    identityForm,
    personaDetailExpanded,
    resetRuntimeState,
    state,
    tailConfig,
  };
});
