<script setup lang="ts">
import type { RichEditorQuotePreset } from "../../types";
import { checkedFromEvent, inputValueFromEvent, optionString } from "../../types";

interface QuoteStylePanelProps {
  presets?: RichEditorQuotePreset[] | undefined;
  accentEnabled?: boolean | undefined;
  customBgColor?: string | undefined;
  customAccentColor?: string | undefined;
}

withDefaults(defineProps<QuoteStylePanelProps>(), {
  presets: () => [],
  accentEnabled: false,
  customBgColor: "#f5f5ff",
  customAccentColor: "#5e5ce6",
});

const emit = defineEmits<{
  preset: [preset: RichEditorQuotePreset];
  background: [value: string];
  accent: [value: string];
  "accent-enabled": [enabled: boolean];
}>();

function toggleAccentEnabled(event: Event) {
  emit("accent-enabled", checkedFromEvent(event));
}

function pickBackground(event: Event) {
  emit("background", inputValueFromEvent(event));
}

function pickAccent(event: Event) {
  emit("accent", inputValueFromEvent(event));
}
</script>

<template>
  <span class="rte-panel-hint">先决定要不要显示左侧竖线，再选默认方案；不够的话再单独改颜色。</span>
  <label class="rte-inline-switch">
    <input :checked="accentEnabled" type="checkbox" @change="toggleAccentEnabled" />
    <span>显示左侧竖线</span>
  </label>
  <div class="rte-palette-group">
    <span>默认方案</span>
    <div class="rte-quote-swatch-grid">
      <button
        v-for="item in presets"
        :key="`${item.value}-${item.accent}`"
        type="button"
        class="rte-swatch is-quote"
        :style="{
          '--quote-bg': optionString(item.value),
          '--quote-accent': optionString(item.accent),
          '--quote-line-width': accentEnabled ? '5px' : '0px',
        }"
        :aria-label="`引用块样式：${item.label}`"
        @mousedown.prevent
        @click="emit('preset', item)"
      ></button>
    </div>
  </div>
  <label class="rte-custom-color">
    <span>自定义底色</span>
    <input :value="customBgColor" type="color" @input="pickBackground" />
  </label>
  <label class="rte-custom-color">
    <span>自定义强调色</span>
    <input :value="customAccentColor" type="color" @input="pickAccent" />
  </label>
</template>

<style scoped>
.rte-panel-hint,
.rte-palette-group > span,
.rte-custom-color {
  color: #63776d;
  font-size: 12px;
}

.rte-panel-hint,
.rte-inline-switch,
.rte-palette-group,
.rte-custom-color {
  flex: 0 0 auto;
}

.rte-inline-switch,
.rte-palette-group,
.rte-custom-color {
  display: inline-flex;
  align-items: center;
  gap: 8px;
}

.rte-inline-switch {
  color: #63776d;
  font-size: 12px;
}

.rte-inline-switch input {
  width: 14px;
  height: 14px;
  margin: 0;
}

.rte-quote-swatch-grid {
  display: grid;
  grid-template-columns: repeat(6, 20px);
  gap: 8px;
}

.rte-swatch {
  width: 20px;
  height: 20px;
  padding: 0;
  border: 1px solid rgba(31, 45, 38, 0.18);
  border-radius: 999px;
  cursor: pointer;
  box-shadow: inset 0 0 0 2px rgba(255, 255, 255, 0.58);
}

.rte-swatch:hover {
  transform: translateY(-1px);
  border-color: rgba(31, 45, 38, 0.45);
}

.rte-swatch.is-quote {
  width: 28px;
  border-radius: 6px;
  background: linear-gradient(
    90deg,
    var(--quote-accent) 0 var(--quote-line-width, 5px),
    var(--quote-bg) var(--quote-line-width, 5px) 100%
  );
}

.rte-custom-color input {
  width: 34px;
  height: 26px;
  padding: 0;
  border: 1px solid rgba(31, 45, 38, 0.12);
  border-radius: 7px;
  background: #fff;
}
</style>
