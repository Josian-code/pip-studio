<script setup lang="ts">
import { SeparatorHorizontal } from "lucide-vue-next";
import ToolbarButton from "../toolbar/ToolbarButton.vue";
import type { RichEditorToolbarCommand } from "../../types";

const emit = defineEmits<{
  "run-command": [command: RichEditorToolbarCommand];
}>();
</script>

<template>
  <ToolbarButton label="分割线" @press="emit('run-command', 'divider')">
    <SeparatorHorizontal />
  </ToolbarButton>
</template>
