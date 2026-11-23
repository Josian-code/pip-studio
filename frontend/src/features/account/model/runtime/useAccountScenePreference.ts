import { computed, reactive, ref, watch } from "vue";
import { getAccountScenePreference, saveAccountScenePreference } from "../../api";
import type { AccountScenePreference, AccountSnapshotQuery } from "../../api";

/** 默认值独立读取与保存；旧响应不能覆盖切换后的空间或账号。 */
export function useAccountScenePreference(target: () => AccountSnapshotQuery | null, creating: () => boolean = () => false,
  editableFields: readonly ("defaultTheme" | "stickerDefaultCaptionWords" | "stickerNotes")[] = ["defaultTheme", "stickerDefaultCaptionWords", "stickerNotes"]) {
  const snapshot = ref<AccountScenePreference | null>(null);
  const form = reactive({ defaultTheme: "professional-clean", stickerDefaultImageCount: 3, stickerDefaultRatio: "1280:1707",
    stickerDefaultCaptionWords: 120, stickerNotes: "" });
  const loading = ref(false), saving = ref(false), error = ref(""), success = ref("");
  const retry = ref(0);
  const baseline = ref({ defaultTheme: "professional-clean", stickerDefaultCaptionWords: 120, stickerNotes: "" });
  const editable = () => ({ defaultTheme: form.defaultTheme, stickerDefaultCaptionWords: form.stickerDefaultCaptionWords, stickerNotes: form.stickerNotes });
  const dirty = computed(() => (snapshot.value?.supported === true || creating()) && JSON.stringify(editable()) !== JSON.stringify(baseline.value));
  let preserveDraft = false;
  let queuedReload: boolean | null = null;
  let generation = 0;
  watch([target, retry], async ([current], [previous], onCleanup) => {
    if (current?.workspaceId !== previous?.workspaceId || current?.accountId !== previous?.accountId) queuedReload = null;
    const keepDraft = creating() && !previous && Boolean(current) || preserveDraft
      && current?.workspaceId === previous?.workspaceId && current?.accountId === previous?.accountId;
    preserveDraft = false;
    const active = ++generation;
    const controller = new AbortController();
    onCleanup(() => { generation++; controller.abort(); });
    if (!keepDraft) snapshot.value = null;
    error.value = ""; success.value = ""; loading.value = false; saving.value = false;
    if (!current) return;
    loading.value = true;
    try {
      const saved = await getAccountScenePreference(current, controller.signal);
      if (active !== generation) return;
      snapshot.value = saved;
      const draft = editable();
      const changed = keepDraft ? Object.fromEntries(editableFields.map(key => [key, draft[key]])) : {};
      baseline.value = { defaultTheme: saved.defaultTheme, stickerDefaultCaptionWords: saved.stickerDefaultCaptionWords, stickerNotes: saved.stickerNotes };
      Object.assign(form, { stickerDefaultImageCount: saved.stickerDefaultImageCount, stickerDefaultRatio: saved.stickerDefaultRatio,
        ...baseline.value, ...changed });
    } catch (cause) {
      if (active === generation) error.value = cause instanceof Error ? cause.message : "读取场景默认值失败";
    } finally {
      if (active === generation) {
        loading.value = false;
        const keepQueuedDraft = queuedReload;
        queuedReload = null;
        if (keepQueuedDraft !== null) reload(keepQueuedDraft);
      }
    }
  }, { immediate: true, flush: "sync" });

  async function save() {
    const current = target(), saved = snapshot.value;
    if (!current || !saved?.supported || saving.value || loading.value) return false;
    const active = generation;
    saving.value = true; error.value = ""; success.value = "";
    try {
      const result = await saveAccountScenePreference({ ...current, ...form,
        expectedIdentityVersion: saved.identityVersion, expectedVersion: saved.version });
      if (active === generation) { snapshot.value = result; baseline.value = editable(); success.value = "场景默认值已保存"; }
      return active === generation;
    } catch (cause) {
      if (active === generation) error.value = cause instanceof Error ? cause.message : "保存场景默认值失败";
      return false;
    } finally {
      if (active === generation) {
        saving.value = false;
        const keepDraft = queuedReload;
        queuedReload = null;
        if (keepDraft !== null) reload(keepDraft);
      }
    }
  }
  function reload(keepDraft = false) {
    // 画像/统一默认值的版本刷新不能让正在进行的高级偏好保存提前结束。
    if (saving.value || loading.value) { queuedReload = keepDraft; return; }
    preserveDraft = keepDraft;
    retry.value++;
  }
  function discard() { if (!saving.value) Object.assign(form, baseline.value); }
  return { snapshot, form, loading, saving, error, success, save, reload, dirty, discard };
}
