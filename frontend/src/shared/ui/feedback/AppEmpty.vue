<script setup lang="ts">
import EmptyState from "../primitives/EmptyState.vue";

defineOptions({ name: "AppEmpty" });

defineProps<{
  description?: string | undefined;
}>();
</script>

<template>
  <EmptyState title="暂无数据" :description="description || '暂无可展示内容。'">
    <slot />
  </EmptyState>
</template>
