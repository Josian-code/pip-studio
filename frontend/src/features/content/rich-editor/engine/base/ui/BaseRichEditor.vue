<script setup lang="ts">
import { nextTick, ref, watch } from "vue";

interface BaseRichEditorProps {
  modelValue?: string | undefined;
  editable?: boolean | undefined;
  placeholder?: string | undefined;
}

const props = withDefaults(defineProps<BaseRichEditorProps>(), {
  modelValue: "",
  editable: true,
  placeholder: "开始输入正文...",
});

const emit = defineEmits<{
  "update:modelValue": [value: string];
  focus: [event: FocusEvent];
  blur: [event: FocusEvent];
  "selection-change": [surface: HTMLDivElement | null];
}>();

const surfaceRef = ref<HTMLDivElement | null>(null);

function syncHtml(value: string) {
  const surface = surfaceRef.value;
  if (!surface || surface.innerHTML === String(value || "")) return;
  surface.innerHTML = String(value || "");
}

function emitHtml() {
  emit("update:modelValue", surfaceRef.value?.innerHTML || "");
}

function emitSelectionChange() {
  emit("selection-change", surfaceRef.value);
}

watch(
  () => props.modelValue,
  (value) => nextTick(() => syncHtml(value)),
  { immediate: true }
);
</script>

<template>
  <section class="base-rich-editor" :class="{ 'is-readonly': !editable }">
    <slot name="toolbar"></slot>
    <div
      ref="surfaceRef"
      class="base-rich-editor__surface"
      :contenteditable="editable ? 'true' : 'false'"
      :data-placeholder="placeholder"
      spellcheck="true"
      @input="emitHtml"
      @focus="emit('focus', $event)"
      @blur="emit('blur', $event)"
      @keyup="emitSelectionChange"
      @mouseup="emitSelectionChange"
    ></div>
  </section>
</template>

<style scoped>
.base-rich-editor {
  display: flex;
  flex-direction: column;
  gap: 10px;
  min-width: 0;
}

.base-rich-editor__surface {
  min-height: 320px;
  padding: 18px;
  border: 1px solid rgba(31, 45, 38, 0.12);
  border-radius: 12px;
  background: #fff;
  color: #1f2d26;
  font-size: 16px;
  line-height: 1.9;
  outline: none;
  overflow: auto;
}

.base-rich-editor__surface:focus {
  border-color: rgba(94, 92, 230, 0.42);
  box-shadow: 0 0 0 3px rgba(94, 92, 230, 0.1);
}

.base-rich-editor__surface:empty::before {
  content: attr(data-placeholder);
  color: rgba(31, 45, 38, 0.38);
  pointer-events: none;
}

.base-rich-editor.is-readonly .base-rich-editor__surface {
  background: #fbfbfd;
}
</style>
