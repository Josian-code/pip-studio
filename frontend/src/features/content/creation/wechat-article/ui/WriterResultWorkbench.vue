<script setup lang="ts">
import WriterPlanPanel from "./WriterPlanPanel.vue";
import WriterPreviewResultPanel from "./WriterPreviewResultPanel.vue";
import WriterTemplateAssetPanel from "./WriterTemplateAssetPanel.vue";
import type {
  ContentPlanComponentItem,
  ContentPlanImageItem,
  ContentPlanSection,
  WriterResultWorkbenchProps,
} from "../types/articleWriterViewTypes";
import type { TemplateComponentLike } from "../types/templateComponentTypes";

withDefaults(defineProps<WriterResultWorkbenchProps>(), {
  composedTemplatePreview: false,
  showTemplateAssetPalette: false,
  hasPlan: false,
  templateAssetHint: "",
  templateAssetPack: null,
  templateAssetLoading: false,
  templateAssetError: "",
  previewTitle: "生成结果预览",
  editorReady: false,
  saveLoading: false,
  saveDisabled: false,
  saveLabel: "",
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
  waitingFirstToken: false,
  streamMessage: "",
  frameSrcdoc: "",
  blankPreviewDoc: "",
  plan: null,
  planHighlights: () => [],
  componentPlan: null,
  planComponentItems: () => [],
  visualPlan: null,
  planImageItems: () => [],
  planSections: () => [],
  writingTips: () => [],
  manualOutlineItems: () => [],
  streamActive: false,
  planningActive: false,
  continueVisible: false,
  imageRegenerateLoading: false,
  imageRegenerateTarget: null,
});

const emit = defineEmits<{
  "cancel-generation": [];
  "continue-generation": [];
  "copy-article": [];
  "download-article": [];
  "drag-component": [component: TemplateComponentLike];
  "drag-end": [];
  "edit-image": [image: ContentPlanImageItem];
  "font-size-change": [value: string];
  "frame-load": [event: Event];
  "heading-change": [value: string];
  "highlight-color": [value: unknown];
  "hold-focus": [];
  "insert-component": [component: TemplateComponentLike];
  "list-style": [value: unknown];
  "quote-accent": [value: string];
  "quote-accent-enabled": [enabled: boolean];
  "quote-background": [value: string];
  "quote-preset": [value: unknown];
  "run-command": [command: unknown];
  "save-draft": [];
  "scroll-component": [component: ContentPlanComponentItem];
  "scroll-image": [image: ContentPlanImageItem];
  "scroll-section": [section: ContentPlanSection, index: number];
  "select-end": [];
  "select-start": [];
  "table-header-color": [value: unknown];
  "text-color": [value: unknown];
  "toggle-palette": [palette: unknown];
}>();
</script>

<template>
  <section class="writer-preview-card writer-result-shell" aria-label="生成结果预览">
    <div
      class="writer-preview-workspace"
      :class="{
        'is-composed-template': composedTemplatePreview,
        'has-asset-sidebar': showTemplateAssetPalette,
        'has-plan-sidebar': hasPlan,
      }"
    >
      <WriterTemplateAssetPanel
        :active="showTemplateAssetPalette"
        :hint="templateAssetHint"
        :pack="templateAssetPack"
        :loading="templateAssetLoading"
        :error="templateAssetError"
        @insert-component="emit('insert-component', $event)"
        @drag-component="emit('drag-component', $event)"
        @drag-end="emit('drag-end')"
      />

      <WriterPreviewResultPanel
        :title="previewTitle"
        :editor-ready="editorReady"
        :save-loading="saveLoading"
        :save-disabled="saveDisabled"
        :save-label="saveLabel"
        :stream-active="streamActive"
        :continue-visible="continueVisible"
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
        :stream-message="streamMessage"
        :frame-srcdoc="frameSrcdoc"
        :blank-preview-doc="blankPreviewDoc"
        :set-preview-frame="setPreviewFrame"
        @cancel-generation="emit('cancel-generation')"
        @save-draft="emit('save-draft')"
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
        @continue-generation="emit('continue-generation')"
      />

      <WriterPlanPanel
        :plan="plan"
        :highlights="planHighlights"
        :component-plan="componentPlan"
        :component-items="planComponentItems"
        :visual-plan="visualPlan"
        :image-items="planImageItems"
        :sections="planSections"
        :writing-tips="writingTips"
        :manual-outline-items="manualOutlineItems"
        :stream-active="streamActive"
        :planning-active="planningActive"
        :image-regenerate-loading="imageRegenerateLoading"
        :image-regenerate-target="imageRegenerateTarget"
        :image-title-resolver="imageTitleResolver"
        @scroll-image="emit('scroll-image', $event)"
        @scroll-component="emit('scroll-component', $event)"
        @edit-image="emit('edit-image', $event)"
        @scroll-section="(section, index) => emit('scroll-section', section, index)"
      />
    </div>
  </section>
</template>

<style scoped src="../styles/WriterResultWorkbench.css"></style>
