<script setup lang="ts">
import { computed, useAttrs } from "vue";
import { Input as ShadcnInput } from "@/shared/ui/shadcn/input";
import { cn } from "@/shared/lib/cn";

defineOptions({ name: "AppInput", inheritAttrs: false });

const props = withDefaults(
  defineProps<{
    disabled?: boolean | undefined;
    placeholder?: string | undefined;
    size?: "small" | "middle" | "large" | undefined;
    type?: string | undefined;
    value?: string | number | null | undefined;
  }>(),
  {
    type: "text",
  }
);

const emit = defineEmits<{
  "update:value": [value: string];
  change: [event: Event];
  input: [event: Event];
}>();

const attrs = useAttrs();
const inputClass = computed(() =>
  cn("app-input", props.size === "large" ? "h-11" : props.size === "small" ? "h-8" : "h-10", attrs.class as string)
);

function handleInput(event: Event) {
  emit("update:value", (event.target as HTMLInputElement).value);
  emit("input", event);
}
</script>

<template>
  <span class="inline-flex w-full items-center gap-2">
    <slot name="prefix"></slot>
    <ShadcnInput
      v-bind="{ ...$attrs, class: undefined }"
      :class="inputClass"
      :model-value="value ?? ''"
      :type="type"
      :placeholder="placeholder"
      :disabled="disabled"
      @input="handleInput"
      @change="emit('change', $event)"
    />
    <slot name="suffix"></slot>
  </span>
</template>

<style scoped>
.app-input:-webkit-autofill,
.app-input:-webkit-autofill:hover,
.app-input:-webkit-autofill:focus {
  box-shadow: 0 0 0 1000px #fff inset !important;
  -webkit-text-fill-color: var(--studio-ui-text, #1d1d1f) !important;
  caret-color: var(--studio-ui-text, #1d1d1f);
}
</style>
