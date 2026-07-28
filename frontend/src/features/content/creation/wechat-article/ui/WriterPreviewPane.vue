<script setup lang="ts">
import { BaseRichEditorToolbar } from "@/features/content/rich-editor";
import { AppPhonePreview, AppSpin } from "@/shared/ui";
import type { WriterPreviewPaneProps } from "../types/articleWriterViewTypes";

withDefaults(defineProps<Partial<WriterPreviewPaneProps>>(), {
  toolbarVisible: false,
  inlineEditEnabled: false,
  palette: "",
  blockValue: "paragraph",
  blockOptions: () => [],
  fontSizeValue: "16px",
  fontSizeOptions: () => [],
  textColorPresets: () => [],
  highlightPresets: () => [],
  listStyleOptions: () => [],
  quoteBgPresetOptions: () => [],
  quoteAccentEnabled: false,
  tableHeaderPresets: () => [],
  tableThemeGradient: "",
  customTextColor: "#1d1d1f",
  customHighlightColor: "#fff3bf",
  customQuoteBgColor: "",
  customQuoteAccentColor: "",
  customTableHeaderColor: "",
  composedTemplatePreview: false,
  waitingFirstToken: false,
  streamActive: false,
  streamMessage: "",
  frameSrcdoc: "",
  blankPreviewDoc: "",
  setPreviewFrame: () => {},
});

const emit = defineEmits<{
  "copy-article": [];
  "download-article": [];
  "font-size-change": [value: string];
  "frame-load": [event: Event];
  "heading-change": [value: string];
  "highlight-color": [value: unknown];
  "hold-focus": [];
  "list-style": [value: unknown];
  "quote-accent": [value: string];
  "quote-accent-enabled": [enabled: boolean];
  "quote-background": [value: string];
  "quote-preset": [value: unknown];
  "run-command": [command: unknown];
  "select-end": [];
  "select-start": [];
  "table-header-color": [value: unknown];
  "text-color": [value: unknown];
  "toggle-palette": [palette: unknown];
}>();
</script>

<template>
  <div class="writer-preview-pane">
    <BaseRichEditorToolbar
      v-if="toolbarVisible"
      :locked="!inlineEditEnabled"
      :palette="palette"
      :block-value="blockValue"
      :block-options="blockOptions"
      :font-size-value="fontSizeValue"
      :font-size-options="fontSizeOptions"
      :text-color-presets="textColorPresets"
      :highlight-presets="highlightPresets"
      :list-style-options="listStyleOptions"
      :quote-bg-preset-options="quoteBgPresetOptions"
      :quote-accent-enabled="quoteAccentEnabled"
      :table-header-presets="tableHeaderPresets"
      :table-theme-gradient="tableThemeGradient"
      :custom-text-color="customTextColor"
      :custom-highlight-color="customHighlightColor"
      :custom-quote-bg-color="customQuoteBgColor"
      :custom-quote-accent-color="customQuoteAccentColor"
      :custom-table-header-color="customTableHeaderColor"
      @hold-focus="emit('hold-focus')"
      @select-start="emit('select-start')"
      @select-end="emit('select-end')"
      @heading-change="emit('heading-change', $event)"
      @font-size-change="emit('font-size-change', $event)"
      @run-command="emit('run-command', $event)"
      @toggle-palette="emit('toggle-palette', $event)"
      @text-color="emit('text-color', $event)"
      @highlight-color="emit('highlight-color', $event)"
      @list-style="emit('list-style', $event)"
      @quote-preset="emit('quote-preset', $event)"
      @quote-background="emit('quote-background', $event)"
      @quote-accent="emit('quote-accent', $event)"
      @quote-accent-enabled="emit('quote-accent-enabled', $event)"
      @table-header-color="emit('table-header-color', $event)"
      @copy-article="emit('copy-article')"
      @download-article="emit('download-article')"
    />

    <div :class="composedTemplatePreview ? 'composed-template-preview-pane' : 'desktop-template-preview-pane'">
      <AppPhonePreview :streaming="streamActive" body-class="writer-phone-preview-body">
        <div v-if="waitingFirstToken" class="stream-first-token-mask">
          <AppSpin />
          <strong>AI 输出中</strong>
          <span>{{ streamMessage || "正在整理第一段内容..." }}</span>
        </div>
        <iframe
          :ref="setPreviewFrame"
          class="editor-preview-frame stream-preview-frame"
          :srcdoc="frameSrcdoc || blankPreviewDoc"
          @load="emit('frame-load', $event)"
        ></iframe>
      </AppPhonePreview>
    </div>
  </div>
</template>

<style scoped src="../styles/WriterPreviewPane.css"></style>
