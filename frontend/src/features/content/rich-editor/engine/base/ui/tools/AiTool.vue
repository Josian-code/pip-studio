<script setup lang="ts">
import { Edit3, Bot, Shrink } from "lucide-vue-next";
import ToolbarButton from "../toolbar/ToolbarButton.vue";
import type { RichEditorToolbarCommand } from "../../types";

const emit = defineEmits<{
  "run-command": [command: RichEditorToolbarCommand];
}>();
</script>

<template>
  <ToolbarButton label="AI 润色" @press="emit('run-command', 'ai-polish')">
    <Bot />
  </ToolbarButton>
  <ToolbarButton label="段落扩写" @press="emit('run-command', 'ai-expand')">
    <Edit3 />
  </ToolbarButton>
  <ToolbarButton label="缩写" @press="emit('run-command', 'ai-shorten')">
    <Shrink />
  </ToolbarButton>
</template>
