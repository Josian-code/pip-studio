<script setup lang="ts">
defineOptions({ name: "AppLayoutContent" });
</script>

<template>
  <main v-bind="$attrs">
    <slot />
  </main>
</template>
