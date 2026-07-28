<script setup lang="ts">
import AppSelect from "@/shared/ui/select/AppSelect.vue";
import type { SelectOption } from "./types";

const props = defineProps<{
  modelValue?: string | number | undefined;
  options: SelectOption[];
  placeholder?: string | undefined;
  disabled?: boolean | undefined;
  class?: string | undefined;
}>();

const emit = defineEmits<{
  "update:modelValue": [value: string];
}>();

function handleUpdate(value: unknown) {
  emit("update:modelValue", String(value ?? ""));
}
</script>

<template>
  <AppSelect
    :value="modelValue"
    :options="options"
    :disabled="disabled"
    :placeholder="placeholder"
    :class="props.class"
    @update:value="handleUpdate"
  />
</template>
