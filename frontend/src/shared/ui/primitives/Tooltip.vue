<script setup lang="ts">
import AppTooltip from "@/shared/ui/tooltip/AppTooltip.vue";

defineProps<{
  content: string;
}>();
</script>

<template>
  <AppTooltip :title="content">
    <slot />
  </AppTooltip>
</template>
