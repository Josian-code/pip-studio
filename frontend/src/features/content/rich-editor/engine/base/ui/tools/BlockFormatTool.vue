<script setup lang="ts">
import ToolbarSelect from "../toolbar/ToolbarSelect.vue";
import type { RichEditorSelectOption } from "../../types";

interface BlockFormatToolProps {
  value?: string | undefined;
  options?: RichEditorSelectOption[] | undefined;
}

withDefaults(defineProps<BlockFormatToolProps>(), {
  value: "paragraph",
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
    label="段落格式"
    :value="value"
    :options="options"
    @select-start="emit('select-start')"
    @select-end="emit('select-end')"
    @change="emit('change', $event)"
  />
</template>
