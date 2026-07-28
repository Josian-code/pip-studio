<script setup lang="ts">
import { computed } from "vue";

import { AppModal } from "@/shared/ui";
import type { ColorPresetOption } from "../types/articleWriterViewTypes";

interface PreviewTableModalProps {
  open?: boolean | undefined;
  rows?: number | undefined;
  cols?: number | undefined;
  headerColor?: string | undefined;
  customHeaderColor?: string | undefined;
  headerPresets?: ColorPresetOption[] | undefined;
  themeGradient?: string | undefined;
}

const props = withDefaults(defineProps<PreviewTableModalProps>(), {
  open: false,
  rows: 3,
  cols: 3,
  headerColor: "",
  customHeaderColor: "#f5f7ff",
  headerPresets: () => [],
  themeGradient: "",
});

const emit = defineEmits<{
  insert: [];
  "update:cols": [value: number];
  "update:customHeaderColor": [value: string];
  "update:headerColor": [value: string];
  "update:open": [value: boolean];
  "update:rows": [value: number];
}>();

const openModel = computed({
  get: () => props.open,
  set: (value) => emit("update:open", value),
});

const rowsModel = computed({
  get: () => props.rows,
  set: (value) => emit("update:rows", Number(value)),
});

const colsModel = computed({
  get: () => props.cols,
  set: (value) => emit("update:cols", Number(value)),
});

function setHeaderColor(value: string) {
  emit("update:headerColor", value);
}

function handleCustomHeaderColorInput(event: Event) {
  const value = (event.target as HTMLInputElement | null)?.value || props.customHeaderColor;
  emit("update:customHeaderColor", value);
  emit("update:headerColor", value);
}

function setSize(rows: number, cols: number) {
  emit("update:rows", rows);
  emit("update:cols", cols);
}
</script>

<template>
  <AppModal v-model:open="openModel" title="插入表格" ok-text="插入" cancel-text="取消" @ok="emit('insert')">
    <div class="preview-editor-form-grid">
      <label>
        <span>行数</span>
        <input v-model.number="rowsModel" type="number" min="1" max="12" />
      </label>
      <label>
        <span>列数</span>
        <input v-model.number="colsModel" type="number" min="1" max="8" />
      </label>
    </div>
    <div class="table-header-color-panel">
      <span>初始表头颜色</span>
      <div class="table-header-color-row">
        <button
          v-for="item in headerPresets"
          :key="item.value"
          type="button"
          class="toolbar-swatch"
          :class="{ active: headerColor === item.value }"
          :style="item.theme ? { background: themeGradient } : { backgroundColor: item.value }"
          :aria-label="`初始表头颜色：${item.label}`"
          @click="setHeaderColor(item.value)"
        ></button>
        <input :value="customHeaderColor" type="color" @input="handleCustomHeaderColorInput" />
      </div>
    </div>
    <div class="table-preset-row">
      <button type="button" @click="setSize(2, 2)">2 x 2</button>
      <button type="button" @click="setSize(3, 3)">3 x 3</button>
      <button type="button" @click="setSize(4, 4)">4 x 4</button>
      <button type="button" @click="setSize(5, 3)">5 x 3</button>
    </div>
  </AppModal>
</template>

<style scoped src="../styles/PreviewTableModal.css"></style>
