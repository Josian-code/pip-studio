<script setup lang="ts">
import { inputValueFromEvent, optionString, type RichEditorSelectOption } from "../../types";

interface ToolbarSelectProps {
  label: string;
  value?: string | undefined;
  options?: Array<RichEditorSelectOption | string> | undefined;
  compact?: boolean | undefined;
}

withDefaults(defineProps<ToolbarSelectProps>(), {
  value: "",
  options: () => [],
  compact: false,
});

const emit = defineEmits<{
  "select-start": [];
  "select-end": [];
  change: [value: string];
}>();

function handleChange(event: Event) {
  emit("change", inputValueFromEvent(event));
}

function optionValue(item: RichEditorSelectOption | string): string {
  return typeof item === "string" ? item : optionString(item.value);
}

function optionLabel(item: RichEditorSelectOption | string): string {
  if (typeof item === "string") return item;
  return optionString(item.label ?? item.value);
}
</script>

<template>
  <select
    class="rte-toolbar-select"
    :class="{ 'is-compact': compact }"
    :value="value"
    :aria-label="label"
    :data-toolbar-tooltip="label"
    @mousedown.stop="emit('select-start')"
    @focus="emit('select-start')"
    @blur="emit('select-end')"
    @change="handleChange"
  >
    <option v-for="item in options" :key="optionValue(item)" :value="optionValue(item)">
      {{ optionLabel(item) }}
    </option>
  </select>
</template>

<style scoped>
.rte-toolbar-select {
  width: 116px;
  min-width: 116px;
  height: 32px;
  flex: 0 0 auto;
  padding: 0 28px 0 10px;
  border: 1px solid rgba(31, 45, 38, 0.12);
  border-radius: 8px;
  background: #fff;
  color: #20332b;
  box-sizing: border-box;
  font-size: 13px;
}

.rte-toolbar-select.is-compact {
  width: 86px;
  min-width: 86px;
}

.rte-toolbar-select:hover {
  border-color: rgba(94, 92, 230, 0.42);
  color: #4d4de8;
  background: #f5f5ff;
}
</style>
