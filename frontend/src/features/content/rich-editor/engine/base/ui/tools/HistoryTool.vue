<script setup lang="ts">
import { Redo2, Undo2 } from "lucide-vue-next";
import ToolbarButton from "../toolbar/ToolbarButton.vue";
import type { RichEditorToolbarCommand } from "../../types";

const emit = defineEmits<{
  "run-command": [command: RichEditorToolbarCommand];
}>();
</script>

<template>
  <ToolbarButton label="撤销" @press="emit('run-command', 'undo')">
    <Undo2 />
  </ToolbarButton>
  <ToolbarButton label="重做" @press="emit('run-command', 'redo')">
    <Redo2 />
  </ToolbarButton>
</template>
