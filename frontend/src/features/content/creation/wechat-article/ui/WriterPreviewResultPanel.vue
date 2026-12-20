<script setup lang="ts">
import { Sparkles } from "lucide-vue-next";
import { useWriterWorkbenchHost } from "../engine/runtime/writerWorkbenchHost";
import { AppButton } from "@/shared/ui";
import WriterPreviewPane from "./WriterPreviewPane.vue";
import WriterResultPanel from "./WriterResultPanel.vue";
import type { PreviewFrameSetter, WriterPreviewPaneProps } from "../types/articleWriterViewTypes";

const host = useWriterWorkbenchHost();

interface WriterPreviewResultPanelProps extends Partial<WriterPreviewPaneProps> {
  title?: string | undefined;
  editorReady?: boolean | undefined;
  saveLoading?: boolean | undefined;
  saveDisabled?: boolean | undefined;
  saveLabel?: string | undefined;
  continueVisible?: boolean | undefined;
  setPreviewFrame: PreviewFrameSetter;
}

withDefaults(defineProps<WriterPreviewResultPanelProps>(), {
  title: "生成结果预览",
  editorReady: false,
  saveLoading: false,
  saveDisabled: false,
  saveLabel: "",
  streamActive: false,
  continueVisible: false,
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
  streamMessage: "",
  frameSrcdoc: "",
  blankPreviewDoc: "",
});

const emit = defineEmits<{
  "cancel-generation": [];
  "continue-generation": [];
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
  "save-draft": [];
  "select-end": [];
  "select-start": [];
  "table-header-color": [value: unknown];
  "text-color": [value: unknown];
  "toggle-palette": [palette: unknown];
}>();
</script>

<template>
  <WriterResultPanel title="正文编辑" variant="preview" body-class="writer-preview-result-body">
    <template #actions>
      <div class="writer-preview-head-actions">
        <AppButton
          v-if="streamActive"
          class="writer-stop-generation-button"
          size="large"
          @click="emit('cancel-generation')"
        >
          停止生成
        </AppButton>
        <AppButton
          v-else-if="continueVisible"
          class="writer-continue-generation-button"
          size="large"
          @click="emit('continue-generation')"
        >
          继续生成
        </AppButton>
        <div v-else-if="editorReady" class="flex shrink-0 items-center gap-2">
          <AppButton v-if="host && !host.readOnly.value" class="writer-assistant-handoff"
            size="small" :icon="Sparkles" :disabled="!inlineEditEnabled || saveLoading"
            title="将选中文字交给智能助手" @pointerdown.prevent="emit('hold-focus')" @mousedown.prevent
            @click="emit('run-command', 'ai-assistant')">选区改稿</AppButton>
          <AppButton class="writer-save-draft-button" size="small" :loading="saveLoading" :disabled="saveDisabled"
            @click="emit('save-draft')">{{ saveLabel }}</AppButton>
        </div>
      </div>
    </template>

    <WriterPreviewPane
      :toolbar-visible="toolbarVisible"
      :inline-edit-enabled="inlineEditEnabled"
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
      :composed-template-preview="composedTemplatePreview"
      :waiting-first-token="waitingFirstToken"
      :stream-active="streamActive"
      :stream-message="streamMessage"
      :frame-srcdoc="frameSrcdoc"
      :blank-preview-doc="blankPreviewDoc"
      :set-preview-frame="setPreviewFrame"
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
      @frame-load="emit('frame-load', $event)"
    />
  </WriterResultPanel>
</template>

<style scoped src="../styles/WriterPreviewResultPanel.css"></style>
