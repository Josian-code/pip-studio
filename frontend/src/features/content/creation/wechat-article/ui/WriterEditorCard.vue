<script setup lang="ts">
import { computed, ref } from "vue";

import { RichEditor, createArticleRichEditorServices } from "@/features/content/rich-editor";
import { AppCard } from "@/shared/ui";
import type { RichEditorExpose, WriterEditorCardProps } from "../types/articleWriterViewTypes";

const props = withDefaults(defineProps<Partial<WriterEditorCardProps>>(), {
  title: "",
  editorKey: "",
  modelValue: "",
  articleId: null,
  contentFormat: "markdown",
  readOnly: false,
  streaming: false,
  streamingMask: false,
  templateThemeColors: () => ({}),
  placeholder: "开始继续编辑正文",
  qualityParagraphs: () => [],
  qualityOverlayEnabled: false,
});

const emit = defineEmits<{
  scroll: [metrics: unknown];
  "update:modelValue": [value: string];
}>();
const editorRef = ref<RichEditorExpose | null>(null);
const editorServices = computed(() => createArticleRichEditorServices(() => props.articleId));

function callEditor(method: keyof RichEditorExpose, args: unknown[]) {
  return editorRef.value?.[method]?.(...args);
}

defineExpose({
  get $el() {
    return editorRef.value?.$el || null;
  },
  focusLogicalBlock: (...args: unknown[]) => callEditor("focusLogicalBlock", args),
  getScrollMetrics: (...args: unknown[]) => callEditor("getScrollMetrics", args),
  insertTemplateAssetHtml: (...args: unknown[]) => callEditor("insertTemplateAssetHtml", args),
  setScrollRatio: (...args: unknown[]) => callEditor("setScrollRatio", args),
  setScrollTop: (...args: unknown[]) => callEditor("setScrollTop", args),
  scrollToBottom: (...args: unknown[]) => callEditor("scrollToBottom", args),
});
</script>

<template>
  <AppCard class="page-panel writer-editor-card" :bordered="false" :title="title">
    <div class="writer-editor-shell" :class="{ 'is-rich': !readOnly, 'is-streaming': streaming }">
      <RichEditor
        ref="editorRef"
        :key="editorKey"
        :model-value="modelValue"
        :article-id="articleId"
        :services="editorServices"
        :content-format="contentFormat"
        :read-only="readOnly"
        :streaming-mask="streamingMask"
        :template-theme-colors="templateThemeColors"
        :placeholder="placeholder"
        :quality-paragraphs="qualityParagraphs"
        :quality-overlay-enabled="qualityOverlayEnabled"
        @update:model-value="emit('update:modelValue', $event)"
        @scroll="emit('scroll', $event)"
      />
    </div>
  </AppCard>
</template>
