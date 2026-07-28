<script setup lang="ts">
import AppInput from "@/shared/ui/input/AppInput.vue";

const props = withDefaults(
  defineProps<{
    modelValue?: string | number | undefined;
    placeholder?: string | undefined;
    type?: "text" | "password" | "email" | "number" | "search" | "url" | undefined;
    disabled?: boolean | undefined;
    class?: string | undefined;
  }>(),
  {
    type: "text",
  }
);

const emit = defineEmits<{
  "update:modelValue": [value: string];
}>();

function handleUpdate(value: string) {
  emit("update:modelValue", value);
}
</script>

<template>
  <AppInput
    :value="modelValue"
    :type="type"
    :placeholder="placeholder"
    :disabled="disabled"
    :class="props.class"
    @update:value="handleUpdate"
  />
</template>
