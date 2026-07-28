<script setup lang="ts">
import type { VNodeRef } from "vue";

import { AppAlert } from "@/shared/ui";
import type { DashboardState, HomeRecord } from "../model/state";
import DashboardContentShowcase from "./DashboardContentShowcase.vue";
import DashboardHeroComposer from "./DashboardHeroComposer.vue";

interface ContentModeOption {
  key: string;
  label: string;
}

interface PromptSuggestion {
  text: string;
  label: string;
}

defineProps<{
  activeEmptyDesc: string;
  activeEmptyTitle: string;
  activeItems: HomeRecord[];
  activeLoading: boolean;
  activePagination: HomeRecord;
  assistantStreaming: boolean;
  chatStarted: boolean;
  commandText: string;
  contentMode: string;
  contentModes: ContentModeOption[];
  conversation: unknown[];
  hasRowActions: (card: HomeRecord) => boolean;
  ideaCardClass: (item: HomeRecord, index: number) => string;
  ideaCreatePath: (item: HomeRecord) => string;
  ideaImage: (item: HomeRecord) => string;
  ideaKind: (item: HomeRecord) => string;
  ideaMark: (item: HomeRecord) => string;
  ideaPath: (item: HomeRecord) => string;
  ideaTags: (item: HomeRecord) => string[];
  ideaTime: (item: HomeRecord) => string;
  ideaTypeLabel: (item: HomeRecord) => string;
  latestStatus: (turn: unknown) => string;
  promptSuggestions: PromptSuggestion[];
  setAssistantBodyRef: VNodeRef;
  setComposerInputRef: VNodeRef;
  setContentLoaderRef: VNodeRef;
  setContentSectionRef: VNodeRef;
  state: DashboardState;
  tagClass: ((tone?: string) => string) | undefined;
  workCardClass: (item: HomeRecord, index: number) => string;
  workPath: (item: HomeRecord) => string;
}>();

const emit = defineEmits<{
  (event: "fill-command", text: string): void;
  (event: "load-more-active-content"): void;
  (event: "open-path", path: string): void;
  (event: "resize-composer"): void;
  (event: "run-intent-action", action: HomeRecord): void;
  (event: "send-command"): void;
  (event: "shuffle-ideas"): void;
  (event: "update:commandText", value: string): void;
  (event: "update:contentMode", value: string): void;
}>();
</script>

<template>
  <div class="dashboard-page-vue">
    <AppAlert v-if="state.error" type="error" show-icon :message="state.error" style="margin-bottom: 20px" />

    <div class="home-shell" :aria-busy="state.loading">
      <DashboardHeroComposer
        :assistant-streaming="assistantStreaming"
        :chat-started="chatStarted"
        :command-text="commandText"
        :conversation="conversation"
        :has-row-actions="hasRowActions"
        :latest-status="latestStatus"
        :prompt-suggestions="promptSuggestions"
        :set-assistant-body-ref="setAssistantBodyRef"
        :set-composer-input-ref="setComposerInputRef"
        :tag-class="tagClass"
        @fill-command="emit('fill-command', $event)"
        @open-path="emit('open-path', $event)"
        @resize-composer="emit('resize-composer')"
        @run-intent-action="emit('run-intent-action', $event)"
        @send-command="emit('send-command')"
        @update:command-text="emit('update:commandText', $event)"
      />

      <DashboardContentShowcase
        :active-empty-desc="activeEmptyDesc"
        :active-empty-title="activeEmptyTitle"
        :active-items="activeItems"
        :active-loading="activeLoading"
        :active-pagination="activePagination"
        :content-mode="contentMode"
        :content-modes="contentModes"
        :idea-card-class="ideaCardClass"
        :idea-create-path="ideaCreatePath"
        :idea-image="ideaImage"
        :idea-kind="ideaKind"
        :idea-mark="ideaMark"
        :idea-path="ideaPath"
        :idea-tags="ideaTags"
        :idea-time="ideaTime"
        :idea-type-label="ideaTypeLabel"
        :set-content-loader-ref="setContentLoaderRef"
        :set-content-section-ref="setContentSectionRef"
        :work-card-class="workCardClass"
        :work-path="workPath"
        @fill-command="emit('fill-command', $event)"
        @load-more="emit('load-more-active-content')"
        @open-path="emit('open-path', $event)"
        @shuffle="emit('shuffle-ideas')"
        @update:content-mode="emit('update:contentMode', $event)"
      />
    </div>
  </div>
</template>

<style scoped src="./DashboardPageView.css"></style>
