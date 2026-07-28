<script setup lang="ts">
import { ref } from "vue";

defineOptions({ name: "AppUploadDragger" });

const props = defineProps<{
  accept?: string | undefined;
  beforeUpload?: ((file: File) => unknown) | undefined;
  disabled?: boolean | undefined;
  multiple?: boolean | undefined;
}>();

const inputRef = ref<HTMLInputElement | null>(null);

async function processFiles(fileList: FileList | null) {
  const files = Array.from(fileList || []);
  for (const file of files) {
    await props.beforeUpload?.(file);
  }
}

async function handleDrop(event: DragEvent) {
  event.preventDefault();
  if (props.disabled) return;
  await processFiles(event.dataTransfer?.files || null);
}

async function handleChange(event: Event) {
  await processFiles((event.target as HTMLInputElement).files);
  if (inputRef.value) inputRef.value.value = "";
}
</script>

<template>
  <div
    v-bind="$attrs"
    class="cursor-pointer rounded-studioXl border border-dashed border-studio-line bg-white p-5 text-center transition hover:border-studio-lineStrong"
    @click="!disabled && inputRef?.click()"
    @dragover.prevent
    @drop="handleDrop"
  >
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
  </div>
</template>
