<script setup lang="ts">
import { computed, ref } from "vue";
import { SlidersHorizontal, ScanText } from "lucide-vue-next";

import ArticleComposerPanel from "./ArticleComposerPanel.vue";
import WriterEditorCard from "./WriterEditorCard.vue";
import WriterMetaCard from "./WriterMetaCard.vue";
import WriterNextStepCard from "./WriterNextStepCard.vue";
import WriterPreviewModals from "./WriterPreviewModals.vue";
import WriterResultWorkbench from "./WriterResultWorkbench.vue";
import WriterScoreCard from "./WriterScoreCard.vue";
import WriterStreamActions from "./WriterStreamActions.vue";
import { useNewArticlePageRuntime } from "../engine/runtime/useNewArticlePageRuntime";
import type { StreamEditorMetrics } from "../engine/runtime/usePreviewScrollRuntime";
import { useWriterWorkbenchHost } from "../engine/runtime/writerWorkbenchHost";
import { AppAlert, AppButton, AppDrawer, AppInput } from "@/shared/ui";

interface WriterWorkbenchRouteViewProps {
  showComposerFallback?: boolean | undefined;
  hideStreamSteps?: boolean | undefined;
  fallbackMessage?: string | undefined;
}

const host = useWriterWorkbenchHost();

const props = withDefaults(defineProps<WriterWorkbenchRouteViewProps>(), {
  showComposerFallback: true,
  hideStreamSteps: false,
  fallbackMessage: "文章加载失败，请返回草稿列表后重试。",
});

const {
  readDraft,
  loading,
  showStream,
  writerStreamActionsProps,
  writerStreamActionsEvents,
  workbenchViewMode,
  previewOnlyWorkbench,
  writerMetaCardProps,
  writerMetaCardEvents,
  writerScoreCardProps,
  writerScoreCardEvents,
  streamEditorRef,
  stream,
  writerEditorCardProps,
  handleStreamEditorScroll,
  writerResultWorkbenchProps,
  writerResultWorkbenchEvents,
  writerPreviewModalsProps,
  writerPreviewModalsEvents,
  planImageFileInput,
  selectPlanImageReplacementFile,
  previewImageFileInput,
  uploadLocalPreviewImage,
  publishingFromStream,
  goToPublishFromStream,
  articleComposerPanelProps,
  articleComposerPanelEvents,
} = useNewArticlePageRuntime();

const detailsOpen = ref(false);
const scoreOpen = ref(false);
defineExpose({ readDraft });

const writerMetaCardDisplayProps = computed(() => {
  if (!props.hideStreamSteps) return writerMetaCardProps.value;
  return {
    ...writerMetaCardProps.value,
    showStreamSteps: false,
    stages: [],
  };
});

function isStreamEditorMetrics(value: unknown): value is StreamEditorMetrics {
  return (
    Boolean(value && typeof value === "object") &&
    Number.isFinite(Number((value as { top?: unknown }).top)) &&
    Number.isFinite(Number((value as { maxScrollTop?: unknown }).maxScrollTop))
  );
}

function handleStreamEditorScrollEvent(metrics: unknown) {
  handleStreamEditorScroll(isStreamEditorMetrics(metrics) ? metrics : null);
}
</script>

<template>
  <div class="article-page-vue" :aria-busy="loading">
    <template v-if="showStream">
        <WriterStreamActions v-if="!host" v-bind="writerStreamActionsProps" v-on="writerStreamActionsEvents" />

        <div class="writer-document-toolbar">
          <div class="writer-document-title">
            <AppInput v-if="host" :value="writerMetaCardProps.title" :readonly="host.readOnly.value"
              aria-label="作品标题" placeholder="作品标题"
              @update:value="writerMetaCardEvents['title-change'](String($event))" />
            <strong v-else>{{ writerMetaCardProps.title || '正在生成标题' }}</strong>
            <span class="writer-document-word-count">{{ writerMetaCardProps.wordCount }} 字</span>
            <slot name="status" />
          </div>
          <div class="writer-document-actions">
            <AppButton :icon="SlidersHorizontal" @click="detailsOpen = true">创作条件</AppButton>
            <AppButton :icon="ScanText" @click="scoreOpen = true">
              AI 味评分<span v-if="writerScoreCardProps.hasScore"> · {{ writerScoreCardProps.compositeScore }}</span>
            </AppButton>
            <slot name="actions" />
          </div>
        </div>

        <AppDrawer v-model:open="detailsOpen" title="创作条件" class="sm:max-w-none" width="min(560px, 100vw)">
          <div class="writer-details-content">
            <slot name="conditions" />
            <WriterMetaCard v-if="!host" :show-title="false" v-bind="writerMetaCardDisplayProps" v-on="writerMetaCardEvents" />
          </div>
          <template v-if="host" #footer>
            <AppButton :disabled="host.readOnly.value || host.saving.value"
              @click="detailsOpen = false; host.back()">修改创作条件</AppButton>
          </template>
        </AppDrawer>
        <AppDrawer v-model:open="scoreOpen" title="AI 味评分" class="sm:max-w-none" width="min(520px, 100vw)">
          <div class="writer-details-content">
            <WriterScoreCard v-bind="writerScoreCardProps" v-on="writerScoreCardEvents" />
          </div>
        </AppDrawer>

        <div
          class="writer-workbench-grid stream-live-layout"
          :class="{ 'is-preview-primary': workbenchViewMode === 'preview', 'is-preview-only': previewOnlyWorkbench }"
        >
          <WriterEditorCard
            v-if="!previewOnlyWorkbench"
            ref="streamEditorRef"
            v-model="stream.markdown"
            v-bind="writerEditorCardProps"
            @scroll="handleStreamEditorScrollEvent"
          />

          <WriterResultWorkbench v-bind="writerResultWorkbenchProps" v-on="writerResultWorkbenchEvents" />

          <WriterPreviewModals v-bind="writerPreviewModalsProps" v-on="writerPreviewModalsEvents" />

          <input
            ref="planImageFileInput"
            class="hidden-file-input"
            type="file"
            accept="image/*"
            @change="selectPlanImageReplacementFile"
          />
          <input
            ref="previewImageFileInput"
            class="hidden-file-input"
            type="file"
            accept="image/*"
            @change="uploadLocalPreviewImage"
          />
        </div>

        <WriterNextStepCard v-if="stream.articleId && !host" :loading="publishingFromStream" @publish="goToPublishFromStream" />
    </template>

    <ArticleComposerPanel
      v-else-if="showComposerFallback && !host"
      v-bind="articleComposerPanelProps"
      v-on="articleComposerPanelEvents"
    />

    <AppAlert v-else-if="!loading" type="warning" show-icon :message="fallbackMessage" />
  </div>
</template>

<style scoped src="../styles/NewArticlePage.css"></style>
