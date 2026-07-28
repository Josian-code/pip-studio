<script setup lang="ts">
interface ToolbarPanelProps {
  title?: string | undefined;
}

withDefaults(defineProps<ToolbarPanelProps>(), {
  title: "",
});

const emit = defineEmits<{
  "hold-focus": [];
}>();
</script>

<template>
  <div class="rte-toolbar-panel" @mousedown.capture="emit('hold-focus')">
    <strong v-if="title">{{ title }}</strong>
    <slot></slot>
  </div>
</template>

<style scoped>
.rte-toolbar-panel {
  display: flex;
  align-items: center;
  gap: 12px;
  width: 100%;
  padding: 11px 12px;
  border: 1px solid rgba(31, 45, 38, 0.1);
  border-radius: 12px;
  background: #fff;
  box-shadow: 0 16px 36px rgba(31, 45, 38, 0.12);
  overflow-x: auto;
  white-space: nowrap;
}

.rte-toolbar-panel strong {
  flex: 0 0 auto;
  color: #20332b;
  font-size: 13px;
}
</style>
