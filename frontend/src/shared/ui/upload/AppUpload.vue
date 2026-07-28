<script setup lang="ts">
import { ref } from "vue";

defineOptions({ name: "AppUpload" });

const props = defineProps<{
  accept?: string | undefined;
  beforeUpload?: ((file: File) => unknown) | undefined;
  disabled?: boolean | undefined;
  multiple?: boolean | undefined;
  showUploadList?: boolean | undefined;
}>();

const inputRef = ref<HTMLInputElement | null>(null);

async function handleChange(event: Event) {
  const files = Array.from((event.target as HTMLInputElement).files || []);
  for (const file of files) {
    await props.beforeUpload?.(file);
  }
  if (inputRef.value) inputRef.value.value = "";
}
</script>

<template>
  <span class="inline-flex" @click="!disabled && inputRef?.click()">
    <input
      ref="inputRef"
      class="hidden"
      type="file"
      :accept="accept"
      :disabled="disabled"
      :multiple="multiple"
      @change="handleChange"
    />
    <slot />
  </span>
</template>
