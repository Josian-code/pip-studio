<script setup lang="ts">
import { inject } from "vue";
import { useRoute, useRouter } from "vue-router";
import { appMessage as message } from "@/shared/lib/notification";

import DashboardPageView from "./DashboardPageView.vue";
import { useDashboardPageRuntime } from "../model/runtime/useDashboardPageRuntime";

const props = defineProps<{ owner?: string }>();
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
  contentMode,
  contentModes,
  ideaCardClass,
  ideaCreatePath,
  ideaImage,
  ideaKind,
  ideaMark,
  ideaPath,
  ideaTags,
  ideaTime,
  ideaTypeLabel,
  loadMoreActiveContent,
  openPath,
  promptSuggestions,
  setContentLoaderRef,
  setContentSectionRef,
  shuffleIdeas,
  state,
  workCardClass,
  workPath,
} = useDashboardPageRuntime({
  owner: props.owner || "",
  route,
  router,
  refreshShellSession,
  refreshDashboardAlerts,
  notify: message,
});

</script>

<template>
  <DashboardPageView
    v-model:content-mode="contentMode"
    :active-empty-desc="activeEmptyDesc"
    :active-empty-title="activeEmptyTitle"
    :active-items="activeItems"
    :active-loading="activeLoading"
    :active-pagination="activePagination"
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
    :prompt-suggestions="promptSuggestions"
    :set-content-loader-ref="setContentLoaderRef"
    :set-content-section-ref="setContentSectionRef"
    :state="state"
    :work-card-class="workCardClass"
    :work-path="workPath"
    @load-more-active-content="loadMoreActiveContent"
    @open-path="openPath"
    @shuffle-ideas="shuffleIdeas"
  />
</template>
