<script setup lang="ts">
defineOptions({ name: "AppFormItem", inheritAttrs: false });

defineProps<{
  label?: string | undefined;
}>();
</script>

<template>
  <div v-bind="$attrs" class="grid gap-2 text-sm font-medium text-studio-text">
    <span v-if="$slots['label'] || label" class="app-form-item-label">
      <slot name="label">{{ label }}</slot>
    </span>
    <slot />
  </div>
</template>
