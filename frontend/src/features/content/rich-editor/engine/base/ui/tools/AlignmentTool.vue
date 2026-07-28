<script setup lang="ts">
import { AlignCenter, AlignLeft, AlignRight } from "lucide-vue-next";
import ToolbarButton from "../toolbar/ToolbarButton.vue";
import type { RichEditorToolbarCommand } from "../../types";

const emit = defineEmits<{
  "run-command": [command: RichEditorToolbarCommand];
}>();
</script>

<template>
  <ToolbarButton label="左对齐" @press="emit('run-command', 'align-left')">
    <AlignLeft />
  </ToolbarButton>
  <ToolbarButton label="居中" @press="emit('run-command', 'align-center')">
    <AlignCenter />
  </ToolbarButton>
  <ToolbarButton label="右对齐" @press="emit('run-command', 'align-right')">
    <AlignRight />
  </ToolbarButton>
</template>
