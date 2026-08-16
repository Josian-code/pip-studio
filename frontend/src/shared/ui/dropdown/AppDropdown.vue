<script setup lang="ts">
import AppPopover from "../popover/AppPopover.vue";

defineOptions({ name: "AppDropdown" });
</script>

<template>
  <AppPopover v-bind="$attrs" trigger="click">
    <slot />
    <template #content="slotProps">
      <slot name="overlay" />
      <slot name="content" v-bind="slotProps" />
    </template>
  </AppPopover>
</template>
