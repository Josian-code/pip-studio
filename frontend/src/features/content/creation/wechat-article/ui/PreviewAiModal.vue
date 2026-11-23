<script setup lang="ts">
import { computed } from "vue";
import { RouterLink } from "vue-router";

import { AppModal } from "@/shared/ui";
import { useWriterWorkbenchHost } from "../engine/runtime/writerWorkbenchHost";

const host = useWriterWorkbenchHost();

interface PreviewAiModalProps {
  open?: boolean | undefined;
  title?: string | undefined;
  loading?: boolean | undefined;
  instruction?: string | undefined;
  selectedText?: string | undefined;
}

const props = withDefaults(defineProps<PreviewAiModalProps>(), {
  open: false,
  title: "AI 工具",
  loading: false,
  instruction: "",
  selectedText: "",
});

const emit = defineEmits<{
  run: [];
  "update:instruction": [value: string];
  "update:open": [value: boolean];
}>();

const openModel = computed({
  get: () => props.open,
  set: (value) => emit("update:open", value),
});

const instructionModel = computed({
  get: () => props.instruction,
  set: (value) => emit("update:instruction", value),
});

const selectionPreview = computed(() => {
  if (!props.selectedText) return "";
  return `${props.selectedText.slice(0, 180)}${props.selectedText.length > 180 ? "…" : ""}`;
});
</script>

<template>
  <AppModal
    v-model:open="openModel"
    :title="title"
    :ok-text="host ? '生成修改稿' : '写回当前组件'"
    cancel-text="取消"
    :confirm-loading="loading"
    @ok="emit('run')"
  >
    <div class="preview-ai-dialog">
      <label>
        <span>AI 提示词</span>
        <textarea v-model="instructionModel" rows="5"></textarea>
      </label>
      <div v-if="selectedText" class="preview-ai-selection">
        {{ selectionPreview }}
      </div>
      <p v-if="host">使用你配置的文本模型，生成后可审阅并采用。
        <RouterLink to="/settings?section=models&modelType=llm">配置文本模型</RouterLink>
      </p>
    </div>
  </AppModal>
</template>

<style scoped src="../styles/PreviewAiModal.css"></style>
