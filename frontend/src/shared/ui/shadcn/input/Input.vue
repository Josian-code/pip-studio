<script setup lang="ts">
import { computed } from "vue";
import type { HTMLAttributes } from "vue";
import { cn } from "@/shared/lib/cn";

const props = defineProps<{
  defaultValue?: string | number;
  modelValue?: string | number;
  class?: HTMLAttributes["class"];
}>();

const emits = defineEmits<{
  (e: "update:modelValue", payload: string | number): void;
}>();

const modelValue = computed({
  get: () => props.modelValue ?? props.defaultValue ?? "",
  set: (value) => emits("update:modelValue", value),
});
</script>

<template>
  <input
    v-model="modelValue"
    :class="
      cn(
        'flex h-10 w-full rounded-studioSm border border-studio-line bg-white px-3 py-1 text-[14px] leading-5 text-studio-text shadow-sm transition-colors file:border-0 file:bg-transparent file:text-[14px] file:font-medium placeholder:text-studio-faint focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring/20 disabled:cursor-not-allowed disabled:bg-studio-muted disabled:text-studio-faint disabled:opacity-60',
        props.class
      )
    "
  />
</template>
