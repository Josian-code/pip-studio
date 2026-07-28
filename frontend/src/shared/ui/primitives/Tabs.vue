<script setup lang="ts">
import { computed } from "vue";
import AppButton from "@/shared/ui/button/AppButton.vue";
import { cn } from "@/shared/lib/cn";
import type { TabOption } from "./types";

const props = defineProps<{
  modelValue: string;
  tabs: TabOption[];
  class?: string | undefined;
}>();

const emit = defineEmits<{
  "update:modelValue": [value: string];
}>();

const rootClass = computed(() =>
  cn("inline-flex rounded-studioPill border border-studio-line bg-studio-muted p-1", props.class)
);
</script>

<template>
  <div :class="rootClass" role="tablist">
    <AppButton
      v-for="tab in tabs"
      :key="tab.value"
      type="text"
      size="small"
      role="tab"
      :aria-selected="modelValue === tab.value"
      :disabled="tab.disabled"
      :class="
        cn(
          'h-8 rounded-studioPill px-3 text-sm font-medium text-studio-secondary transition',
          modelValue === tab.value && 'bg-white text-studio-text shadow-studioSoft',
          tab.disabled && 'cursor-not-allowed opacity-50'
        )
      "
      @click="!tab.disabled && emit('update:modelValue', tab.value)"
    >
      {{ tab.label }}
    </AppButton>
  </div>
</template>
