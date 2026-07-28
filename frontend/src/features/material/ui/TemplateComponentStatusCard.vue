<script setup lang="ts">
import { AppButton, AppCard } from "@/shared/ui";
import type { TemplateAssetRegistry, TemplateComponentStatusState } from "../types";

interface TemplateComponentStatusCardProps {
  assetRegistry?: TemplateAssetRegistry | undefined;
  isAdmin?: boolean | undefined;
  state: TemplateComponentStatusState;
}

withDefaults(defineProps<TemplateComponentStatusCardProps>(), {
  assetRegistry: () => ({}),
  isAdmin: false,
});

const emit = defineEmits<{
  "rebuild-assets": [];
}>();
</script>

<template>
  <AppCard class="page-panel" :bordered="false" title="组件状态">
    <div class="template-summary">
      <article>
        <strong>样式包</strong>
        <p>{{ assetRegistry.stylePackCount || 0 }} 个 style pack</p>
      </article>
      <article>
        <strong>组件</strong>
        <p>{{ assetRegistry.componentCount || 0 }} 个可复用组件</p>
      </article>
    </div>
    <div v-if="isAdmin" class="template-actions">
      <AppButton :loading="state.rebuilding" @click="emit('rebuild-assets')">批量重建</AppButton>
    </div>
  </AppCard>
</template>

<style scoped src="../styles/TemplateComponentStatusCard.css"></style>
