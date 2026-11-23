<script setup lang="ts">
import WriterResultPanel from "./WriterResultPanel.vue";
import WriterTemplateAssetSidebar from "./WriterTemplateAssetSidebar.vue";
import type { TemplateAssetPack } from "@/features/material/assets";
import type { TemplateComponentLike } from "../types/templateComponentTypes";

interface WriterTemplateAssetPanelProps {
  active?: boolean | undefined;
  hint?: string | undefined;
  pack?: TemplateAssetPack | null | undefined;
  loading?: boolean | undefined;
  error?: string | undefined;
}

withDefaults(defineProps<WriterTemplateAssetPanelProps>(), {
  active: false,
  hint: "",
  pack: null,
  loading: false,
  error: "",
});

const emit = defineEmits<{
  "drag-component": [component: TemplateComponentLike];
  "drag-end": [];
  "insert-component": [component: TemplateComponentLike];
}>();
</script>

<template>
  <WriterResultPanel title="组件库" variant="components">

    <slot name="controls" />
    <WriterTemplateAssetSidebar
      :active="active"
      :pack="pack"
      :loading="loading"
      :error="error"
      @insert-component="emit('insert-component', $event)"
      @drag-component="emit('drag-component', $event)"
      @drag-end="emit('drag-end')"
    />
  </WriterResultPanel>
</template>

<style scoped src="../styles/WriterTemplateAssetPanel.css"></style>
