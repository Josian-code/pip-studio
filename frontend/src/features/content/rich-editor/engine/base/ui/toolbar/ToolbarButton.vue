<script setup lang="ts">
interface ToolbarButtonProps {
  label: string;
  active?: boolean | undefined;
  disabled?: boolean | undefined;
}

withDefaults(defineProps<ToolbarButtonProps>(), {
  active: false,
  disabled: false,
});

const emit = defineEmits<{
  press: [];
}>();
</script>

<template>
  <button
    type="button"
    class="rte-toolbar-button"
    :class="{ active }"
    :data-toolbar-tooltip="label"
    :aria-label="label"
    :disabled="disabled"
    @mousedown.prevent
    @click="emit('press')"
  >
    <slot></slot>
  </button>
</template>

<style scoped>
.rte-toolbar-button {
  position: relative;
  width: 34px;
  height: 32px;
  display: inline-flex;
  flex: 0 0 auto;
  align-items: center;
  justify-content: center;
  padding: 0;
  border: 1px solid rgba(31, 45, 38, 0.12);
  border-radius: 8px;
  background: #fff;
  color: #20332b;
  box-sizing: border-box;
  cursor: pointer;
}

.rte-toolbar-button:hover,
.rte-toolbar-button.active {
  border-color: rgba(94, 92, 230, 0.42);
  color: #4d4de8;
  background: #f5f5ff;
}

.rte-toolbar-button :deep(svg) {
  width: 17px;
  height: 17px;
  stroke-width: 1.6;
}

.rte-toolbar-button:disabled {
  cursor: not-allowed;
  opacity: 0.45;
}
</style>
