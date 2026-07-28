<script setup lang="ts">
import { Image } from "lucide-vue-next";
import ToolbarButton from "../toolbar/ToolbarButton.vue";
import type { RichEditorToolbarCommand } from "../../types";

const emit = defineEmits<{
  "run-command": [command: RichEditorToolbarCommand];
}>();
</script>

<template>
  <ToolbarButton label="图片" @press="emit('run-command', 'image')">
    <Image />
  </ToolbarButton>
</template>
