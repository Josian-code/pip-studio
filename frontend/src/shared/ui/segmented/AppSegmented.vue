<script setup lang="ts">
import { computed } from "vue";

defineOptions({ name: "AppSegmented" });

interface SegmentedOption {
  label?: string | undefined;
  value?: unknown | undefined;
}

const props = defineProps<{
  options?: SegmentedOption[] | undefined;
  value?: unknown | undefined;
}>();

const emit = defineEmits<{
  "update:value": [value: unknown];
  change: [value: unknown];
}>();

const normalized = computed(() => props.options || []);

function choose(value: unknown) {
  emit("update:value", value);
  emit("change", value);
}
</script>

<template>
  <div v-bind="$attrs" class="inline-flex rounded-studioPill border border-studio-line bg-studio-muted p-1">
    <button
      v-for="option in normalized"
      :key="String(option.value)"
      type="button"
      :aria-pressed="value === option.value"
      class="h-8 rounded-studioPill px-3 text-sm font-medium text-studio-secondary transition"
      :class="value === option.value && 'bg-white text-studio-text shadow-studioSoft'"
      @click="choose(option.value)"
    >
      {{ option.label || option.value }}
    </button>
  </div>
</template>
