<script setup lang="ts">
import type { RichEditorColorPreset } from "../../types";
import { inputValueFromEvent, optionString } from "../../types";

interface HighlightPanelProps {
  presets?: RichEditorColorPreset[] | undefined;
  customColor?: string | undefined;
}

withDefaults(defineProps<HighlightPanelProps>(), {
  presets: () => [],
  customColor: "#fff3bf",
});

const emit = defineEmits<{
  pick: [value: unknown];
}>();

function pickInputColor(event: Event) {
  emit("pick", inputValueFromEvent(event));
}
</script>

<template>
  <div class="rte-swatch-grid">
    <button
      v-for="item in presets"
      :key="optionString(item.value)"
      type="button"
      class="rte-swatch"
      :style="{ backgroundColor: optionString(item.value) }"
      :aria-label="`文字背景色：${item.label}`"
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
