<script setup lang="ts">
defineOptions({ name: "AppCol" });
</script>

<template>
  <div v-bind="$attrs">
    <slot />
  </div>
</template>
