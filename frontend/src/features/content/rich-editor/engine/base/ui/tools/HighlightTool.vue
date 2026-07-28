<script setup lang="ts">
import { Highlighter } from "lucide-vue-next";
import ToolbarButton from "../toolbar/ToolbarButton.vue";
import type { RichEditorToolbarPalette } from "../../types";

interface HighlightToolProps {
  active?: boolean | undefined;
}

withDefaults(defineProps<HighlightToolProps>(), {
  active: false,
});

const emit = defineEmits<{
  "toggle-palette": [palette: RichEditorToolbarPalette];
}>();
</script>

<template>
  <ToolbarButton label="文字背景色" :active="active" @press="emit('toggle-palette', 'highlight')">
    <Highlighter />
  </ToolbarButton>
</template>
