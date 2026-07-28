import { computed, nextTick, reactive, ref, watch, type ComputedRef, type Ref } from "vue";

import { buildDisplayTemplateAssetPack, type TemplateAssetPack } from "@/features/material/assets";
import { getTemplateAssetPack } from "@/features/material";

import { isDomElement } from "../../lib/dom";
import { findHtmlSourceModuleEntry, insertHtmlSourceModuleRelativeAtBlockIndex } from "../../lib/htmlSourceBlocks";
import { replaceHtmlSourceBlocksAtIndex } from "../../lib/htmlSourceEditing";
import { previewDragPayload as readPreviewDragPayload, type PreviewDragEventLike } from "../../lib/previewDragDrop";
import { isDirectAssetTemplateKind } from "../../lib/templateAssetKind";
import { tagTemplateAssetSourceHtml } from "../../lib/templateAssetSourceHtml";
import {
  buildPreservedTextSlotOverrides,
  hydrateTemplateComponentHtml,
  templateAssetComponentOrigin,
} from "../../lib/templateComponentMatching";
import {
  normalizeTemplateComponentForRuntime,
  templateComponentId,
  templateComponentName,
  templateComponentType,
} from "../../lib/templateComponentRuntime";
import {
  buildArticleTemplateOptions,
  type ArticleTemplatePayload,
  type ArticleTemplateOption,
  buildTemplateCategoryOptions,
  filterTemplateOptionsByCategory,
  selectedTemplateThemeColors as resolveSelectedTemplateThemeColors,
  templateAssetPaletteHint as buildTemplateAssetPaletteHint,
} from "../../lib/templateOptions";
import type { TemplateComponentLike } from "../../types/templateComponentTypes";

type TemplateFormState = {
  contentFormat?: string | undefined;
  templateKind?: string | undefined;
  templateKey?: string | undefined;
  templateLabel?: string | undefined;
  themeName?: string | undefined;
};

type TemplateStreamState = {
  active?: boolean | undefined;
  articleId?: string | number | null | undefined;
  completed?: boolean | undefined;
  contentFormat?: string | undefined;
  markdown: string;
};

export type TemplateSelectionOptions = {
  form?: TemplateFormState | undefined;
  isAssetTemplateKind?: ((kind: string) => boolean) | undefined;
  payload?: ArticleTemplatePayload | undefined;
  stream?: TemplateStreamState | undefined;
};

type TemplateSelectionEnsureOptions = {
  preferHtml?: boolean | undefined;
};

type TemplateAssetLibraryState = {
  cache: Record<string, TemplateAssetPack | null>;
  errors: Record<string, string>;
  loading: Record<string, boolean>;
};

export type TemplateAssetLibraryOptions = {
  form?: TemplateFormState | undefined;
  isHtmlStreamMode?: Ref<boolean> | ComputedRef<boolean> | undefined;
  selectedTemplateOption?: Ref<ArticleTemplateOption | null> | ComputedRef<ArticleTemplateOption | null> | undefined;
  showStream?: Ref<boolean> | ComputedRef<boolean> | undefined;
};

type TemplateDragPayload = {
  componentId: string;
  componentName: string;
  componentOrigin: string;
  componentType: string;
  html: string;
};

type InsertTemplateAssetOptions = {
  componentId?: unknown | undefined;
  componentOrigin?: unknown | undefined;
  placement?: unknown | undefined;
  targetBlockCount?: unknown | undefined;
  targetIndex?: unknown | undefined;
};

type NotifyApi = {
  info: (message: string) => void;
  success: (message: string) => void;
  warning: (message: string) => void;
};

export type TemplateAssetPreviewActionOptions = {
  activePreviewDeleteBlockCount: (targetIndex: number) => number;
  applyActivePreviewBlock: () => void;
  capturePreviewInsertTargetIndex: () => unknown;
  clearInlinePreviewEditing: () => void;
  clearPreviewDropIndicator: () => void;
  commitInlinePreviewEdit: () => void;
  getInlineEditNode?: (() => unknown) | undefined;
  getStreamEditorScrollMetrics: () => unknown;
  isEditorReady: () => boolean;
  notify: NotifyApi;
  rememberPreviewHistoryBaseline: () => void;
  schedulePreviewRefresh: () => void;
  schedulePreviewRefreshAfterInlineCommit: () => void;
  setActivePreviewBlock: (targetIndex: number, options?: { pointerActive?: boolean }) => void;
  setInlineCommitLockUntil: (timestamp: number) => void;
  setShouldAutoScroll: (value: boolean) => void;
  stream: TemplateStreamState;
  syncPreviewToEditorPosition: (metrics: unknown, options?: { immediate?: boolean }) => void;
};

function errorMessage(error: unknown): string {
  return error instanceof Error ? error.message : String(error || "");
}

export function useTemplateSelection(options: TemplateSelectionOptions = {}) {
  const payload = options.payload;
  const form = options.form;
  const stream = options.stream;
  const isAssetTemplateKind = options.isAssetTemplateKind || (() => false);

  const selectedTemplateCategory = ref("全部分类");
  const templateOptions = computed(() => buildArticleTemplateOptions(payload || {}));
  const templateCategoryOptions = computed(() => buildTemplateCategoryOptions(templateOptions.value));
  const filteredTemplateOptions = computed(() =>
    filterTemplateOptionsByCategory(templateOptions.value, selectedTemplateCategory.value)
  );
  const selectedTemplateOption = computed(
    () => templateOptions.value.find((item) => item.value === `${form?.templateKind}|${form?.templateKey}`) || null
  );
  const selectedTemplateThemeColors = computed(() => resolveSelectedTemplateThemeColors(selectedTemplateOption.value));

  watch(
    templateCategoryOptions,
    (optionsList) => {
      const values = optionsList.map((item) => item.value);
      if (!values.includes(selectedTemplateCategory.value)) {
        selectedTemplateCategory.value = "全部分类";
      }
    },
    { immediate: true }
  );

  function applyTemplateOption(option: ArticleTemplateOption | null | undefined) {
    if (!option || !form) return;
    const [kind, key] = String(option.value || "").split("|");
    form.templateKind = kind || "system_theme";
    form.templateKey = key || form.themeName;
    form.templateLabel = option.raw?.label || option.raw?.name || "";
    selectedTemplateCategory.value = option.category || "全部分类";

    const isAssetTemplate = isAssetTemplateKind(form.templateKind);
    if (!isAssetTemplate) {
      form.themeName = form.templateKey || form.themeName;
    }
    if (isAssetTemplate) {
      form.contentFormat = "html";
    }
    if (stream && !stream.articleId && !stream.active && !stream.completed) {
      stream.contentFormat = form.contentFormat;
    }
  }

  function findTemplateFallback(preferHtml = false) {
    if (preferHtml) {
      const assetOption = templateOptions.value.find((item) =>
        isAssetTemplateKind(String(item.value || "").split("|")[0] || "")
      );
      if (assetOption) return assetOption;
    }
    const fallbackByTheme = templateOptions.value.find(
      (item) =>
        !isAssetTemplateKind(String(item.value || "").split("|")[0] || "") &&
        (item.raw?.name === form?.themeName || item.raw?.previewKey === form?.themeName)
    );
    return fallbackByTheme || templateOptions.value[0] || null;
  }

  function ensureTemplateSelection(selectionOptions: TemplateSelectionEnsureOptions = {}) {
    const { preferHtml = false } = selectionOptions;
    const currentValue = `${form?.templateKind}|${form?.templateKey}`;
    const matched = templateOptions.value.find((item) => item.value === currentValue);
    if (matched) {
      applyTemplateOption(matched);
      return;
    }
    applyTemplateOption(findTemplateFallback(preferHtml));
  }

  function handleTemplateChange(value: unknown) {
    applyTemplateOption(templateOptions.value.find((item) => item.value === value) || null);
  }

  function handleTemplateCategoryChange(value: unknown) {
    selectedTemplateCategory.value = String(value || "全部分类");
    const currentValue = `${form?.templateKind}|${form?.templateKey}`;
    const currentInCategory = filteredTemplateOptions.value.find((item) => item.value === currentValue);
    if (currentInCategory) return;
    applyTemplateOption(filteredTemplateOptions.value[0] || templateOptions.value[0] || null);
  }

  return {
    applyTemplateOption,
    ensureTemplateSelection,
    filteredTemplateOptions,
    findTemplateFallback,
    handleTemplateCategoryChange,
    handleTemplateChange,
    selectedTemplateCategory,
    selectedTemplateOption,
    selectedTemplateThemeColors,
    templateCategoryOptions,
    templateOptions,
  };
}

export function useTemplateAssetLibrary(options: TemplateAssetLibraryOptions = {}) {
  const form = options.form;
  const selectedTemplateOption = options.selectedTemplateOption;
  const isHtmlStreamMode = options.isHtmlStreamMode;
  const showStream = options.showStream;
  const library = reactive<TemplateAssetLibraryState>({
    cache: {},
    loading: {},
    errors: {},
  });

  const showTemplateAssetPalette = computed(
    () => Boolean(showStream?.value) && Boolean(isHtmlStreamMode?.value) && Boolean(selectedTemplateOption?.value?.raw)
  );
  const currentTemplateAssetKey = computed(() =>
    showTemplateAssetPalette.value ? String(form?.templateKey || "").trim() : ""
  );
  const currentTemplateAssetPack = computed(() =>
    currentTemplateAssetKey.value ? library.cache[currentTemplateAssetKey.value] || null : null
  );
  const currentTemplateAssetLoading = computed(() =>
    Boolean(currentTemplateAssetKey.value && library.loading[currentTemplateAssetKey.value])
  );
  const currentTemplateAssetError = computed(() =>
    currentTemplateAssetKey.value ? library.errors[currentTemplateAssetKey.value] || "" : ""
  );
  const currentTemplateDisplayPack = computed(() =>
    showTemplateAssetPalette.value
      ? buildDisplayTemplateAssetPack(selectedTemplateOption?.value?.raw || null, currentTemplateAssetPack.value)
      : null
  );
  const templateAssetPaletteHint = computed(() =>
    buildTemplateAssetPaletteHint({
      loading: currentTemplateAssetLoading.value,
      show: showTemplateAssetPalette.value,
    })
  );

  async function ensureTemplateAssetPack() {
    const key = currentTemplateAssetKey.value || String(form?.templateKey || "").trim();
    if (!isDirectAssetTemplateKind(form?.templateKind)) return null;
    if (!key) return null;
    if (library.cache[key]) return library.cache[key];
    if (library.loading[key]) return null;
    library.loading[key] = true;
    delete library.errors[key];
    try {
      const result = await getTemplateAssetPack(key);
      library.cache[key] = (result.pack || null) as TemplateAssetPack | null;
      return library.cache[key];
    } catch (error) {
      library.errors[key] = errorMessage(error) || "模板组件包加载失败";
      return null;
    } finally {
      library.loading[key] = false;
    }
  }

  watch(
    () => [showTemplateAssetPalette.value, currentTemplateAssetKey.value],
    async ([visible, key]) => {
      if (visible && key) {
        await ensureTemplateAssetPack();
      }
    },
    { immediate: true }
  );

  return {
    currentTemplateAssetError,
    currentTemplateAssetKey,
    currentTemplateAssetLoading,
    currentTemplateAssetPack,
    currentTemplateDisplayPack,
    ensureTemplateAssetPack,
    showTemplateAssetPalette,
    templateAssetLibrary: library,
    templateAssetPaletteHint,
  };
}

function sourceModuleTextAtBlockIndex(sourceHtml: unknown, targetIndex: unknown) {
  const wrapper = document.createElement("div");
  wrapper.innerHTML = String(sourceHtml || "");
  const entry = findHtmlSourceModuleEntry(wrapper, targetIndex);
  const target = entry?.node || null;
  if (!isDomElement(target)) return "";
  return String((target as HTMLElement).innerText || target.textContent || "")
    .replace(/\u00a0/g, " ")
    .replace(/[ \t]+\n/g, "\n")
    .replace(/\n{3,}/g, "\n\n")
    .trim();
}

export function useTemplateAssetPreviewActions(options: TemplateAssetPreviewActionOptions) {
  const {
    stream,
    isEditorReady,
    capturePreviewInsertTargetIndex,
    activePreviewDeleteBlockCount,
    clearPreviewDropIndicator,
    clearInlinePreviewEditing,
    commitInlinePreviewEdit,
    rememberPreviewHistoryBaseline,
    setInlineCommitLockUntil,
    setActivePreviewBlock,
    setShouldAutoScroll,
    schedulePreviewRefresh,
    schedulePreviewRefreshAfterInlineCommit,
    applyActivePreviewBlock,
    syncPreviewToEditorPosition,
    getStreamEditorScrollMetrics,
    notify,
  } = options;

  let previewDraggedComponentPayload: TemplateDragPayload | null = null;

  function clearTemplateAssetDragState() {
    previewDraggedComponentPayload = null;
    clearPreviewDropIndicator();
  }

  function replaceTemplateAssetHtmlAtTargetIndex(
    html: unknown,
    targetIndex: unknown,
    componentId: unknown = "",
    componentOrigin: "system" | "template" = "template",
    targetBlockCount = 1
  ) {
    if (!isEditorReady() || stream.contentFormat !== "html") return false;
    const safeHtml = tagTemplateAssetSourceHtml(html, String(componentId || "").trim(), componentOrigin);
    if (!safeHtml.trim()) return false;
    const nextHtml = replaceHtmlSourceBlocksAtIndex(stream.markdown, targetIndex, targetBlockCount, safeHtml);
    if (!nextHtml.trim() || nextHtml === stream.markdown) return false;
    rememberPreviewHistoryBaseline();
    setInlineCommitLockUntil(Date.now() + 280);
    stream.markdown = nextHtml;
    setActivePreviewBlock(Number(targetIndex), { pointerActive: true });
    setShouldAutoScroll(false);
    clearInlinePreviewEditing();
    schedulePreviewRefreshAfterInlineCommit();
    nextTick(() => {
      applyActivePreviewBlock();
      syncPreviewToEditorPosition(getStreamEditorScrollMetrics(), { immediate: true });
    });
    clearTemplateAssetDragState();
    notify.success("当前段落组件已替换，可以继续在右侧直接改文字。");
    return true;
  }

  function insertTemplateAssetComponent(component: TemplateComponentLike | null | undefined) {
    const runtimeComponent = normalizeTemplateComponentForRuntime(component);
    const targetIndex = capturePreviewInsertTargetIndex();
    if (!Number.isFinite(Number(targetIndex))) {
      notify.info("先在右侧预览里点中一个段落，再点左侧组件进行替换。");
      return;
    }
    if (isDomElement(options.getInlineEditNode?.())) {
      commitInlinePreviewEdit();
    }
    const preservedText = sourceModuleTextAtBlockIndex(stream.markdown, Number(targetIndex));
    const html = hydrateTemplateComponentHtml(
      runtimeComponent,
      buildPreservedTextSlotOverrides(runtimeComponent, preservedText)
    );
    if (!html) {
      notify.warning("这个组件没有可替换的 HTML。");
      return;
    }
    const replaced = replaceTemplateAssetHtmlAtTargetIndex(
      html,
      Number(targetIndex),
      templateComponentId(runtimeComponent),
      templateAssetComponentOrigin(runtimeComponent),
      activePreviewDeleteBlockCount(Number(targetIndex))
    );
    if (!replaced) {
      notify.warning("组件替换失败，请稍后重试。");
    }
  }

  function handleTemplateAssetDragStart(component: TemplateComponentLike | null | undefined) {
    if (isDomElement(options.getInlineEditNode?.())) {
      commitInlinePreviewEdit();
    }
    const runtimeComponent = normalizeTemplateComponentForRuntime(component);
    const html = hydrateTemplateComponentHtml(runtimeComponent);
    previewDraggedComponentPayload = html
      ? {
          componentId: templateComponentId(runtimeComponent),
          componentName: templateComponentName(runtimeComponent),
          componentType: templateComponentType(runtimeComponent),
          componentOrigin: templateAssetComponentOrigin(runtimeComponent),
          html,
        }
      : null;
  }

  function insertTemplateAssetHtmlIntoSource(html: unknown, insertOptions: InsertTemplateAssetOptions = {}) {
    if (!isEditorReady() || stream.contentFormat !== "html") return false;
    const safeHtml = tagTemplateAssetSourceHtml(
      html,
      String(insertOptions.componentId || "").trim(),
      String(insertOptions.componentOrigin || "").trim() === "system" ? "system" : "template"
    );
    if (!safeHtml.trim()) return false;
    const placement = String(insertOptions.placement || "after").toLowerCase() === "before" ? "before" : "after";
    const targetIndex = Number(insertOptions.targetIndex);
    const targetBlockCount = Math.max(1, Math.floor(Number(insertOptions.targetBlockCount) || 1));
    const insertIndex =
      placement === "after" && Number.isFinite(targetIndex)
        ? targetIndex + targetBlockCount - 1
        : insertOptions.targetIndex;
    const nextHtml = insertHtmlSourceModuleRelativeAtBlockIndex(stream.markdown, insertIndex, safeHtml, placement);
    if (!nextHtml.trim() || nextHtml === stream.markdown) return false;
    rememberPreviewHistoryBaseline();
    stream.markdown = nextHtml;
    setShouldAutoScroll(false);
    schedulePreviewRefresh();
    nextTick(() => syncPreviewToEditorPosition(getStreamEditorScrollMetrics(), { immediate: true }));
    clearTemplateAssetDragState();
    notify.success("组件已插入，可以在右侧预览里直接改文字。");
    return true;
  }

  function previewDragPayload(event: unknown) {
    return readPreviewDragPayload(
      event && typeof event === "object" ? (event as PreviewDragEventLike) : null,
      previewDraggedComponentPayload
    );
  }

  return {
    clearTemplateAssetDragState,
    handleTemplateAssetDragStart,
    insertTemplateAssetComponent,
    insertTemplateAssetHtmlIntoSource,
    previewDragPayload,
  };
}
