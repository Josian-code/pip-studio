<script setup lang="ts">
import { SeparatorHorizontal, BookOpen } from "lucide-vue-next";
import ToolbarButton from "../toolbar/ToolbarButton.vue";
import type { RichEditorToolbarCommand, RichEditorToolbarPalette } from "../../types";

interface QuoteToolProps {
  styleActive?: boolean | undefined;
}

withDefaults(defineProps<QuoteToolProps>(), {
  styleActive: false,
});

const emit = defineEmits<{
  "run-command": [command: RichEditorToolbarCommand];
  "toggle-palette": [palette: RichEditorToolbarPalette];
}>();
</script>

<template>
  <ToolbarButton label="引用块" @press="emit('run-command', 'quote')">
    <BookOpen />
  </ToolbarButton>
  <ToolbarButton label="引用块样式" :active="styleActive" @press="emit('toggle-palette', 'quote')">
    <SeparatorHorizontal />
  </ToolbarButton>
</template>
