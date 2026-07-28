<script setup lang="ts">
import { HelpCircle } from "lucide-vue-next";

import { AppTooltip } from "@/shared/ui";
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
  <WriterResultPanel title="组件库" subtitle="拖拽组件到预览区组装文章" variant="components">
    <template #actions>
      <AppTooltip v-if="active && hint" :title="hint" placement="left">
        <button type="button" class="template-asset-help-btn" aria-label="组件库说明">
          <HelpCircle />
        </button>
      </AppTooltip>
    </template>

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
