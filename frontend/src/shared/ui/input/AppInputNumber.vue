<script setup lang="ts">
import { computed, useAttrs } from "vue";
import { Input as ShadcnInput } from "@/shared/ui/shadcn/input";
import { cn } from "@/shared/lib/cn";

defineOptions({ name: "AppInputNumber", inheritAttrs: false });

const props = defineProps<{
  disabled?: boolean | undefined;
  max?: number | undefined;
  min?: number | undefined;
  placeholder?: string | undefined;
  precision?: number | undefined;
  size?: "small" | "middle" | "large" | undefined;
  step?: number | undefined;
  value?: number | null | undefined;
}>();

const emit = defineEmits<{
  "update:value": [value: number | null];
  change: [value: number | null];
}>();

const attrs = useAttrs();
const inputClass = computed(() =>
  cn(
    "app-input-number",
    props.size === "large" ? "h-11" : props.size === "small" ? "h-8" : "h-10",
    attrs.class as string
  )
);
const resolvedStep = computed(() => props.step ?? (props.precision === 0 ? 1 : undefined));

function numberValue(event: Event) {
  const raw = (event.target as HTMLInputElement).value;
  if (raw === "") return null;
  const value = Number(raw);
  if (!Number.isFinite(value)) return null;
  if (props.precision === undefined) return value;
  const multiple = 10 ** props.precision;
  return Math.round(value * multiple) / multiple;
}

function handleInput(event: Event) {
  emit("update:value", numberValue(event));
}

function handleChange(event: Event) {
  emit("change", numberValue(event));
}
</script>

<template>
  <ShadcnInput
    v-bind="{ ...$attrs, class: undefined }"
    type="number"
    :class="inputClass"
    :model-value="value ?? ''"
    :min="min"
    :max="max"
    :step="resolvedStep"
    :placeholder="placeholder"
    :disabled="disabled"
    @input="handleInput"
    @change="handleChange"
  />
</template>
