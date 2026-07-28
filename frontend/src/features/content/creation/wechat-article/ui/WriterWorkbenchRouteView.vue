<script setup lang="ts">
import { computed } from "vue";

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
import { AppAlert } from "@/shared/ui";

interface WriterWorkbenchRouteViewProps {
  showComposerFallback?: boolean | undefined;
  hideStreamSteps?: boolean | undefined;
  fallbackMessage?: string | undefined;
}

const props = withDefaults(defineProps<WriterWorkbenchRouteViewProps>(), {
  showComposerFallback: true,
  hideStreamSteps: false,
  fallbackMessage: "文章加载失败，请返回草稿列表后重试。",
});

const {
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
        <WriterStreamActions v-bind="writerStreamActionsProps" v-on="writerStreamActionsEvents" />

        <div
          class="writer-workbench-grid stream-live-layout"
          :class="{ 'is-preview-primary': workbenchViewMode === 'preview', 'is-preview-only': previewOnlyWorkbench }"
        >
          <WriterMetaCard v-bind="writerMetaCardDisplayProps" v-on="writerMetaCardEvents" />

          <WriterScoreCard v-bind="writerScoreCardProps" v-on="writerScoreCardEvents" />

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

        <WriterNextStepCard v-if="stream.articleId" :loading="publishingFromStream" @publish="goToPublishFromStream" />
    </template>

    <ArticleComposerPanel
      v-else-if="showComposerFallback"
      v-bind="articleComposerPanelProps"
      v-on="articleComposerPanelEvents"
    />

    <AppAlert v-else-if="!loading" type="warning" show-icon :message="fallbackMessage" />
  </div>
</template>

<style scoped src="../styles/NewArticlePage.css"></style>
