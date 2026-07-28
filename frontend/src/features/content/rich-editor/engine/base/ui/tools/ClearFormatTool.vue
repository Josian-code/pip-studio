<script setup lang="ts">
import { Eraser } from "lucide-vue-next";
import ToolbarButton from "../toolbar/ToolbarButton.vue";
import type { RichEditorToolbarCommand } from "../../types";

const emit = defineEmits<{
  "run-command": [command: RichEditorToolbarCommand];
}>();
</script>

<template>
  <ToolbarButton label="清除格式" @press="emit('run-command', 'clear')">
    <Eraser />
  </ToolbarButton>
</template>
