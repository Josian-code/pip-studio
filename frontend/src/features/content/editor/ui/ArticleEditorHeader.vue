<script setup lang="ts">
import { h } from "vue";
import { ArrowLeft, RefreshCw, Save, Send } from "lucide-vue-next";

import { AppButton } from "@/shared/ui";

type ArticleEditorMeta = {
  title?: string | undefined;
  summary?: string | undefined;
};

interface ArticleEditorHeaderProps {
  meta: ArticleEditorMeta;
  statusText?: string | undefined;
  isHtmlMode?: boolean | undefined;
  templateName?: string | undefined;
  hasUnsavedChanges?: boolean | undefined;
  saving?: boolean | undefined;
}

withDefaults(defineProps<ArticleEditorHeaderProps>(), {
  statusText: "",
  isHtmlMode: false,
  templateName: "",
  hasUnsavedChanges: false,
  saving: false,
});

const emit = defineEmits<{
  back: [];
  refresh: [];
  save: [];
  publish: [];
  "update-meta-field": [field: "summary" | "title", value: string];
}>();

function handleMetaInput(field: "title" | "summary", event: Event) {
  const target = event.target as HTMLInputElement | HTMLTextAreaElement | null;
  emit("update-meta-field", field, target?.value ?? "");
}
</script>

<template>
  <section class="article-editor-header">
    <div class="article-editor-title-form">
      <input
        :value="meta.title"
        class="article-editor-title-input"
        type="text"
        placeholder="文章标题"
        @input="handleMetaInput('title', $event)"
      />
      <textarea
        :value="meta.summary"
        class="article-editor-summary-input"
        rows="2"
        placeholder="摘要，可选"
        @input="handleMetaInput('summary', $event)"
      ></textarea>
      <div class="article-editor-tags">
        <span>{{ statusText }}</span>
        <span>{{ isHtmlMode ? "HTML 内容" : "Markdown 内容" }}</span>
        <span>{{ templateName }}</span>
        <span v-if="hasUnsavedChanges" class="is-dirty">未保存</span>
      </div>
    </div>

    <div class="article-editor-actions">
      <AppButton :icon="h(ArrowLeft)" @click="emit('back')">返回作品</AppButton>
      <AppButton :icon="h(RefreshCw)" :disabled="saving" @click="emit('refresh')">刷新</AppButton>
      <AppButton :icon="h(Save)" type="primary" :loading="saving" @click="emit('save')">保存</AppButton>
      <AppButton :icon="h(Send)" :loading="saving" @click="emit('publish')">发布确认</AppButton>
    </div>
  </section>
</template>
