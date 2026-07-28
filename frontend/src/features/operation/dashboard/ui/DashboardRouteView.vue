<script setup lang="ts">
import { inject } from "vue";
import { useRoute, useRouter } from "vue-router";
import { appMessage as message } from "@/shared/lib/notification";

import DashboardPageView from "./DashboardPageView.vue";
import { useDashboardPageRuntime } from "../model/runtime/useDashboardPageRuntime";

const route = useRoute();
const router = useRouter();
const refreshShellSession = inject("refreshShellSession", async () => {});
const refreshDashboardAlerts = inject("refreshDashboardAlerts", async () => {});

const {
  activeEmptyDesc,
  activeEmptyTitle,
  activeItems,
  activeLoading,
  activePagination,
  assistantStreaming,
  chatStarted,
  commandText,
  contentMode,
  contentModes,
  conversation,
  fillCommand,
  hasRowActions,
  ideaCardClass,
  ideaCreatePath,
  ideaImage,
  ideaKind,
  ideaMark,
  ideaPath,
  ideaTags,
  ideaTime,
  ideaTypeLabel,
  latestStatus,
  loadMoreActiveContent,
  openPath,
  promptSuggestions,
  resizeComposer,
  runIntentAction,
  sendCommand,
  setAssistantBodyRef,
  setComposerInputRef,
  setContentLoaderRef,
  setContentSectionRef,
  shuffleIdeas,
  state,
  tagClass,
  workCardClass,
  workPath,
} = useDashboardPageRuntime({
  route,
  router,
  refreshShellSession,
  refreshDashboardAlerts,
  notify: message,
});

const resolveLatestStatus = (turn: unknown) => latestStatus(turn);
</script>

<template>
  <DashboardPageView
    v-model:command-text="commandText"
    v-model:content-mode="contentMode"
    :active-empty-desc="activeEmptyDesc"
    :active-empty-title="activeEmptyTitle"
    :active-items="activeItems"
    :active-loading="activeLoading"
    :active-pagination="activePagination"
    :assistant-streaming="assistantStreaming"
    :chat-started="chatStarted"
    :content-modes="contentModes"
    :conversation="conversation"
    :has-row-actions="hasRowActions"
    :idea-card-class="ideaCardClass"
    :idea-create-path="ideaCreatePath"
    :idea-image="ideaImage"
    :idea-kind="ideaKind"
    :idea-mark="ideaMark"
    :idea-path="ideaPath"
    :idea-tags="ideaTags"
    :idea-time="ideaTime"
    :idea-type-label="ideaTypeLabel"
    :latest-status="resolveLatestStatus"
    :prompt-suggestions="promptSuggestions"
    :set-assistant-body-ref="setAssistantBodyRef"
    :set-composer-input-ref="setComposerInputRef"
    :set-content-loader-ref="setContentLoaderRef"
    :set-content-section-ref="setContentSectionRef"
    :state="state"
    :tag-class="tagClass"
    :work-card-class="workCardClass"
    :work-path="workPath"
    @fill-command="fillCommand"
    @load-more-active-content="loadMoreActiveContent"
    @open-path="openPath"
    @resize-composer="resizeComposer"
    @run-intent-action="runIntentAction"
    @send-command="sendCommand"
    @shuffle-ideas="shuffleIdeas"
  />
</template>
