<script setup lang="ts">
interface PageSurfaceProps {
  compact?: boolean | undefined;
}

withDefaults(defineProps<PageSurfaceProps>(), {
  compact: false,
});
</script>

<template>
  <main class="page-surface" :class="{ 'is-compact': compact }">
    <slot></slot>
  </main>
</template>
