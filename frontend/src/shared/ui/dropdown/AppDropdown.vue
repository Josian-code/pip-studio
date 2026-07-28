<script setup lang="ts">
import AppPopover from "../popover/AppPopover.vue";

defineOptions({ name: "AppDropdown" });
</script>

<template>
  <AppPopover v-bind="$attrs" trigger="click">
    <slot />
    <template #content>
      <slot name="overlay" />
      <slot name="content" />
    </template>
  </AppPopover>
</template>
