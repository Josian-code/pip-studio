import { computed, onMounted, reactive, ref, watch } from "vue";

import { buildDisplayTemplateAssetPack } from "@/features/material/assets";
import type { appMessage } from "@/shared/lib/notification";
import {
  deleteLearnedTemplate,
  getTemplateAssetPack,
  getTemplateLibrary,
  importTemplateFile as importTemplateFileApi,
  importTemplateUrl as importTemplateUrlApi,
  rebuildTemplateAssets,
} from "../../api";
import type { TemplateImportResult, TemplateItem, TemplateLibraryPayload } from "../../api";
import {
  ASSET_DRAWER_MODE_OPTIONS as assetDrawerModeOptions,
  STYLE_ONLY_DRAWER_MODE_OPTIONS as styleOnlyDrawerModeOptions,
  TEMPLATE_FILE_SUFFIXES,
} from "../../config";
import {
  assetPackKey,
  assetPreviewHint as buildAssetPreviewHint,
  buildSystemCategories,
  canRebuildTemplateAssets as canRebuildTemplateAssetsForAdmin,
  filterBuiltInThemes,
  filterLearnedStyles,
  filterSystemTemplates,
  isArticleTemplateEngine,
  previewUrl,
} from "../../lib/templateDisplay";
import type { TemplateRecord } from "../../types";

const noopRefreshSession = async () => {};
type TemplateNotify = Pick<typeof appMessage, "error" | "open" | "success" | "warning">;
type TemplateNotifyResult = ReturnType<TemplateNotify["success"]>;

const noopMessage = (): TemplateNotifyResult => undefined as TemplateNotifyResult;
const noopNotify: TemplateNotify = {
  warning: noopMessage,
  success: noopMessage,
  error: noopMessage,
  open: noopMessage,
};

type TemplateManagerOptions = {
  refreshShellSession?: (() => Promise<unknown> | unknown) | undefined;
  notify?: TemplateNotify | undefined;
};

type TemplateUploadFile = File & {
  originFileObj?: File | undefined;
  status?: string | undefined;
  uid?: string | undefined;
};

type TemplateImportField = "templateName" | "category" | "sourceUrl";

function errorMessage(error: unknown): string {
  return error instanceof Error ? error.message : "";
}

export function useTemplateManagerRuntime(options: TemplateManagerOptions = {}) {
  const refreshShellSession = options.refreshShellSession || noopRefreshSession;
  const notify: TemplateNotify = options.notify || noopNotify;

  const state = reactive({
    loading: true,
    importingFile: false,
    importingUrl: false,
    rebuilding: false,
    rebuildingTemplateKey: "",
    deletingStyleId: null as TemplateItem["id"] | null,
    payload: null as TemplateLibraryPayload | null,
    error: "",
  });

  const importForm = reactive({
    templateName: "",
    category: "用户上传",
    sourceUrl: "",
  });

  const templateFileList = ref<TemplateUploadFile[]>([]);
  const activeScope = ref("all");
  const selectedSystemCategory = ref("全部分类");
  const searchText = ref("");
  const assetDrawerOpen = ref(false);
  const assetDrawerItem = ref<TemplateItem | null>(null);
  const assetDrawerMode = ref("modules");
  const assetPackCache = reactive<Record<string, TemplateRecord | null>>({});
  const assetPackLoading = reactive<Record<string, boolean>>({});
  const assetPackErrors = reactive<Record<string, string>>({});
  const pendingTemplateDelete = reactive({
    item: null as TemplateItem | null,
    name: "",
    open: false,
  });

  const builtInThemes = computed(() => state.payload?.builtInThemes || []);
  const learnedStyles = computed(() => state.payload?.learnedStyles || []);
  const articleTemplates = computed(
    () => state.payload?.articleTemplates || { available: false, categories: [], items: [] }
  );
  const assetRegistry = computed(() => state.payload?.assetRegistry || {});
  const systemTemplates = computed(() => [...(articleTemplates.value.items || []), ...builtInThemes.value]);
  const systemCategories = computed(() =>
    buildSystemCategories(articleTemplates.value, builtInThemes.value, systemTemplates.value)
  );
  const totalTemplateCount = computed(
    () =>
      (state.payload?.stats?.builtInThemeCount || 0) +
      (state.payload?.stats?.articleTemplateCount || 0) +
      (state.payload?.stats?.learnedStyleCount || 0)
  );
  const systemTemplateCount = computed(
    () => (state.payload?.stats?.builtInThemeCount || 0) + (state.payload?.stats?.articleTemplateCount || 0)
  );
  const isAdmin = computed(() => state.payload?.session?.user?.role === "admin");
  const visibleSectionLabel = computed(() => {
    if (activeScope.value === "learned") return "我的模板";
    if (selectedSystemCategory.value === "全部分类") return "模板库";
    return selectedSystemCategory.value;
  });
  const assetDrawerPack = computed(() => assetPackFor(assetDrawerItem.value));
  const assetDrawerDisplayPack = computed(() =>
    buildDisplayTemplateAssetPack(assetDrawerItem.value, assetDrawerPack.value)
  );
  const currentAssetDrawerModeOptions = computed(() =>
    isArticleTemplateEngine(assetDrawerItem.value?.engine) ? assetDrawerModeOptions : styleOnlyDrawerModeOptions
  );

  const filteredBuiltInThemes = computed(() => filterBuiltInThemes(builtInThemes.value, searchText.value));
  const filteredLearnedStyles = computed(() => filterLearnedStyles(learnedStyles.value, searchText.value));
  const filteredSystemTemplates = computed(() =>
    filterSystemTemplates(systemTemplates.value, {
      keyword: searchText.value,
      selectedCategory: selectedSystemCategory.value,
    })
  );

  function canRebuildTemplateAssets(item: TemplateItem | null | undefined) {
    return canRebuildTemplateAssetsForAdmin(item, isAdmin.value);
  }

  function assetPackFor(item: TemplateItem | null | undefined) {
    const key = assetPackKey(item);
    return key ? assetPackCache[key] || null : null;
  }

  function assetPackIsLoading(item: TemplateItem | null | undefined) {
    const key = assetPackKey(item);
    return Boolean(key && assetPackLoading[key]);
  }

  function assetPackError(item: TemplateItem | null | undefined) {
    const key = assetPackKey(item);
    return key ? assetPackErrors[key] || "" : "";
  }

  async function ensureAssetPack(item: TemplateItem | null | undefined) {
    if (!item || !isArticleTemplateEngine(item.engine)) return null;
    const key = assetPackKey(item);
    if (!key) return null;
    if (assetPackCache[key]) return assetPackCache[key];
    if (assetPackLoading[key]) return null;
    assetPackLoading[key] = true;
    delete assetPackErrors[key];
    try {
      const result = await getTemplateAssetPack(key);
      assetPackCache[key] = result.pack || null;
      return assetPackCache[key];
    } catch (error) {
      assetPackErrors[key] = errorMessage(error) || "组件包加载失败";
      return null;
    } finally {
      assetPackLoading[key] = false;
    }
  }

  function assetPreviewHint(item: TemplateItem | null | undefined) {
    const pack = assetPackFor(item);
    return buildAssetPreviewHint({
      pack,
      loading: assetPackIsLoading(item),
      error: assetPackError(item),
    });
  }

  async function load() {
    state.loading = true;
    state.error = "";
    try {
      state.payload = await getTemplateLibrary();
      await refreshShellSession();
    } catch (error) {
      state.error = errorMessage(error) || "模板管理加载失败";
    } finally {
      state.loading = false;
    }
  }

  function beforeTemplateFileUpload(file: TemplateUploadFile) {
    const name = String(file?.name || "");
    const suffix = name.includes(".") ? name.slice(name.lastIndexOf(".")).toLowerCase() : "";
    if (!TEMPLATE_FILE_SUFFIXES.includes(suffix)) {
      notify.warning("只支持上传 HTML 或 Markdown 模板文件");
      return false;
    }
    templateFileList.value = [
      {
        ...file,
        uid: file.uid || String(Date.now()),
        name,
        status: "done",
        originFileObj: file,
      },
    ];
    if (!importForm.templateName.trim()) {
      importForm.templateName = name.replace(/\.[^.]+$/, "");
    }
    return false;
  }

  function clearTemplateFile() {
    templateFileList.value = [];
    return true;
  }

  function updateImportFormField(field: TemplateImportField, value: unknown) {
    importForm[field] = String(value ?? "");
  }

  async function applyImportResult(result: TemplateImportResult) {
    if (result.library) {
      state.payload = result.library;
    } else {
      await load();
    }
    await refreshShellSession();
    notify.success(result.message || "模板组件包已提取");
  }

  async function importTemplateFileAction() {
    if (!templateFileList.value.length) {
      notify.warning("请先选择 HTML 或 Markdown 模板文件");
      return;
    }
    state.importingFile = true;
    try {
      const selectedFile = templateFileList.value[0];
      if (!selectedFile) return;
      const file = selectedFile.originFileObj || selectedFile;
      if (!(file instanceof Blob)) {
        notify.warning("请选择有效的模板文件");
        return;
      }
      const formData = new FormData();
      formData.append("templateFile", file);
      formData.append("templateName", importForm.templateName);
      formData.append("category", importForm.category || "用户上传");
      const result = await importTemplateFileApi(formData);
      templateFileList.value = [];
      importForm.templateName = "";
      await applyImportResult(result);
    } catch (error) {
      notify.error(errorMessage(error) || "模板文件导入失败");
    } finally {
      state.importingFile = false;
    }
  }

  async function importTemplateUrlAction() {
    if (!importForm.sourceUrl.trim()) {
      notify.warning("请先填写模板链接");
      return;
    }
    state.importingUrl = true;
    try {
      const result = await importTemplateUrlApi({
        sourceUrl: importForm.sourceUrl,
        templateName: importForm.templateName,
        category: importForm.category || "用户上传",
      });
      importForm.sourceUrl = "";
      importForm.templateName = "";
      await applyImportResult(result);
    } catch (error) {
      notify.error(errorMessage(error) || "链接模板提取失败");
    } finally {
      state.importingUrl = false;
    }
  }

  async function rebuildAssets(templateKey = "") {
    state.rebuilding = !templateKey;
    state.rebuildingTemplateKey = templateKey;
    const noticeKey = templateKey ? `asset-rebuild:${templateKey}` : "asset-rebuild:all";
    notify.open({
      key: noticeKey,
      type: "loading",
      duration: 0,
      content: templateKey ? "AI 正在提取当前模板组件..." : "AI 正在批量提取模板组件...",
    });
    try {
      if (templateKey) {
        delete assetPackCache[templateKey];
        delete assetPackErrors[templateKey];
      }
      const result = await rebuildTemplateAssets({ templateKey, mode: "ai" });
      if (result.library) {
        state.payload = result.library;
      } else {
        await load();
      }
      if (!templateKey) {
        Object.keys(assetPackCache).forEach((key) => delete assetPackCache[key]);
        Object.keys(assetPackErrors).forEach((key) => delete assetPackErrors[key]);
      }
      notify.success({
        key: noticeKey,
        content: result.message || "模板组件包已重建",
      });
    } catch (error) {
      notify.error({
        key: noticeKey,
        content: errorMessage(error) || "模板组件提取失败",
      });
    } finally {
      state.rebuilding = false;
      state.rebuildingTemplateKey = "";
    }
  }

  async function removeLearnedStyle(item: TemplateItem | null | undefined) {
    if (!item?.id) {
      return;
    }
    const templateName = String(item.name || "这个模板").trim() || "这个模板";
    Object.assign(pendingTemplateDelete, {
      item,
      name: templateName,
      open: true,
    });
  }

  function cancelLearnedStyleDelete() {
    Object.assign(pendingTemplateDelete, {
      item: null,
      name: "",
      open: false,
    });
  }

  async function confirmLearnedStyleDelete() {
    const item = pendingTemplateDelete.item;
    if (!item?.id) {
      cancelLearnedStyleDelete();
      return;
    }

    state.deletingStyleId = item.id;
    try {
      const result = await deleteLearnedTemplate(item.id);
      if (result.library) {
        state.payload = result.library;
      } else {
        await load();
      }
      await refreshShellSession();
      notify.success(result.message || "学习模板已删除");
    } catch (error) {
      notify.error(errorMessage(error) || "删除学习模板失败");
    } finally {
      state.deletingStyleId = null;
    }
    cancelLearnedStyleDelete();
  }

  async function openAssetDrawer(item: TemplateItem, mode = "modules") {
    assetDrawerItem.value = item;
    assetDrawerMode.value = mode;
    assetDrawerOpen.value = true;
    if (mode !== "template") {
      await ensureAssetPack(item);
    }
  }

  watch(
    () => assetDrawerMode.value,
    async (mode) => {
      if (mode !== "template" && assetDrawerItem.value) {
        await ensureAssetPack(assetDrawerItem.value);
      }
    }
  );

  watch(
    () => assetDrawerItem.value?.engine,
    (engine) => {
      if (!assetDrawerItem.value) return;
      const allowedModes = isArticleTemplateEngine(engine)
        ? assetDrawerModeOptions.map((item) => item.value)
        : styleOnlyDrawerModeOptions.map((item) => item.value);
      if (!allowedModes.includes(assetDrawerMode.value)) {
        assetDrawerMode.value = "modules";
      }
    }
  );

  onMounted(() => {
    load();
  });

  return {
    activeScope,
    assetDrawerDisplayPack,
    assetDrawerItem,
    assetDrawerMode,
    assetDrawerOpen,
    assetPackIsLoading,
    assetPreviewHint,
    assetRegistry,
    beforeTemplateFileUpload,
    canRebuildTemplateAssets,
    cancelLearnedStyleDelete,
    clearTemplateFile,
    confirmLearnedStyleDelete,
    currentAssetDrawerModeOptions,
    filteredBuiltInThemes,
    filteredLearnedStyles,
    filteredSystemTemplates,
    importForm,
    importTemplateFileAction,
    importTemplateUrlAction,
    isAdmin,
    isArticleTemplateEngine,
    load,
    openAssetDrawer,
    pendingTemplateDelete,
    previewUrl,
    rebuildAssets,
    removeLearnedStyle,
    searchText,
    selectedSystemCategory,
    state,
    systemCategories,
    systemTemplateCount,
    templateFileList,
    totalTemplateCount,
    updateImportFormField,
    visibleSectionLabel,
  };
}
