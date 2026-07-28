<script setup lang="ts">
import { PaintBucket, Table } from "lucide-vue-next";
import ToolbarButton from "../toolbar/ToolbarButton.vue";
import type { RichEditorToolbarCommand, RichEditorToolbarPalette } from "../../types";

interface TableToolProps {
  styleActive?: boolean | undefined;
}

withDefaults(defineProps<TableToolProps>(), {
  styleActive: false,
});

const emit = defineEmits<{
  "run-command": [command: RichEditorToolbarCommand];
  "toggle-palette": [palette: RichEditorToolbarPalette];
}>();
</script>

<template>
  <ToolbarButton label="表格" @press="emit('run-command', 'table')">
    <Table />
  </ToolbarButton>
  <ToolbarButton label="表格底色" :active="styleActive" @press="emit('toggle-palette', 'table')">
    <PaintBucket />
  </ToolbarButton>
</template>
