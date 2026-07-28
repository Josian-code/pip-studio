<script setup lang="ts">
import { Bold, Code, Italic, Strikethrough, Underline } from "lucide-vue-next";
import ToolbarButton from "../toolbar/ToolbarButton.vue";
import type { RichEditorToolbarCommand } from "../../types";

const emit = defineEmits<{
  "run-command": [command: RichEditorToolbarCommand];
}>();
</script>

<template>
  <ToolbarButton label="加粗" @press="emit('run-command', 'bold')">
    <Bold />
  </ToolbarButton>
  <ToolbarButton label="斜体" @press="emit('run-command', 'italic')">
    <Italic />
  </ToolbarButton>
  <ToolbarButton label="下划线" @press="emit('run-command', 'underline')">
    <Underline />
  </ToolbarButton>
  <ToolbarButton label="删除线" @press="emit('run-command', 'strike')">
    <Strikethrough />
  </ToolbarButton>
  <ToolbarButton label="行内代码" @press="emit('run-command', 'code')">
    <Code />
  </ToolbarButton>
</template>
