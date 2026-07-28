<script setup lang="ts">
import { ListOrdered } from "lucide-vue-next";
import ToolbarButton from "../toolbar/ToolbarButton.vue";
import type { RichEditorToolbarPalette } from "../../types";

interface ListStyleToolProps {
  active?: boolean | undefined;
}

withDefaults(defineProps<ListStyleToolProps>(), {
  active: false,
});

const emit = defineEmits<{
  "toggle-palette": [palette: RichEditorToolbarPalette];
}>();
</script>

<template>
  <ToolbarButton label="序列列表" :active="active" @press="emit('toggle-palette', 'list')">
    <ListOrdered />
  </ToolbarButton>
</template>
