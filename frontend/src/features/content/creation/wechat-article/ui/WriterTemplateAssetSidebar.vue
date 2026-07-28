<script setup lang="ts">
import { computed } from "vue";

import { TemplateAssetPackView, type TemplateAssetPack } from "@/features/material/assets";
import { AppSkeleton } from "@/shared/ui";
import type { TemplateComponentLike } from "../types/templateComponentTypes";
import { normalizeTemplateComponentForRuntime } from "../lib/templateComponentRuntime";

interface WriterTemplateAssetSidebarProps {
  active?: boolean | undefined;
  pack?: TemplateAssetPack | null | undefined;
  loading?: boolean | undefined;
  error?: string | undefined;
}

const props = withDefaults(defineProps<WriterTemplateAssetSidebarProps>(), {
  active: false,
  pack: null,
  loading: false,
  error: "",
});

const emit = defineEmits<{
  "drag-component": [component: TemplateComponentLike];
  "drag-end": [];
  "insert-component": [component: TemplateComponentLike];
}>();

const emptyMessage = computed(() =>
  props.active ? props.error || "当前模板组件包还没准备好，稍后再试。" : "当前模板暂无可拖拽组件。"
);

function emitInsertComponent(component: TemplateComponentLike) {
  emit("insert-component", normalizeTemplateComponentForRuntime(component));
}

function emitDragComponent(component: TemplateComponentLike) {
  emit("drag-component", normalizeTemplateComponentForRuntime(component));
}
</script>

<template>
  <aside class="template-asset-sidebar">
    <TemplateAssetPackView
      v-if="active && pack"
      interactive
      insertable-only
      :pack="pack"
      empty-text="当前模板里没有适合直接拖入编辑区的 HTML 组件。"
      @insert-component="emitInsertComponent"
      @drag-component="emitDragComponent"
      @drag-end="emit('drag-end')"
    />
    <AppSkeleton v-else-if="active && loading" active :paragraph="{ rows: 6 }" />
    <div v-else class="template-asset-sidebar-empty">
      {{ emptyMessage }}
    </div>
  </aside>
</template>

<style scoped src="../styles/WriterTemplateAssetSidebar.css"></style>
