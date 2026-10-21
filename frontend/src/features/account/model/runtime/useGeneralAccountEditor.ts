import { computed, onScopeDispose, reactive, ref, watch } from "vue";
import type { RequestError } from "@/shared/api/request";
import {
  getAccountProfileSnapshot,
  getPlatformAccountIdentity,
  saveAccountProfile,
  saveAccountContentDefaults,
  savePlatformAccountRecord,
  uploadPlatformAccountAvatar,
} from "../../api";
import type { AccountContentDefaults, AccountMediaPreferences, AccountProfile, AccountProfileSnapshot, AccountScenePreference, PlatformAccountIdentity } from "../../api";
import { ACCOUNT_PROFILE_SCHEMA_VERSION } from "../../config/account-profile.constant";
import { accountContentDefaults } from "../../lib/contentDefaults";
import { accountDraftDifferences, mergeAccountDraft } from "../../lib/accountDraft";
import type { AccountDraftDifference } from "../../lib/accountDraft";

export type AccountEditorRegion = "record" | "profile" | "defaults";
const clone = <T>(value: T): T => JSON.parse(JSON.stringify(value)) as T;
const recordForm = (record?: PlatformAccountIdentity | null) => ({
  name: record?.name ?? "", displayName: record?.displayName ?? "", accountUrl: record?.accountUrl ?? "",
  accountType: record?.accountType ?? "", avatarUrl: record?.avatarUrl ?? "",
  externalAccountId: record?.externalAccountId ?? "", authorName: record?.authorName ?? "",
});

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
  mediaPreferences: null,
});

/** 多条编辑规则逐行保存，不用单选替换完整数组。 */
const textLines = (value: string) => value.split(/\r?\n/).map((line) => line.trim()).filter(Boolean);

/** v3 图片规格由创作默认值负责，不重新写入隐藏的历史媒体字段。 */
function mediaWithoutLegacyImageSpecs(media: AccountMediaPreferences): AccountMediaPreferences {
  if (!media.image) return media;
  const image = { ...media.image };
  delete image.aspectRatio;
  delete image.imageCount;
  return { ...media, image };
}

/** 通用账号普通资料及长期画像各自独立保存；不推断账号已经授权。 */
export function useGeneralAccountEditor(
  target: () => { workspaceId: string; platformKey: string; accountId?: string } | null,
  onCreated: (id: string) => void,
) {
  const identity = ref<PlatformAccountIdentity | null>(null);
  const snapshot = ref<AccountProfileSnapshot | null>(null);
  const form = reactive(recordForm());
  const profile = reactive<AccountProfile>(emptyProfile());
  const topicsText = ref("");
  const avoidTermsText = ref("");
  const mustPreserveText = ref("");
  const mediaPreferences = ref<AccountMediaPreferences>({});
  const contentDefaults = ref<AccountContentDefaults>({});
  const avatarFile = ref<File | null>(null);
  const avatarPreviewUrl = ref("");
  const adoptedSceneVersion = ref<string | null>(null);
  const loading = ref(false);
  const saving = ref(false);
  const error = ref("");
  const success = ref("");
  const retry = ref(0);
  const notices = reactive<Record<AccountEditorRegion, { error: string; success: string }>>({
    record: { error: "", success: "" }, profile: { error: "", success: "" }, defaults: { error: "", success: "" },
  });
  const baselines = reactive({ record: recordForm(), profile: emptyProfile(), defaults: { contentDefaults: {} as AccountContentDefaults } });
  const conflict = ref<{
    region: AccountEditorRegion; identity: PlatformAccountIdentity; snapshot: AccountProfileSnapshot;
    differences: AccountDraftDifference[];
  } | null>(null);
  const savingRegion = ref<AccountEditorRegion | null>(null);
  const creationUncertain = ref(false);
  let revision = 0;

  function profileDraft(): AccountProfile {
    const draft: AccountProfile = { ...profile, topics: textLines(topicsText.value),
      constraints: { ...profile.constraints, avoidTerms: textLines(avoidTermsText.value), mustPreserve: textLines(mustPreserveText.value) },
      mediaPreferences: mediaPreferences.value };
    delete draft.contentDefaults;
    return clone(draft);
  }
  function defaultsDraft() {
    return clone({ contentDefaults: contentDefaults.value });
  }
  const dirty = computed(() => ({
    record: Boolean(avatarFile.value) || JSON.stringify(form) !== JSON.stringify(baselines.record),
    profile: JSON.stringify(profileDraft()) !== JSON.stringify(baselines.profile),
    defaults: adoptedSceneVersion.value !== null || JSON.stringify(defaultsDraft()) !== JSON.stringify(baselines.defaults),
  }));
  const hasDirty = computed(() => Object.values(dirty.value).some(Boolean));
  function applyProfile(value: AccountProfile) {
    Object.assign(profile, emptyProfile(), clone(value));
    topicsText.value = value.topics.join("\n");
    avoidTermsText.value = value.constraints.avoidTerms.join("\n");
    mustPreserveText.value = value.constraints.mustPreserve.join("\n");
    mediaPreferences.value = clone(value.mediaPreferences ?? {});
  }
  function notify(region: AccountEditorRegion, message: string, failed = false) {
    notices[region].error = failed ? message : "";
    notices[region].success = failed ? "" : message;
    error.value = failed ? message : "";
    success.value = failed ? "" : message;
  }
  function beginSave(region: AccountEditorRegion) {
    saving.value = true; savingRegion.value = region;
    notify(region, "");
  }
  async function captureConflict(region: AccountEditorRegion, cause: unknown, active: number) {
    notify(region, cause instanceof Error ? cause.message : "保存失败", true);
    const failure = cause as RequestError;
    if (Number(failure.code) !== 13010 && failure.status !== 409) return;
    const current = target();
    const accountId = current?.accountId || identity.value?.id;
    if (!current || !accountId) return;
    try {
      const query = { workspaceId: current.workspaceId, accountId };
      const [record, latest] = await Promise.all([getPlatformAccountIdentity(query), getAccountProfileSnapshot(query)]);
      if (active !== revision) return;
      const latestProfile = { ...latest.profile, mediaPreferences: latest.profile.mediaPreferences ?? {} };
      delete latestProfile.contentDefaults;
      const differences = region === "record"
        ? accountDraftDifferences(baselines.record, form, recordForm(record))
        : region === "profile"
          ? accountDraftDifferences(baselines.profile, profileDraft(), latestProfile)
          : accountDraftDifferences(baselines.defaults, defaultsDraft(), {
              contentDefaults: accountContentDefaults(latest),
            });
      conflict.value = { region, identity: record, snapshot: latest, differences };
      notify(region, "保存版本已变化，普通草稿已保留。请查看最新值与本次修改，核对后重新保存。", true);
    } catch {
      if (active === revision) notify(region, "保存版本已变化，草稿已保留。最新数据读取失败，请重新核对。", true);
    }
  }

  /** 用户确认后才采用新 CAS，仅将本地改动合入最新值。 */
  function resolveConflict() {
    const latest = conflict.value;
    if (!latest || saving.value) return;
    Object.assign(form, mergeAccountDraft(baselines.record, clone(form), recordForm(latest.identity)));
    const serverProfile = { ...latest.snapshot.profile, mediaPreferences: latest.snapshot.profile.mediaPreferences ?? {} };
    delete serverProfile.contentDefaults;
    applyProfile(mergeAccountDraft(baselines.profile, profileDraft(), serverProfile));
    const serverDefaults = { contentDefaults: accountContentDefaults(latest.snapshot) };
    const mergedDefaults = mergeAccountDraft(baselines.defaults, defaultsDraft(), serverDefaults);
    contentDefaults.value = mergedDefaults.contentDefaults;
    identity.value = latest.identity;
    snapshot.value = latest.snapshot;
    baselines.record = recordForm(latest.identity);
    baselines.profile = clone(serverProfile);
    baselines.defaults = clone(serverDefaults);
    conflict.value = null;
    notify(latest.region, "已保留本次修改并采用最新版本，请核对后点击本区保存。");
  }
  function discard(region: AccountEditorRegion) {
    if (region === "record") { Object.assign(form, clone(baselines.record)); setAvatarFile(null); }
    if (region === "profile") applyProfile(baselines.profile);
    if (region === "defaults") {
      contentDefaults.value = clone(baselines.defaults.contentDefaults);
      adoptedSceneVersion.value = null;
    }
    notify(region, "");
  }

  function setAvatarFile(file: File | null) {
    if (avatarPreviewUrl.value) URL.revokeObjectURL(avatarPreviewUrl.value);
    avatarFile.value = file;
    avatarPreviewUrl.value = file ? URL.createObjectURL(file) : "";
  }

  async function uploadAvatarFile() {
    const current = target();
    const accountId = identity.value?.id;
    const file = avatarFile.value;
    if (!file) return true;
    if (!current || !accountId) return false;
    const active = revision;
    try {
      const url = await uploadPlatformAccountAvatar({ workspaceId: current.workspaceId, accountId }, file);
      if (active !== revision || avatarFile.value !== file) return false;
      if (!url) throw new Error("头像上传未返回可用结果，请重试");
      form.avatarUrl = url;
      setAvatarFile(null);
      return true;
    } catch (cause) {
      if (active === revision) notify("record", cause instanceof Error ? cause.message : "头像上传失败，请重试", true);
      return false;
    }
  }

  watch([target, retry], async ([current], _, onCleanup) => {
    const active = ++revision;
    const controller = new AbortController();
    onCleanup(() => { revision += 1; controller.abort(); });
    identity.value = null;
    setAvatarFile(null);
    creationUncertain.value = false;
    snapshot.value = null;
    Object.assign(form, recordForm());
    Object.assign(profile, emptyProfile());
    topicsText.value = "";
    avoidTermsText.value = "";
    mustPreserveText.value = "";
    mediaPreferences.value = {};
    contentDefaults.value = {};
    baselines.record = recordForm();
    baselines.profile = profileDraft();
    baselines.defaults = defaultsDraft();
    conflict.value = null;
    for (const region of ["record", "profile", "defaults"] as const) { notices[region].error = ""; notices[region].success = ""; }
    adoptedSceneVersion.value = null;
    error.value = "";
    success.value = "";
    loading.value = false;
    saving.value = false;
    if (!current?.accountId) return;
    loading.value = true;
    try {
      const query = { workspaceId: current.workspaceId, accountId: current.accountId };
      const [record, savedProfile] = await Promise.all([
        getPlatformAccountIdentity(query, controller.signal), getAccountProfileSnapshot(query, controller.signal),
      ]);
      if (active !== revision) return;
      if (record.platformKey !== current.platformKey) throw new Error("账号所属平台已变化，请刷新页面");
      identity.value = record;
      snapshot.value = savedProfile;
      Object.assign(form, recordForm(record));
      applyProfile(savedProfile.profile);
      contentDefaults.value = accountContentDefaults(savedProfile);
      baselines.record = clone(form);
      baselines.profile = profileDraft();
      baselines.defaults = defaultsDraft();
    } catch (cause) {
      if (active === revision) error.value = cause instanceof Error ? cause.message : "读取账号失败";
    } finally {
      if (active === revision) loading.value = false;
    }
  }, { immediate: true, flush: "sync" });

  async function saveRecord(deferCreated = false) {
    const current = target();
    if (!current || saving.value || loading.value || !form.name.trim()) return false;
    if (current.accountId && !identity.value || creationUncertain.value) return false;
    const active = revision;
    beginSave("record");
    try {
      const creating = !identity.value;
      if (!creating && !await uploadAvatarFile()) return false;
      if (active !== revision) return false;
      const record = await savePlatformAccountRecord({
        workspaceId: current.workspaceId,
        platformKey: current.platformKey,
        name: form.name.trim(),
        displayName: form.displayName.trim(),
        accountUrl: form.accountUrl.trim(),
        accountType: form.accountType.trim() || null,
        avatarUrl: form.avatarUrl.trim(),
        externalAccountId: form.externalAccountId.trim(),
        authorName: form.authorName.trim(),
        ...(identity.value ? { accountId: identity.value.id, expectedVersion: identity.value.version } : {}),
      });
      if (active !== revision) return false;
      Object.assign(form, recordForm(record));
      baselines.record = clone(form);
      if (!current.accountId) {
        identity.value = record;
        if (!deferCreated) onCreated(record.id);
      } else {
        identity.value = record;
        const savedProfile = await getAccountProfileSnapshot({ workspaceId: current.workspaceId, accountId: record.id });
        if (active !== revision) return false;
        if (snapshot.value && snapshot.value.profileVersion !== savedProfile.profileVersion) {
          throw Object.assign(new Error("账号资料已保存；画像已被更新，请核对最新值后再修改"), { code: 13010 });
        }
        snapshot.value = savedProfile;
        notify("record", "账号资料已保存");
      }
      return true;
    } catch (cause) {
      if (active === revision) {
        const failure = cause as RequestError;
        if (!current.accountId && !identity.value && (failure.status == null || failure.status >= 500)) {
          creationUncertain.value = true;
          notify("record", "新增结果尚未确认，请返回账号列表核对后再操作，避免重复创建。", true);
        } else await captureConflict("record", cause, active);
      }
      return false;
    } finally {
      if (active === revision) { saving.value = false; savingRegion.value = null; }
    }
  }

  async function saveProfile() {
    const current = target();
    const saved = snapshot.value;
    const accountId = current?.accountId || identity.value?.id;
    if (!current || !accountId || !saved || !identity.value || saving.value || loading.value) return false;
    if (saved.identityVersion !== identity.value.identityVersion) {
      error.value = "账号身份已变化，请重新读取账号并核对画像后再保存。";
      return false;
    }
    const active = revision;
    beginSave("profile");
    try {
      const draft: AccountProfile = {
        ...profile,
        topics: textLines(topicsText.value),
        constraints: {
          ...profile.constraints,
          avoidTerms: textLines(avoidTermsText.value),
          mustPreserve: textLines(mustPreserveText.value),
        },
        mediaPreferences: saved.schemaVersion >= 3 ? mediaWithoutLegacyImageSpecs(mediaPreferences.value) : mediaPreferences.value,
      };
      // 本区不提交默认值草稿，避免画像保存覆盖另一区尚未保存的编辑。
      delete draft.contentDefaults;
      const result = await saveAccountProfile({
        workspaceId: current.workspaceId,
        accountId,
        expectedIdentityVersion: saved.identityVersion,
        expectedProfileVersion: saved.profileVersion,
        schemaVersion: ACCOUNT_PROFILE_SCHEMA_VERSION,
        profile: draft,
      });
      if (active === revision) {
        snapshot.value = result;
        if (result.schemaVersion >= 3) mediaPreferences.value = mediaWithoutLegacyImageSpecs(mediaPreferences.value);
        baselines.profile = profileDraft();
        notify("profile", "账号画像已保存");
      }
      return active === revision;
    } catch (cause) {
      if (active === revision) await captureConflict("profile", cause, active);
      return false;
    } finally {
      if (active === revision) { saving.value = false; savingRegion.value = null; }
    }
  }

  async function saveDefaults() {
    const current = target();
    const saved = snapshot.value;
    const accountId = current?.accountId || identity.value?.id;
    if (!current || !accountId || !saved || !identity.value || saving.value || loading.value) return false;
    if (saved.identityVersion !== identity.value.identityVersion) {
      error.value = "账号身份已变化，请重新读取账号并核对默认值后再保存。";
      return false;
    }
    const active = revision;
    beginSave("defaults");
    try {
      const result = await saveAccountContentDefaults({
        workspaceId: current.workspaceId,
        accountId,
        expectedIdentityVersion: saved.identityVersion,
        expectedProfileVersion: saved.profileVersion,
        schemaVersion: 3,
        contentDefaults: contentDefaults.value,
        updatePreferredContentTypes: true,
        preferredContentTypes: null,
        ...(adoptedSceneVersion.value !== null ? { migrateSceneDefaults: true, expectedScenePreferenceVersion: adoptedSceneVersion.value } : {}),
      });
      if (active === revision) {
        // 更新共享 CAS，不用完整快照覆盖另一区未保存的画像。
        snapshot.value = result;
        contentDefaults.value = accountContentDefaults(result);
        mediaPreferences.value = mediaWithoutLegacyImageSpecs(mediaPreferences.value);
        if (baselines.profile.mediaPreferences) baselines.profile.mediaPreferences = mediaWithoutLegacyImageSpecs(baselines.profile.mediaPreferences);
        adoptedSceneVersion.value = null;
        baselines.defaults = defaultsDraft();
        notify("defaults", "创作默认值已保存");
      }
      return active === revision;
    } catch (cause) {
      if (active === revision) await captureConflict("defaults", cause, active);
      return false;
    } finally {
      if (active === revision) { saving.value = false; savingRegion.value = null; }
    }
  }

  function adoptSceneDefaults(preference: AccountScenePreference) {
    const current = target();
    if (!current?.accountId || !preference.supported || preference.version == null || saving.value || loading.value
      || preference.workspaceId !== current.workspaceId || preference.accountId !== current.accountId
      || preference.identityVersion !== snapshot.value?.identityVersion) return;
    const size = preference.stickerDefaultRatio.match(/^(\d+):(\d+)$/u);
    if (!size) { error.value = "历史图片尺寸无法解析，请手动配置新的创作默认值。"; return; }
    contentDefaults.value = { ...contentDefaults.value, image: {
      ...contentDefaults.value.image,
      imageCount: preference.stickerDefaultImageCount,
      canvas: { mode: "pixels", widthPx: Number(size[1]), heightPx: Number(size[2]) },
    } };
    adoptedSceneVersion.value = preference.version;
    success.value = "历史图片规格已放入默认值草稿，请核对并保存创作默认值。";
  }

  /** 连接完成后只刷新身份证据，保留正在编辑的画像。 */
  async function reloadIdentity() {
    const current = target();
    if (!current?.accountId) return;
    const active = revision;
    try {
      const record = await getPlatformAccountIdentity({ workspaceId: current.workspaceId, accountId: current.accountId });
      if (active === revision) {
        Object.assign(form, mergeAccountDraft(baselines.record, clone(form), recordForm(record)));
        baselines.record = recordForm(record);
        identity.value = record;
        if (snapshot.value && snapshot.value.identityVersion !== record.identityVersion) {
          error.value = "连接已更新账号身份，未保存画像仍保留。重新读取账号会丢弃未保存修改，请核对后继续配置。";
          success.value = "";
        }
      }
    } catch (cause) {
      if (active === revision) error.value = cause instanceof Error ? cause.message : "读取连接后的账号状态失败";
    }
  }

  /** 新建页一次提交各配置区；已创建的账号保留 ID，后续失败重试不会再建一条。 */
  async function saveCreation() {
    const current = target();
    if (!current || current.accountId || saving.value || loading.value || creationUncertain.value) return false;
    if (!form.name.trim()) { notify("record", "请填写账号名称", true); return false; }
    const active = revision;
    if ((!identity.value || dirty.value.record) && !await saveRecord(true)) return false;
    if (active !== revision || !identity.value) return false;
    if (avatarFile.value && !await saveRecord(true)) return false;
    if (active !== revision) return false;
    if (!snapshot.value || snapshot.value.identityVersion !== identity.value.identityVersion) {
      loading.value = true;
      try {
        const saved = await getAccountProfileSnapshot({ workspaceId: current.workspaceId, accountId: identity.value.id });
        if (active !== revision) return false;
        snapshot.value = saved;
      } catch {
        if (active === revision) notify("record", "账号资料已保存，配置读取失败。请重试保存，已有账号不会重复创建。", true);
        return false;
      } finally { if (active === revision) loading.value = false; }
    }
    if (dirty.value.profile && !await saveProfile()) return false;
    if (dirty.value.defaults && !await saveDefaults()) return false;
    return active === revision;
  }

  async function saveAll() {
    if (dirty.value.record && !await saveRecord()) return false;
    if (dirty.value.profile && !await saveProfile()) return false;
    if (dirty.value.defaults && !await saveDefaults()) return false;
    return !hasDirty.value;
  }

  onScopeDispose(() => { revision++; setAvatarFile(null); });

  return {
    identity, snapshot, form, profile, topicsText, avoidTermsText, mustPreserveText, mediaPreferences, contentDefaults,
    avatarFile, avatarPreviewUrl, setAvatarFile, adoptedSceneVersion,
    loading, saving, error, success, saveRecord, saveProfile, saveDefaults, adoptSceneDefaults, reloadIdentity,
    dirty, hasDirty, notices, savingRegion, conflict, resolveConflict, discard, saveAll, saveCreation, creationUncertain,
    reload: () => { retry.value++; },
  };
}
