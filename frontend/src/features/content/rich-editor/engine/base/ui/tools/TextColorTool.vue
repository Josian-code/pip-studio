<script setup lang="ts">
import { Type } from "lucide-vue-next";
import ToolbarButton from "../toolbar/ToolbarButton.vue";
import type { RichEditorToolbarPalette } from "../../types";

interface TextColorToolProps {
  active?: boolean | undefined;
}

withDefaults(defineProps<TextColorToolProps>(), {
  active: false,
});

const emit = defineEmits<{
  "toggle-palette": [palette: RichEditorToolbarPalette];
}>();
</script>

<template>
  <ToolbarButton label="文字颜色" :active="active" @press="emit('toggle-palette', 'text')">
    <Type />
  </ToolbarButton>
</template>
