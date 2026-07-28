<script setup lang="ts">
defineOptions({ name: "AppLayoutHeader" });
</script>

<template>
  <header v-bind="$attrs">
    <slot />
  </header>
</template>
