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
  positioning: string;
  domain: string;
  languageTag: string;
  visualStyle: string;
  avoidTerms: string;
  mustPreserve: string;
  profileNotes: string;
  profileVersion: number;
  profileIdentityVersion: number;
  profileSchemaVersion: number;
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
    positioning: "",
    domain: "",
    languageTag: "",
    visualStyle: "",
    avoidTerms: "",
    mustPreserve: "",
    profileNotes: "",
    profileVersion: 0,
    profileIdentityVersion: 0,
    profileSchemaVersion: 1,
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

export const useSettingsStore = defineStore("accountSettings", () => {
  const activeTab = ref("identity");
  const accountConfigTab = ref<AccountConfigTab>("wechat");
  const personaDetailExpanded = ref(false);
  const state = reactive<SettingsState>(createSettingsState());
  const identityForm = reactive<IdentityForm>(createIdentityForm());
  const accountForm = reactive<AccountForm>(createAccountForm());

  function resetRuntimeState() {
    activeTab.value = "identity";
    accountConfigTab.value = "wechat";
    personaDetailExpanded.value = false;
    Object.assign(state, createSettingsState());
    Object.assign(identityForm, createIdentityForm());
    Object.assign(accountForm, createAccountForm());
  }

  return {
    accountConfigTab,
    accountForm,
    activeTab,
    identityForm,
    personaDetailExpanded,
    resetRuntimeState,
    state,
  };
});
