<script setup lang="ts">
import { computed } from "vue";

const props = withDefaults(
  defineProps<{
    rows?: number | undefined;
  }>(),
  {
    rows: 3,
  }
);

const rowIndexes = computed(() => Array.from({ length: props.rows }, (_, index) => index));
</script>

<template>
  <div class="space-y-3" aria-busy="true" aria-live="polite">
    <div v-for="index in rowIndexes" :key="index" class="h-4 animate-pulse rounded-studioXs bg-studio-muted" />
  </div>
</template>
