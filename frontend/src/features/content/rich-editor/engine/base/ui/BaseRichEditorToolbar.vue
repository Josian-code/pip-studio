<script setup lang="ts">
import { computed, ref } from "vue";
import AlignmentTool from "./tools/AlignmentTool.vue";
import AiTool from "./tools/AiTool.vue";
import BlockFormatTool from "./tools/BlockFormatTool.vue";
import ClearFormatTool from "./tools/ClearFormatTool.vue";
import DividerTool from "./tools/DividerTool.vue";
import ExportTool from "./tools/ExportTool.vue";
import FontSizeTool from "./tools/FontSizeTool.vue";
import HighlightPanel from "./tools/HighlightPanel.vue";
import HighlightTool from "./tools/HighlightTool.vue";
import HistoryTool from "./tools/HistoryTool.vue";
import ImageTool from "./tools/ImageTool.vue";
import InlineStyleTool from "./tools/InlineStyleTool.vue";
import LinkTool from "./tools/LinkTool.vue";
import ListStylePanel from "./tools/ListStylePanel.vue";
import ListStyleTool from "./tools/ListStyleTool.vue";
import QuoteStylePanel from "./tools/QuoteStylePanel.vue";
import QuoteTool from "./tools/QuoteTool.vue";
import TableStylePanel from "./tools/TableStylePanel.vue";
import TableTool from "./tools/TableTool.vue";
import TextColorPanel from "./tools/TextColorPanel.vue";
import TextColorTool from "./tools/TextColorTool.vue";
import ToolbarPanel from "./toolbar/ToolbarPanel.vue";
import ToolbarSeparator from "./toolbar/ToolbarSeparator.vue";
import type {
  RichEditorColorPreset,
  RichEditorListStyleOption,
  RichEditorQuotePreset,
  RichEditorSelectOption,
  RichEditorTableColorPreset,
  RichEditorToolbarCommand,
  RichEditorToolbarPalette,
} from "../types";

interface BaseRichEditorToolbarProps {
  locked?: boolean | undefined;
  palette?: string | undefined;
  blockValue?: string | undefined;
  blockOptions?: RichEditorSelectOption[] | undefined;
  fontSizeValue?: string | undefined;
  fontSizeOptions?: RichEditorSelectOption[] | undefined;
  textColorPresets?: RichEditorColorPreset[] | undefined;
  highlightPresets?: RichEditorColorPreset[] | undefined;
  listStyleOptions?: RichEditorListStyleOption[] | undefined;
  quoteBgPresetOptions?: RichEditorQuotePreset[] | undefined;
  quoteAccentEnabled?: boolean | undefined;
  tableHeaderPresets?: RichEditorTableColorPreset[] | undefined;
  tableThemeGradient?: string | undefined;
  customTextColor?: string | undefined;
  customHighlightColor?: string | undefined;
  customQuoteBgColor?: string | undefined;
  customQuoteAccentColor?: string | undefined;
  customTableHeaderColor?: string | undefined;
}

withDefaults(defineProps<BaseRichEditorToolbarProps>(), {
  locked: false,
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
  customQuoteBgColor: "#f5f5ff",
  customQuoteAccentColor: "#5e5ce6",
  customTableHeaderColor: "#f5f7ff",
});

const emit = defineEmits<{
  "hold-focus": [];
  "select-start": [];
  "select-end": [];
  "heading-change": [value: string];
  "font-size-change": [value: string];
  "run-command": [command: RichEditorToolbarCommand];
  "toggle-palette": [palette: RichEditorToolbarPalette];
  "text-color": [value: unknown];
  "highlight-color": [value: unknown];
  "list-style": [value: unknown];
  "quote-preset": [preset: RichEditorQuotePreset];
  "quote-background": [value: string];
  "quote-accent": [value: string];
  "quote-accent-enabled": [enabled: boolean];
  "table-header-color": [value: unknown];
  "copy-article": [];
  "download-article": [];
}>();

const tooltipVisible = ref(false);
const tooltipText = ref("");
const tooltipX = ref(0);
const tooltipY = ref(0);

const tooltipStyle = computed(() => ({
  left: `${tooltipX.value}px`,
  top: `${tooltipY.value}px`,
}));

function tooltipNodeFromTarget(target: EventTarget | null) {
  const element = target instanceof Element ? target : null;
  return element?.closest("[data-toolbar-tooltip]") || null;
}

function tooltipTextForNode(node: Element | null) {
  return String(node?.getAttribute?.("data-toolbar-tooltip") || node?.getAttribute?.("aria-label") || "").trim();
}

function positionTooltip(node: Element | null) {
  if (!(node instanceof HTMLElement)) return;
  const rect = node.getBoundingClientRect();
  tooltipX.value = rect.left + rect.width / 2;
  tooltipY.value = rect.bottom + 10;
}

function showTooltip(node: Element | null) {
  const text = tooltipTextForNode(node);
  if (!text) {
    hideTooltip();
    return;
  }
  tooltipText.value = text;
  positionTooltip(node);
  tooltipVisible.value = true;
}

function handleToolbarHover(event: MouseEvent) {
  const node = tooltipNodeFromTarget(event?.target);
  if (!node) {
    hideTooltip();
    return;
  }
  showTooltip(node);
}

function moveToolbarTooltip(event: MouseEvent) {
  const node = tooltipNodeFromTarget(event?.target);
  if (!node) {
    hideTooltip();
    return;
  }
  if (tooltipText.value !== tooltipTextForNode(node)) {
    showTooltip(node);
    return;
  }
  positionTooltip(node);
}

function hideTooltip() {
  tooltipVisible.value = false;
  tooltipText.value = "";
}
</script>

<template>
  <div class="rte-toolbar-stack" :class="{ 'is-locked': locked }">
    <div
      class="rte-toolbar"
      role="toolbar"
      aria-label="预览文本编辑器工具栏"
      @mousedown.capture="emit('hold-focus')"
      @mouseover.capture="handleToolbarHover"
      @mousemove.capture="moveToolbarTooltip"
      @mouseleave.capture="hideTooltip"
      @click.capture="hideTooltip"
    >
      <HistoryTool @run-command="emit('run-command', $event)" />
      <ToolbarSeparator />

      <BlockFormatTool
        :value="blockValue"
        :options="blockOptions"
        @select-start="emit('select-start')"
        @select-end="emit('select-end')"
        @change="emit('heading-change', $event)"
      />
      <FontSizeTool
        :value="fontSizeValue"
        :options="fontSizeOptions"
        @select-start="emit('select-start')"
        @select-end="emit('select-end')"
        @change="emit('font-size-change', $event)"
      />
      <InlineStyleTool @run-command="emit('run-command', $event)" />
      <TextColorTool :active="palette === 'text'" @toggle-palette="emit('toggle-palette', $event)" />
      <HighlightTool :active="palette === 'highlight'" @toggle-palette="emit('toggle-palette', $event)" />

      <ToolbarSeparator />
      <AlignmentTool @run-command="emit('run-command', $event)" />

      <ToolbarSeparator />
      <QuoteTool
        :style-active="palette === 'quote'"
        @run-command="emit('run-command', $event)"
        @toggle-palette="emit('toggle-palette', $event)"
      />
      <ListStyleTool :active="palette === 'list'" @toggle-palette="emit('toggle-palette', $event)" />
      <LinkTool @run-command="emit('run-command', $event)" />
      <ImageTool @run-command="emit('run-command', $event)" />
      <TableTool
        :style-active="palette === 'table'"
        @run-command="emit('run-command', $event)"
        @toggle-palette="emit('toggle-palette', $event)"
      />
      <DividerTool @run-command="emit('run-command', $event)" />
      <ClearFormatTool @run-command="emit('run-command', $event)" />

      <ToolbarSeparator />
      <AiTool @run-command="emit('run-command', $event)" />
      <ExportTool @copy-article="emit('copy-article')" @download-article="emit('download-article')" />
    </div>

    <teleport to="body">
      <div v-if="tooltipVisible" class="rte-floating-tooltip" :style="tooltipStyle">
        {{ tooltipText }}
      </div>
    </teleport>

    <ToolbarPanel v-if="!locked && palette === 'text'" title="文字颜色" @hold-focus="emit('hold-focus')">
      <TextColorPanel :presets="textColorPresets" :custom-color="customTextColor" @pick="emit('text-color', $event)" />
    </ToolbarPanel>

    <ToolbarPanel v-else-if="!locked && palette === 'highlight'" title="文字背景色" @hold-focus="emit('hold-focus')">
      <HighlightPanel
        :presets="highlightPresets"
        :custom-color="customHighlightColor"
        @pick="emit('highlight-color', $event)"
      />
    </ToolbarPanel>

    <ToolbarPanel v-else-if="!locked && palette === 'list'" title="序列列表" @hold-focus="emit('hold-focus')">
      <ListStylePanel :options="listStyleOptions" @pick="emit('list-style', $event)" />
    </ToolbarPanel>

    <ToolbarPanel v-else-if="!locked && palette === 'quote'" title="引用块样式" @hold-focus="emit('hold-focus')">
      <QuoteStylePanel
        :presets="quoteBgPresetOptions"
        :accent-enabled="quoteAccentEnabled"
        :custom-bg-color="customQuoteBgColor"
        :custom-accent-color="customQuoteAccentColor"
        @preset="emit('quote-preset', $event)"
        @background="emit('quote-background', $event)"
        @accent="emit('quote-accent', $event)"
        @accent-enabled="emit('quote-accent-enabled', $event)"
      />
    </ToolbarPanel>

    <ToolbarPanel v-else-if="!locked && palette === 'table'" title="表格底色" @hold-focus="emit('hold-focus')">
      <TableStylePanel
        :presets="tableHeaderPresets"
        :theme-gradient="tableThemeGradient"
        :custom-color="customTableHeaderColor"
        @pick="emit('table-header-color', $event)"
      />
    </ToolbarPanel>
  </div>
</template>

<style scoped>
.rte-toolbar-stack {
  display: flex;
  flex-direction: column;
  gap: 10px;
  min-width: 0;
}

.rte-toolbar-stack.is-locked .rte-toolbar {
  opacity: 0.76;
}

.rte-toolbar-stack.is-locked .rte-toolbar :deep(button),
.rte-toolbar-stack.is-locked .rte-toolbar :deep(select) {
  pointer-events: none;
}

.rte-toolbar {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: nowrap;
  min-width: 0;
  padding: 10px 12px;
  border: 1px solid rgba(31, 45, 38, 0.1);
  border-radius: 14px;
  background: rgba(255, 255, 255, 0.96);
  box-shadow: 0 10px 28px rgba(31, 45, 38, 0.08);
  overflow-x: auto;
  overflow-y: visible;
  white-space: nowrap;
}

.rte-floating-tooltip {
  position: fixed;
  z-index: 1600;
  max-width: 180px;
  padding: 6px 9px;
  border-radius: 8px;
  background: rgba(31, 45, 38, 0.96);
  color: #fff;
  font-size: 12px;
  line-height: 1.35;
  white-space: nowrap;
  pointer-events: none;
  box-shadow: 0 12px 24px rgba(31, 45, 38, 0.18);
  transform: translate(-50%, 0);
}
</style>
