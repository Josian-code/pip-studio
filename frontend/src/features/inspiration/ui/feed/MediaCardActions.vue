<script setup lang="ts">
import { ExternalLink, Sparkles } from "lucide-vue-next";
import { AppButton, AppTooltip } from "@/shared/ui";

const emit = defineEmits<{ original: []; create: [] }>();
</script>

<template>
  <div class="inspiration-media-card-actions" @click.stop @keydown.stop>
    <AppTooltip as-child title="查看原文" placement="bottom">
      <AppButton type="text" size="small" aria-label="查看原文" @click="emit('original')">
        <ExternalLink aria-hidden="true" />
      </AppButton>
    </AppTooltip>
    <AppTooltip as-child title="去创作" placement="bottom">
      <AppButton type="text" size="small" aria-label="去创作" @click="emit('create')">
        <Sparkles aria-hidden="true" />
      </AppButton>
    </AppTooltip>
  </div>
</template>

<style scoped>
.inspiration-media-card-actions :deep(button) {
  transition: transform 160ms ease, box-shadow 160ms ease;
}

.inspiration-media-card-actions :deep(button:is(:hover, :focus-visible)) {
  transform: translateY(-2px) scale(1.06);
  box-shadow: 0 3px 10px rgb(0 0 0 / 26%);
}

@media (prefers-reduced-motion: reduce) {
  .inspiration-media-card-actions :deep(button:is(:hover, :focus-visible)) {
    transition: none;
    transform: none;
  }
}
</style>
