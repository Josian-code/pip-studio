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
  contentMode: string;
  contentModes: ContentModeOption[];
  ideaCardClass: (item: HomeRecord, index: number) => string;
  ideaCreatePath: (item: HomeRecord) => string;
  ideaImage: (item: HomeRecord) => string;
  ideaKind: (item: HomeRecord) => string;
  ideaMark: (item: HomeRecord) => string;
  ideaPath: (item: HomeRecord) => string;
  ideaTags: (item: HomeRecord) => string[];
  ideaTime: (item: HomeRecord) => string;
  ideaTypeLabel: (item: HomeRecord) => string;
  promptSuggestions: PromptSuggestion[];
  setContentLoaderRef: VNodeRef;
  setContentSectionRef: VNodeRef;
  state: DashboardState;
  workCardClass: (item: HomeRecord, index: number) => string;
  workPath: (item: HomeRecord) => string;
}>();

const emit = defineEmits<{
  (event: "load-more-active-content"): void;
  (event: "open-path", path: string): void;
  (event: "shuffle-ideas"): void;
  (event: "update:contentMode", value: string): void;
}>();
</script>

<template>
  <div class="dashboard-page-vue">
    <AppAlert v-if="state.error" type="error" show-icon :message="state.error" style="margin-bottom: 20px" />

    <div class="home-shell" :aria-busy="state.loading">
      <DashboardHeroComposer :prompt-suggestions="promptSuggestions" />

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
        @load-more="emit('load-more-active-content')"
        @open-path="emit('open-path', $event)"
        @shuffle="emit('shuffle-ideas')"
        @update:content-mode="emit('update:contentMode', $event)"
      />
    </div>
  </div>
</template>

<style scoped src="./DashboardPageView.css"></style>
