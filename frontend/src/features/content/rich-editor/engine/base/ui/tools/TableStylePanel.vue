<script setup lang="ts">
import type { RichEditorTableColorPreset } from "../../types";
import { inputValueFromEvent, optionString } from "../../types";

interface TableStylePanelProps {
  presets?: RichEditorTableColorPreset[] | undefined;
  themeGradient?: string | undefined;
  customColor?: string | undefined;
}

withDefaults(defineProps<TableStylePanelProps>(), {
  presets: () => [],
  themeGradient: "",
  customColor: "#f3f8f4",
});

const emit = defineEmits<{
  pick: [value: unknown];
}>();

function pickInputColor(event: Event) {
  emit("pick", inputValueFromEvent(event));
}
</script>

<template>
  <span class="rte-panel-hint">点进某个单元格会改当前单元格；点整张表时默认改表头。</span>
  <div class="rte-swatch-grid">
    <button
      v-for="item in presets"
      :key="optionString(item.value)"
      type="button"
      class="rte-swatch"
      :style="item.theme ? { background: themeGradient } : { backgroundColor: optionString(item.value) }"
      :aria-label="`表格底色：${item.label}`"
      @mousedown.prevent
      @click="emit('pick', item.value)"
    ></button>
  </div>
  <label class="rte-custom-color">
    <span>自定义</span>
    <input :value="customColor" type="color" @input="pickInputColor" />
  </label>
</template>

<style scoped>
.rte-panel-hint {
  flex: 0 0 auto;
  color: #63776d;
  font-size: 12px;
}

.rte-swatch-grid {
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

.rte-custom-color {
  display: inline-flex;
  flex: 0 0 auto;
  align-items: center;
  gap: 8px;
  color: #63776d;
  font-size: 12px;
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
