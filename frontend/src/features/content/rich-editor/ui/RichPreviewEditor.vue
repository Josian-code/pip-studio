<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, ref, watch } from "vue";
import { EditorContent, useEditor } from "@tiptap/vue-3";
import StarterKit from "@tiptap/starter-kit";
import { splitBlockKeepMarks } from "prosemirror-commands";
import Link from "@tiptap/extension-link";
import Image from "@tiptap/extension-image";
import Placeholder from "@tiptap/extension-placeholder";
import TextAlign from "@tiptap/extension-text-align";
import { BackgroundColor, FontSize, LineHeight, TextStyle } from "@tiptap/extension-text-style";
import Color from "@tiptap/extension-color";
import Highlight from "@tiptap/extension-highlight";
import { Table } from "@tiptap/extension-table";
import TableRow from "@tiptap/extension-table-row";
import TableCell from "@tiptap/extension-table-cell";
import Underline from "@tiptap/extension-underline";
import { appMessage as message } from "@/shared/lib/notification";

import { coerceStyleColor, darkenHex, hexToRgb, normalizeHexColorInput } from "../engine/core/color";
import { getStyleValue } from "../engine/core/htmlStyle";
import { usePreviewEditorAiActions } from "../engine/plugins/ai/usePreviewEditorAiActions";
import { usePreviewEditorContentExport } from "../engine/plugins/export/usePreviewEditorContentExport";
import { usePreviewEditorImageActions } from "../engine/plugins/image/usePreviewEditorImageActions";
import { usePreviewEditorSelectionRuntime } from "../engine/plugins/interaction/usePreviewEditorSelectionRuntime";
import {
  previewQuoteBgPresets as quoteBgPresets,
  previewTableHeaderPresets as tableHeaderPresets,
} from "../engine/plugins/toolbar/presets";
import { usePreviewEditorFormattingActions } from "../engine/plugins/toolbar/usePreviewEditorFormattingActions";
import { usePreviewEditorQuoteActions } from "../engine/plugins/quote/usePreviewEditorQuoteActions";
import { usePreviewEditorScrollSync } from "../engine/plugins/scroll/usePreviewEditorScrollSync";
import { createPreviewEditorSchemaExtensions } from "../engine/plugins/schema/previewEditorExtensions";
import { sanitizePreviewEditorHtml as sanitizeHtml } from "../engine/plugins/schema/previewEditorSanitizer";
import { usePreviewEditorTableActions } from "../engine/plugins/table/usePreviewEditorTableActions";
import {
  resolveTableGridColor,
  resolveTableHeaderTextColor as resolveTableHeaderTextColorBase,
} from "../engine/plugins/table/tableHtmlStyle";
import { extractTemplateSkinVars } from "../engine/plugins/material-template/templateAssets";
import { usePreviewEditorTemplateAssetInsertion } from "../engine/plugins/material-template/usePreviewEditorTemplateAssetInsertion";
import type {
  PreviewEditorToolbarActions,
  RichEditorArticleId,
  RichEditorContentFormat,
  RichEditorServices,
  RichEditorTemplateSkinVars,
} from "../types";
import { AppModal } from "@/shared/ui";
import PreviewEditorToolbar from "./PreviewEditorToolbar.vue";

interface RichPreviewEditorProps {
  modelValue?: string | undefined;
  placeholder?: string | undefined;
  readOnly?: boolean | undefined;
  saving?: boolean | undefined;
  articleId?: NonNullable<RichEditorArticleId> | null | undefined;
  services?: RichEditorServices | undefined;
  contentFormat?: RichEditorContentFormat | undefined;
  height?: string | undefined;
  templatePreviewDoc?: string | undefined;
  streamingMask?: boolean | undefined;
}

const props = withDefaults(defineProps<RichPreviewEditorProps>(), {
  modelValue: "",
  placeholder: "开始编辑正文",
  readOnly: false,
  saving: false,
  articleId: null,
  services: () => ({}),
  contentFormat: "html",
  height: "640px",
  templatePreviewDoc: "",
  streamingMask: false,
});

const emit = defineEmits<{
  "update:modelValue": [value: string];
  save: [];
  scroll: [metrics: unknown];
}>();

const scrollHost = ref<HTMLElement | null>(null);
const imageFileInput = ref<HTMLInputElement | null>(null);
const aiOpen = ref(false);
const aiLoading = ref(false);
const aiMode = ref("polish");
const aiInstruction = ref("");
const linkOpen = ref(false);
const linkHref = ref("https://");
const activePalette = ref("");
const customTextColor = ref("#1d1d1f");
const customHighlightColor = ref("#fff3bf");
const DEFAULT_QUOTE_BG = "#f5f5ff";
const DEFAULT_QUOTE_ACCENT = "#5e5ce6";
const templateSkinVars = ref<RichEditorTemplateSkinVars>({});
let syncingFromOutside = false;
let lastEmittedHtml = "";
let pendingLinkSubmit: ((href: unknown) => boolean) | null = null;

const hasTemplateSkin = computed(() => Object.keys(templateSkinVars.value || {}).length > 0);
const {
  bumpSelectionVersion,
  clampSelectionRange,
  getCurrentSelectedText,
  getCurrentTextBlockRange,
  getPlainContextAround,
  getStateSelectionRange,
  isActive,
  markSelectionChanged,
  rememberSelection,
  restoreSelectionRange,
  run,
  selectionVersion,
  setSavedSelection,
} = usePreviewEditorSelectionRuntime({
  getEditor: () => editor.value || null,
  getScrollTop: () => getScrollTop(),
  isReadOnly: () => props.readOnly,
  restoreScrollTop: (scrollTop) => restoreScrollTop(scrollTop),
});
const {
  customQuoteBgColor,
  quoteBgPresetOptions,
  quoteThemeDefaults,
  applyQuoteBackground,
  resolveQuoteAccentColor,
  syncQuotePaletteColor,
  syncQuoteThemeDraft,
  toggleQuoteBlock,
} = usePreviewEditorQuoteActions({
  defaultBackground: DEFAULT_QUOTE_BG,
  defaultAccent: DEFAULT_QUOTE_ACCENT,
  presets: quoteBgPresets,
  getPreviewDoc: () => props.templatePreviewDoc,
  getBlockquoteAttrs: () => editor.value?.getAttributes?.("blockquote") || {},
  isBlockquoteActive: () => editor.value?.isActive("blockquote"),
  runWithChain: (callback) => run(callback),
  closePalette: () => closePalette(),
  normalizeColor: (value, fallback) => normalizeHexColor(value, fallback),
  coerceColor: (value, fallback) => coerceStyleColor(value, fallback),
  extractStyleColor: (style, propertyName) => extractStyleColor(style, propertyName),
  darkenColor: (value) => darkenHex(value),
});
const {
  applyHighlightColor,
  applyTextColor,
  clearFormatting,
  clearLink,
  currentBlockValue,
  insertImageByUrl,
  setBlock,
  setLink,
} = usePreviewEditorFormattingActions({
  customHighlightColor,
  customTextColor,
  selectionVersion,
  getEditor: () => editor.value || null,
  isReadOnly: () => props.readOnly,
  run: (callback, options) => run((chain) => callback(chain as never), options),
  toggleQuoteBlock,
  normalizeHexColor: (value, fallback) => normalizeHexColor(value, fallback),
  clampSelectionRange: (range) => clampSelectionRange(range),
  getStateSelectionRange: () => getStateSelectionRange(),
  getScrollTop: () => getScrollTop(),
  restoreScrollTop: (scrollTop) => restoreScrollTop(scrollTop),
  setSavedSelection: (range) => setSavedSelection(range),
  closePalette: () => closePalette(),
  requestLinkHref: (request) => requestLinkHref(request),
});
const { tableCols, tableHeaderColor, tableOpen, tableRows, insertPickedTable, openTablePicker, setTablePreset } =
  usePreviewEditorTableActions({
    insertTableHtml: (html) => run((chain) => chain.insertContent(html)),
    normalizeColor: (value, fallback) => normalizeHexColor(value, fallback),
    resolveHeaderTextColor: (background) => resolveTableHeaderTextColor(background),
  });
const {
  imageAlt,
  imageLoading,
  imageOpen,
  imagePreviewName,
  imagePreviewUrl,
  imagePrompt,
  imageUploading,
  chooseLocalImage,
  generateAiImage,
  insertAiPreviewImage,
  openImageDialog,
  uploadLocalImage,
} = usePreviewEditorImageActions({
  getArticleId: () => props.articleId,
  getFileInput: () => imageFileInput.value,
  insertImage: (src, alt) => {
    const imageSrc = String(src || "").trim();
    return imageSrc ? insertImageByUrl(imageSrc, alt) : false;
  },
  uploadImage: (formData) => props.services.uploadImage?.(formData),
  generateImage: (payload) => props.services.generateImage?.(payload),
  notify: message,
});
const { aiTitle, openAi, runAi } = usePreviewEditorAiActions({
  state: {
    aiOpen,
    aiLoading,
    aiMode,
    aiInstruction,
  },
  getArticleId: () => props.articleId,
  getEditor: () => editor.value || null,
  getContentFormat: () => props.contentFormat,
  getCurrentTextBlockRange: () => getCurrentTextBlockRange(),
  getCurrentSelectedText: () => getCurrentSelectedText(),
  clampSelectionRange: (range) => clampSelectionRange(range),
  getPlainContextAround: (range) => getPlainContextAround(range),
  getScrollTop: () => getScrollTop(),
  assistText: (payload) => props.services.assistText?.(payload),
  insertGeneratedText: ({ editor: currentEditor, generatedText, operation, range, scrollTop }) => {
    const chain = currentEditor.chain().focus(null, { scrollIntoView: false });
    if (operation === "rewrite") {
      chain.setTextSelection(range).deleteSelection().insertContent(generatedText).run();
    } else {
      chain.setTextSelection(range.to).insertContent(generatedText).run();
    }
    rememberSelection();
    nextTick(() => restoreScrollTop(scrollTop));
  },
  notify: message,
});
const { copyArticleContent } = usePreviewEditorContentExport({
  getEditor: () => editor.value,
  getScrollHost: () => scrollHost.value,
  notify: message,
});
const {
  focusLogicalBlock,
  getScrollMetrics,
  getScrollTop,
  getViewportBlockIndex,
  guardScrollTop,
  queueScrollMetrics,
  restoreScrollTop,
  scrollLogicalBlock,
  scrollToBottom,
  setScrollRatio,
} = usePreviewEditorScrollSync({
  getEditor: () => editor.value,
  getScrollHost: () => scrollHost.value,
  emitScroll: (metrics) => emit("scroll", metrics),
});
const { assetDragActive, handleAssetDragLeave, handleAssetDragOver, handleAssetDrop, insertTemplateAssetHtml } =
  usePreviewEditorTemplateAssetInsertion({
    bumpSelectionVersion,
    clampSelectionRange,
    getEditor: () => editor.value || null,
    getScrollHost: () => scrollHost.value,
    getScrollTop: () => getScrollTop(),
    isReadOnly: () => props.readOnly,
    rememberSelection,
    restoreScrollTop: (scrollTop) => restoreScrollTop(scrollTop),
    restoreSelectionRange,
    sanitizeHtml: (html) => sanitizeHtml(html),
  });

function normalizeHexColor(value: unknown, fallback = ""): string {
  return normalizeHexColorInput(value, fallback);
}

function resolveTableHeaderTextColor(backgroundColor: string): string {
  return resolveTableHeaderTextColorBase(backgroundColor, hexToRgb);
}

function openPalette(name: unknown): void {
  rememberSelection();
  const paletteName = String(name || "");
  const shouldOpen = activePalette.value !== paletteName;
  activePalette.value = shouldOpen ? paletteName : "";
  if (shouldOpen && paletteName === "quote") {
    syncQuotePaletteColor();
  }
}

function closePalette() {
  activePalette.value = "";
}

function extractStyleColor(styleText: unknown, propertyName: unknown): string {
  return String(getStyleValue(styleText, String(propertyName || "")) || "");
}

function closeLinkModal() {
  linkOpen.value = false;
  linkHref.value = "https://";
  pendingLinkSubmit = null;
}

function requestLinkHref(request: { initialHref: string; submit: (href: unknown) => boolean }) {
  pendingLinkSubmit = request.submit;
  linkHref.value = request.initialHref || "https://";
  linkOpen.value = true;
}

function submitLinkHref() {
  const submit = pendingLinkSubmit;
  if (submit) {
    submit(linkHref.value);
  }
  closeLinkModal();
}

const { ColoredBlockquote, ColoredTableHeader, TemplateArticle, TemplateDiv, TemplateSection } =
  createPreviewEditorSchemaExtensions({
    coerceStyleColor,
    extractStyleColor,
    normalizeHexColor,
    resolveQuoteAccentColor,
    resolveTableGridColor,
    resolveTableHeaderTextColor,
    getQuoteThemeDefaults: () => quoteThemeDefaults.value,
  });

const editor = useEditor({
  content: sanitizeHtml(props.modelValue),
  editable: !props.readOnly,
  extensions: [
    StarterKit.configure({
      blockquote: false,
      heading: { levels: [1, 2, 3, 4] },
    }),
    Underline,
    TextStyle,
    FontSize,
    LineHeight,
    BackgroundColor,
    Color,
    Highlight.configure({ multicolor: true }),
    TextAlign.configure({ types: ["heading", "paragraph"] }),
    Link.configure({
      openOnClick: false,
      autolink: true,
      defaultProtocol: "https",
      HTMLAttributes: {
        target: "_blank",
        rel: "noopener noreferrer",
      },
    }),
    Image.configure({ allowBase64: true }),
    Table.configure({ resizable: true }),
    TableRow,
    ColoredTableHeader,
    TableCell,
    ColoredBlockquote,
    TemplateSection,
    TemplateArticle,
    TemplateDiv,
    Placeholder.configure({
      placeholder: props.placeholder,
    }),
  ],
  editorProps: {
    attributes: {
      class: "article-preview-editor-prose",
    },
    handleKeyDown(_view, event) {
      if (event.key !== "Enter") return false;
      if (
        !event.shiftKey &&
        !event.altKey &&
        !event.metaKey &&
        !event.ctrlKey &&
        editor.value?.isActive("blockquote")
      ) {
        const handled = splitBlockKeepMarks(editor.value.view.state, editor.value.view.dispatch, editor.value.view);
        if (handled) {
          event.preventDefault();
          nextTick(() => {
            rememberSelection();
            queueScrollMetrics();
          });
          return true;
        }
      }
      const scrollTop = getScrollTop();
      guardScrollTop(scrollTop);
      return false;
    },
  },
  onUpdate({ editor: currentEditor }) {
    if (syncingFromOutside) return;
    rememberSelection(currentEditor);
    const nextHtml = sanitizeHtml(currentEditor.getHTML());
    lastEmittedHtml = nextHtml;
    emit("update:modelValue", nextHtml);
    queueScrollMetrics();
  },
  onSelectionUpdate({ editor: currentEditor }) {
    markSelectionChanged(currentEditor);
  },
  onTransaction({ editor: currentEditor }) {
    markSelectionChanged(currentEditor);
  },
});

const previewToolbarActions: PreviewEditorToolbarActions = {
  alignCenter: () => run((chain) => chain.setTextAlign("center")),
  alignLeft: () => run((chain) => chain.setTextAlign("left")),
  alignRight: () => run((chain) => chain.setTextAlign("right")),
  applyHighlightColor,
  applyQuoteBackground,
  applyTextColor,
  clearFormatting,
  clearLink,
  copyArticleContent,
  insertDivider: () => run((chain) => chain.setHorizontalRule()),
  openAi: (mode) => openAi(String(mode || "")),
  openImageDialog,
  openPalette,
  openTablePicker,
  redo: () => run((chain) => chain.redo()),
  rememberSelection: () => rememberSelection(),
  save: () => emit("save"),
  setBlock,
  setLink,
  toggleBold: () => run((chain) => chain.toggleBold()),
  toggleBulletList: () => run((chain) => chain.toggleBulletList()),
  toggleCode: () => run((chain) => chain.toggleCode()),
  toggleItalic: () => run((chain) => chain.toggleItalic()),
  toggleOrderedList: () => run((chain) => chain.toggleOrderedList()),
  toggleQuoteBlock,
  toggleStrike: () => run((chain) => chain.toggleStrike()),
  toggleUnderline: () => run((chain) => chain.toggleUnderline()),
  undo: () => run((chain) => chain.undo()),
};

watch(
  () => props.modelValue,
  (value) => {
    const currentEditor = editor.value;
    if (!currentEditor) return;
    const nextValue = sanitizeHtml(value);
    const currentValue = sanitizeHtml(currentEditor.getHTML());
    if (nextValue === lastEmittedHtml || currentValue === nextValue) {
      lastEmittedHtml = nextValue;
      return;
    }
    const scrollTop = getScrollTop();
    const selectionBefore = clampSelectionRange() || getStateSelectionRange();
    syncingFromOutside = true;
    currentEditor.commands.setContent(nextValue, { emitUpdate: false });
    syncingFromOutside = false;
    lastEmittedHtml = nextValue;
    nextTick(() => {
      restoreSelectionRange(selectionBefore);
      restoreScrollTop(scrollTop);
    });
  }
);

watch(
  () => props.readOnly,
  (readOnly) => {
    editor.value?.setEditable(!readOnly);
  }
);

watch(
  () => props.templatePreviewDoc,
  (value) => {
    templateSkinVars.value = extractTemplateSkinVars(value);
    syncQuoteThemeDraft(true);
  },
  { immediate: true }
);

onBeforeUnmount(() => {
  editor.value?.destroy();
});

defineExpose({
  getScrollMetrics,
  setScrollRatio,
  setScrollTop: restoreScrollTop,
  scrollToBottom,
  scrollLogicalBlock,
  getViewportBlockIndex,
  focusLogicalBlock,
  insertTemplateAssetHtml,
});
</script>

<template>
  <div
    class="article-preview-editor"
    :class="{ 'has-template-skin': hasTemplateSkin, 'is-asset-drop-active': assetDragActive }"
    :style="{ height, ...templateSkinVars }"
  >
    <PreviewEditorToolbar
      v-model:custom-highlight-color="customHighlightColor"
      v-model:custom-quote-bg-color="customQuoteBgColor"
      v-model:custom-text-color="customTextColor"
      :actions="previewToolbarActions"
      :active-palette="activePalette"
      :current-block-value="currentBlockValue"
      :is-active="isActive"
      :quote-bg-preset-options="quoteBgPresetOptions"
      :read-only="readOnly"
      :saving="saving"
    />

    <div
      ref="scrollHost"
      class="article-preview-scroll"
      @scroll="queueScrollMetrics"
      @dragover="handleAssetDragOver"
      @dragleave="handleAssetDragLeave"
      @drop="handleAssetDrop"
    >
      <article class="article-preview-paper">
        <EditorContent v-if="editor" :editor="editor" />
      </article>
    </div>

    <div v-if="streamingMask" class="article-preview-loading-mask" aria-hidden="true">
      <div class="article-preview-loading-mask-card">
        <span class="article-preview-loading-spinner"></span>
        <strong>AI 正在生成正文</strong>
        <span>正式开始流式输出后，这层遮罩会自动消失。</span>
      </div>
    </div>

    <input ref="imageFileInput" class="hidden-file-input" type="file" accept="image/*" @change="uploadLocalImage" />

    <AppModal v-model:open="tableOpen" title="插入表格" ok-text="插入" cancel-text="取消" @ok="insertPickedTable">
      <div class="preview-editor-form-grid">
        <label>
          <span>行数</span>
          <input v-model.number="tableRows" type="number" min="1" max="12" />
        </label>
        <label>
          <span>列数</span>
          <input v-model.number="tableCols" type="number" min="1" max="8" />
        </label>
      </div>
      <div class="table-header-color-panel">
        <span>表头颜色</span>
        <div class="table-header-color-row">
          <button
            v-for="item in tableHeaderPresets"
            :key="item.value"
            type="button"
            class="toolbar-swatch"
            :class="{ active: tableHeaderColor === item.value }"
            :style="{ backgroundColor: item.value }"
            :aria-label="`表头颜色：${item.label}`"
            @click="tableHeaderColor = item.value"
          ></button>
          <input v-model="tableHeaderColor" type="color" />
        </div>
      </div>
      <div class="table-preset-row">
        <button type="button" @click="setTablePreset(2, 2)">2 x 2</button>
        <button type="button" @click="setTablePreset(3, 3)">3 x 3</button>
        <button type="button" @click="setTablePreset(4, 4)">4 x 4</button>
        <button type="button" @click="setTablePreset(5, 3)">5 x 3</button>
      </div>
    </AppModal>

    <AppModal
      v-model:open="linkOpen"
      title="输入链接地址"
      ok-text="确认"
      cancel-text="取消"
      @ok="submitLinkHref"
      @cancel="closeLinkModal"
    >
      <div class="preview-editor-link-panel">
        <input
          v-model="linkHref"
          aria-label="输入链接地址"
          placeholder="https://"
          type="url"
          @keydown.enter.prevent="submitLinkHref"
        />
      </div>
    </AppModal>

    <AppModal v-model:open="imageOpen" title="插入图片" :confirm-loading="imageLoading || imageUploading">
      <template #footer>
        <div class="preview-editor-modal-footer">
          <button type="button" class="preview-editor-secondary-btn" @click="imageOpen = false">关闭</button>
          <button
            v-if="imagePreviewUrl"
            type="button"
            class="preview-editor-primary-btn"
            :disabled="imageLoading || imageUploading"
            @click="insertAiPreviewImage"
          >
            确定插入 AI 图片
          </button>
        </div>
      </template>
      <div class="preview-editor-image-panel">
        <button type="button" class="preview-editor-secondary-btn" :disabled="imageUploading" @click="chooseLocalImage">
          {{ imageUploading ? "上传中" : "选择本地图片" }}
        </button>
        <label>
          <span>AI 图片要求</span>
          <textarea
            v-model="imagePrompt"
            rows="4"
            placeholder="例如：16:9 科技商业风格，表现 AI 算力成本和企业决策压力，不要文字"
          ></textarea>
        </label>
        <button type="button" class="preview-editor-secondary-btn" :disabled="imageLoading" @click="generateAiImage">
          {{ imageLoading ? "生成中" : "生成 AI 图片预览" }}
        </button>
        <div v-if="imagePreviewUrl" class="image-preview-box">
          <img :src="imagePreviewUrl" :alt="imagePreviewName || 'AI 配图预览'" />
          <span>预览确认无误后，点击底部按钮插入正文。</span>
        </div>
      </div>
    </AppModal>

    <AppModal
      v-model:open="aiOpen"
      :title="aiTitle"
      ok-text="开始"
      cancel-text="取消"
      :confirm-loading="aiLoading"
      @ok="runAi"
    >
      <label class="preview-editor-ai-panel">
        <span>处理要求</span>
        <textarea v-model="aiInstruction" rows="5"></textarea>
      </label>
    </AppModal>
  </div>
</template>

<style scoped src="../styles/RichPreviewEditor.css"></style>
