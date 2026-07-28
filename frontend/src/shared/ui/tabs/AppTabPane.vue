<script setup lang="ts">
defineOptions({ name: "AppTabPane" });
</script>

<template>
  <section v-bind="$attrs">
    <slot />
  </section>
</template>
