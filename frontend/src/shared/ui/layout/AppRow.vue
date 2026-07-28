<script setup lang="ts">
defineOptions({ name: "AppRow" });
</script>

<template>
  <div v-bind="$attrs" class="flex flex-wrap gap-4">
    <slot />
  </div>
</template>
