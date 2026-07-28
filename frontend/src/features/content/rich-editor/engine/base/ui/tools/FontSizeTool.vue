<script setup lang="ts">
import ToolbarSelect from "../toolbar/ToolbarSelect.vue";
import type { RichEditorSelectOption } from "../../types";

interface FontSizeToolProps {
  value?: string | undefined;
  options?: RichEditorSelectOption[] | undefined;
}

withDefaults(defineProps<FontSizeToolProps>(), {
  value: "16px",
  options: () => [],
});

const emit = defineEmits<{
  "select-start": [];
  "select-end": [];
  change: [value: string];
}>();
</script>

<template>
  <ToolbarSelect
    label="字号"
    :value="value"
    :options="options"
    compact
    @select-start="emit('select-start')"
    @select-end="emit('select-end')"
    @change="emit('change', $event)"
  />
</template>
