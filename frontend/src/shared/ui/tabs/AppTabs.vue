<script setup lang="ts">
defineOptions({ name: "AppTabs" });
</script>

<template>
  <div v-bind="$attrs">
    <slot />
  </div>
</template>
