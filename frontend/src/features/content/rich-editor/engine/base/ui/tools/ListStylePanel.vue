<script setup lang="ts">
import type { RichEditorListStyleOption } from "../../types";
import { optionString } from "../../types";

interface ListStylePanelProps {
  options?: RichEditorListStyleOption[] | undefined;
}

withDefaults(defineProps<ListStylePanelProps>(), {
  options: () => [],
});

const emit = defineEmits<{
  pick: [value: unknown];
}>();
</script>

<template>
  <div class="rte-list-menu">
    <button
      v-for="item in options"
      :key="optionString(item.value)"
      type="button"
      class="rte-list-option"
      @mousedown.prevent
      @click="emit('pick', item.value)"
    >
      <span class="rte-list-marker">{{ item.marker }}</span>
      <span>{{ item.label }}</span>
    </button>
  </div>
</template>

<style scoped>
.rte-list-menu {
  display: flex;
  flex: 0 0 auto;
  align-items: center;
  gap: 7px;
}

.rte-list-option {
  height: 30px;
  display: inline-flex;
  align-items: center;
  gap: 7px;
  padding: 0 10px 0 8px;
  border: 1px solid rgba(31, 45, 38, 0.12);
  border-radius: 8px;
  background: #fff;
  color: #20332b;
  font-size: 12px;
  cursor: pointer;
}

.rte-list-option:hover {
  border-color: rgba(94, 92, 230, 0.42);
  background: #f5f5ff;
  color: #4d4de8;
}

.rte-list-marker {
  width: 18px;
  color: #1f2d26;
  font-weight: 800;
  font-variant-numeric: tabular-nums;
  text-align: center;
}
</style>
