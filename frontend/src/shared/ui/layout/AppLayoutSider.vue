<script setup lang="ts">
defineOptions({ name: "AppLayoutSider" });
</script>

<template>
  <aside v-bind="$attrs">
    <slot />
  </aside>
</template>
