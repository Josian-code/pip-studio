import { computed, onMounted, reactive, ref, watch } from "vue";
import { useRoute, useRouter } from "vue-router";

import { getArticleEditorPayload, saveArticleEdit } from "../../api";
import {
  buildEditorSavePayload,
  buildEditorSnapshot,
  resolveEditorContent,
  resolveEditorContentFormat,
  resolveEditorTemplateMeta,
  resolveEditorTitle,
  templateDisplayName,
} from "../../lib/editorPayload";
import type { EditorRecord } from "../../lib/editorPayload";
import { createArticleRichEditorServices } from "@/features/content/rich-editor";

type RouteLike = {
  params: EditorRecord;
  query?: EditorRecord | undefined;
};

type RouterLike = {
  push: (to: unknown) => unknown;
  replace: (to: unknown) => unknown;
};

type NotifyLike = {
  error?: ((message: string) => void) | undefined;
  success?: ((message: string) => void) | undefined;
};

type ArticleEditorRuntimeOptions = {
  notify?: NotifyLike | undefined;
  route?: RouteLike | undefined;
  router?: RouterLike | undefined;
};

type EditorMetaState = {
  contentFormat: string;
  summary: string;
  templateKey: string;
  templateKind: string;
  templateLabel: string;
  templateScope: string;
  themeName: string;
  title: string;
};

type SaveEditorOptions = {
  publish?: boolean | undefined;
};

function isRecord(value: unknown): value is EditorRecord {
  return value !== null && typeof value === "object";
}

function getRedirectTo(error: unknown) {
  return isRecord(error) ? error["redirectTo"] : "";
}

function getMessage(value: unknown, fallback: string) {
  if (!isRecord(value)) return fallback;
  return String(value["message"] || fallback);
}

export function useArticleEditorRuntime(options: ArticleEditorRuntimeOptions = {}) {
  const route = options.route || useRoute();
  const router = options.router || useRouter();
  const notify = options.notify || {};

  const loading = ref(true);
  const saving = ref(false);
  const errorText = ref("");
  const article = ref<EditorRecord | null>(null);
  const previewDoc = ref("");
  const editorContent = ref<unknown>("");
  const versions = ref<unknown[]>([]);
  const articleTasks = ref<unknown[]>([]);
  const savedSnapshot = ref("");

  const meta = reactive<EditorMetaState>({
    title: "",
    summary: "",
    contentFormat: "html",
    themeName: "professional-clean",
    templateKind: "system_theme",
    templateKey: "professional-clean",
    templateScope: "system",
    templateLabel: "",
  });

  const contentItemId = computed(() => {
    const raw = route.query?.["contentItemId"];
    const parsed = Number(raw);
    return Number.isFinite(parsed) && parsed > 0 ? parsed : null;
  });
  const isHtmlMode = computed(() => meta.contentFormat === "html");
  const editorServices = computed(() => createArticleRichEditorServices(() => contentItemId.value));
  const templateName = computed(() => templateDisplayName(meta));
  const currentSnapshot = computed(() => buildEditorSnapshot(meta, editorContent.value));
  const hasUnsavedChanges = computed(() => currentSnapshot.value !== savedSnapshot.value);
  const statusText = computed(() => article.value?.["statusLabel"] || article.value?.["status"] || "草稿");

  function handleApiRedirect(error: unknown) {
    const redirect = getRedirectTo(error);
    if (redirect) {
      router.replace(redirect);
      return true;
    }
    return false;
  }

  function applyPayload(payload: unknown) {
    const payloadRecord = isRecord(payload) ? payload : {};
    const nextArticle = isRecord(payloadRecord["article"]) ? payloadRecord["article"] : {};
    const templateMeta = resolveEditorTemplateMeta(nextArticle);
    article.value = nextArticle;
    versions.value = Array.isArray(payloadRecord["versions"]) ? payloadRecord["versions"] : [];
    articleTasks.value = Array.isArray(payloadRecord["articleTasks"]) ? payloadRecord["articleTasks"] : [];
    previewDoc.value = String(payloadRecord["previewDoc"] || "");
    editorContent.value = resolveEditorContent(nextArticle);
    meta.title = resolveEditorTitle(nextArticle);
    meta["summary"] = String(nextArticle["summary"] || "");
    meta.contentFormat = resolveEditorContentFormat(nextArticle);
    meta.themeName = templateMeta.themeName;
    meta.templateKind = templateMeta.templateKind;
    meta.templateKey = templateMeta.templateKey;
    meta.templateScope = templateMeta.templateScope;
    meta.templateLabel = templateMeta.templateLabel;
    savedSnapshot.value = buildEditorSnapshot(meta, editorContent.value);
  }

  async function loadEditor() {
    if (!contentItemId.value) {
      errorText.value = "内容资产 ID 无效。";
      loading.value = false;
      return;
    }
    loading.value = true;
    errorText.value = "";
    try {
      const payload = await getArticleEditorPayload(contentItemId.value);
      applyPayload(payload);
    } catch (error) {
      if (handleApiRedirect(error)) return;
      errorText.value = getMessage(error, "编辑器加载失败");
    } finally {
      loading.value = false;
    }
  }

  async function saveEditor(options: SaveEditorOptions = {}) {
    if (!contentItemId.value || saving.value) return false;
    saving.value = true;
    try {
      const payload = await saveArticleEdit(contentItemId.value, buildEditorSavePayload(meta, editorContent.value));
      applyPayload(payload);
      notify.success?.(getMessage(payload, "文章版本已保存"));
      if (options.publish) {
        router.push({ path: "/publish", query: { contentItemId: String(contentItemId.value) } });
      }
      return true;
    } catch (error) {
      if (handleApiRedirect(error)) return false;
      notify.error?.(getMessage(error, "保存失败"));
      return false;
    } finally {
      saving.value = false;
    }
  }

  async function saveAndPublish() {
    await saveEditor({ publish: true });
  }

  function backToDrafts() {
    router.push({ path: "/drafts" });
  }

  watch(
    () => route.query?.["contentItemId"],
    () => {
      loadEditor();
    }
  );

  onMounted(() => {
    loadEditor();
  });

  return {
    article,
    articleTasks,
    backToDrafts,
    contentItemId,
    editorContent,
    editorServices,
    errorText,
    hasUnsavedChanges,
    isHtmlMode,
    loadEditor,
    loading,
    meta,
    previewDoc,
    saveAndPublish,
    saveEditor,
    saving,
    statusText,
    templateName,
    versions,
  };
}
