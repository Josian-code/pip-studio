<script setup lang="ts">
import { computed } from "vue";
import type { HTMLAttributes } from "vue";
import { cn } from "@/shared/lib/cn";

const props = defineProps<{
  class?: HTMLAttributes["class"];
  defaultValue?: string | number;
  modelValue?: string | number;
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
  <textarea
    v-model="modelValue"
    :class="
      cn(
        'flex min-h-[72px] w-full rounded-studioSm border border-studio-line bg-white px-3 py-2 text-[14px] leading-5 text-studio-text shadow-sm placeholder:text-studio-faint focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring/20 disabled:cursor-not-allowed disabled:bg-studio-muted disabled:text-studio-faint disabled:opacity-60',
        props.class
      )
    "
  />
</template>
