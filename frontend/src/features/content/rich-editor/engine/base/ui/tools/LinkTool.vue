<script setup lang="ts">
import { Unlink, Link } from "lucide-vue-next";
import ToolbarButton from "../toolbar/ToolbarButton.vue";
import type { RichEditorToolbarCommand } from "../../types";

const emit = defineEmits<{
  "run-command": [command: RichEditorToolbarCommand];
}>();
</script>

<template>
  <ToolbarButton label="链接" @press="emit('run-command', 'link')">
    <Link />
  </ToolbarButton>
  <ToolbarButton label="取消链接" @press="emit('run-command', 'unlink')">
    <Unlink />
  </ToolbarButton>
</template>
