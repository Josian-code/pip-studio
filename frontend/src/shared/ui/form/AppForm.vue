<script setup lang="ts">
defineOptions({ name: "AppForm" });

const emit = defineEmits<{
  finish: [event: Event];
}>();

function handleSubmit(event: Event) {
  event.preventDefault();
  emit("finish", event);
}
</script>

<template>
  <form v-bind="$attrs" @submit="handleSubmit">
    <slot />
  </form>
</template>
