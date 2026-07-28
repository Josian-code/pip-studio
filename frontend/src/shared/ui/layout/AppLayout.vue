<script setup lang="ts">
defineOptions({ name: "AppLayout" });
</script>

<template>
  <div v-bind="$attrs">
    <slot />
  </div>
</template>
