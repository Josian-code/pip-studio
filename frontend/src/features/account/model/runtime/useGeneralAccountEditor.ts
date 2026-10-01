import { reactive, ref, watch } from "vue";
import {
  getAccountProfileSnapshot,
  getPlatformAccountIdentity,
  saveAccountProfile,
  savePlatformAccountRecord,
} from "../../api";
import type { AccountProfile, AccountProfileSnapshot, PlatformAccountIdentity } from "../../api";

const emptyProfile = (): AccountProfile => ({
  positioning: "",
  domain: "",
  topics: [],
  audience: "",
  languageTag: "",
  writingPersona: "",
  writingStyle: "",
  visualStyle: "",
  constraints: { tone: "", notes: "", avoidTerms: [], mustPreserve: [] },
});

/** 通用账号普通资料及长期画像各自独立保存；不推断账号已经授权。 */
export function useGeneralAccountEditor(
  target: () => { workspaceId: string; platformKey: string; accountId?: string } | null,
  onCreated: (id: string) => void,
) {
  const identity = ref<PlatformAccountIdentity | null>(null);
  const snapshot = ref<AccountProfileSnapshot | null>(null);
  const form = reactive({ name: "", externalAccountId: "", authorName: "" });
  const profile = reactive<AccountProfile>(emptyProfile());
  const topicsText = ref("");
  const loading = ref(false);
  const saving = ref(false);
  const error = ref("");
  let revision = 0;

  watch(target, async (current, _, onCleanup) => {
    const active = ++revision;
    onCleanup(() => { revision += 1; });
    identity.value = null;
    snapshot.value = null;
    Object.assign(form, { name: "", externalAccountId: "", authorName: "" });
    Object.assign(profile, emptyProfile());
    topicsText.value = "";
    error.value = "";
    loading.value = false;
    if (!current?.accountId) return;
    loading.value = true;
    try {
      const query = { workspaceId: current.workspaceId, accountId: current.accountId };
      const [record, savedProfile] = await Promise.all([
        getPlatformAccountIdentity(query), getAccountProfileSnapshot(query),
      ]);
      if (active !== revision) return;
      if (record.platformKey !== current.platformKey) throw new Error("账号所属平台已变化，请刷新页面");
      identity.value = record;
      snapshot.value = savedProfile;
      Object.assign(form, {
        name: record.name, externalAccountId: record.externalAccountId || "", authorName: record.authorName || "",
      });
      Object.assign(profile, savedProfile.profile, {
        constraints: { ...savedProfile.profile.constraints },
      });
      topicsText.value = savedProfile.profile.topics.join("\n");
    } catch (cause) {
      if (active === revision) error.value = cause instanceof Error ? cause.message : "读取账号失败";
    } finally {
      if (active === revision) loading.value = false;
    }
  }, { immediate: true });

  async function saveRecord() {
    const current = target();
    if (!current || saving.value || loading.value || !form.name.trim()) return;
    saving.value = true;
    error.value = "";
    try {
      const record = await savePlatformAccountRecord({
        workspaceId: current.workspaceId,
        platformKey: current.platformKey,
        name: form.name.trim(),
        externalAccountId: form.externalAccountId.trim(),
        authorName: form.authorName.trim(),
        ...(identity.value ? { accountId: identity.value.id, expectedVersion: identity.value.version } : {}),
      });
      if (target()?.workspaceId !== current.workspaceId || target()?.platformKey !== current.platformKey
        || target()?.accountId !== current.accountId) return;
      if (!current.accountId) {
        onCreated(record.id);
      } else {
        identity.value = record;
      }
    } catch (cause) {
      error.value = cause instanceof Error ? cause.message : "保存账号失败";
    } finally {
      saving.value = false;
    }
  }

  async function saveProfile() {
    const current = target();
    const saved = snapshot.value;
    if (!current?.accountId || !saved || !identity.value || saving.value || loading.value) return;
    saving.value = true;
    error.value = "";
    try {
      const result = await saveAccountProfile({
        workspaceId: current.workspaceId,
        accountId: current.accountId,
        expectedIdentityVersion: saved.identityVersion,
        expectedProfileVersion: saved.profileVersion,
        schemaVersion: saved.schemaVersion,
        profile: {
          ...profile,
          topics: topicsText.value.split(/\r?\n/).map((topic) => topic.trim()).filter(Boolean),
          constraints: { ...profile.constraints },
        },
      });
      if (target()?.accountId === current.accountId) snapshot.value = result;
    } catch (cause) {
      error.value = cause instanceof Error ? cause.message : "保存画像失败";
    } finally {
      saving.value = false;
    }
  }

  return { identity, snapshot, form, profile, topicsText, loading, saving, error, saveRecord, saveProfile };
}
