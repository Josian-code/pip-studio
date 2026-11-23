<script setup lang="ts">
import { computed } from "vue";

import { AppCard, AppForm, AppFormItem, AppInput, AppSelect } from "@/shared/ui";
import { useWriterWorkbenchHost } from "../engine/runtime/writerWorkbenchHost";
import type { WriterMetaCardProps } from "../types/articleWriterViewTypes";

const host = useWriterWorkbenchHost();

const props = withDefaults(defineProps<Partial<WriterMetaCardProps> & { showTitle?: boolean }>(), {
  showTitle: true,
  showStreamSteps: false,
  stages: () => [],
  stepClass: () => "",
  title: "",
  writingModeLabel: "",
  isManualDraft: false,
  wordCountLabel: "",
  wordCount: 0,
  selectedTemplateCategory: "全部分类",
  templateCategoryOptions: () => [],
  templateValue: "",
  templateOptions: () => [],
});

const emit = defineEmits<{
  "title-change": [value: string];
  "template-category-change": [value: unknown];
  "template-change": [value: unknown];
}>();

const displayTitle = computed(() => props.title || "正在生成标题");
const templateSelectOptions = computed(() =>
  props.templateOptions.map((item) => ({
    label: item.label,
    value: item.value,
  }))
);
</script>

<template>
  <AppCard class="page-panel writer-meta-card" :bordered="false">
    <template #title>{{ showTitle ? "当前写作信息" : "排版设置" }}</template>

    <div class="writer-editor-header">
      <div v-if="showTitle" class="writer-title-block">
        <span class="writer-title-eyebrow">当前草稿标题</span>
        <AppInput v-if="host" :value="title" :readonly="host.readOnly.value"
          aria-label="作品标题" placeholder="作品标题" @update:value="emit('title-change', String($event))" />
        <h2 v-else class="writer-title-main" :title="displayTitle">{{ displayTitle }}</h2>
      </div>
      <div v-if="showTitle" class="writer-meta-divider" aria-hidden="true"></div>

      <div class="writer-config-block">
        <div v-if="showTitle" class="writer-meta-compact-row" :class="{ 'is-manual': isManualDraft }">
          <div class="writer-info-tile">
            <span class="writer-info-label">写法</span>
            <strong class="writer-info-pill">{{ writingModeLabel }}</strong>
          </div>
          <div v-if="!isManualDraft" class="writer-info-tile">
            <span class="writer-info-label">目标字数</span>
            <strong class="writer-info-pill">{{ wordCountLabel }}</strong>
          </div>
          <div class="writer-info-tile">
            <span class="writer-info-label">实际字数</span>
            <strong class="writer-info-pill">{{ wordCount }} 字</strong>
          </div>
        </div>

        <div class="writer-template-panel">
          <AppForm layout="vertical">
            <div class="writer-template-row">
              <AppFormItem label="模板分类">
                <AppSelect
                  :value="selectedTemplateCategory"
                  size="large"
                  :options="templateCategoryOptions"
                  @change="emit('template-category-change', $event)"
                />
              </AppFormItem>
              <AppFormItem label="公众号模板">
                <AppSelect
                  :value="templateValue"
                  size="large"
                  :options="templateSelectOptions"
                  @change="emit('template-change', $event)"
                />
              </AppFormItem>
            </div>
          </AppForm>
        </div>
      </div>
    </div>
  </AppCard>
</template>

<style scoped src="../styles/WriterMetaCard.css"></style>
