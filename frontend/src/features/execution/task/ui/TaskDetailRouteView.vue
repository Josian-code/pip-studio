<script setup lang="ts">
import { inject } from "vue";
import { ChevronLeft } from "lucide-vue-next";
import { AppButton } from "@/shared/ui";
import { useTaskFeedStore } from "../model/state/taskFeed.store";
import TaskGroupView from "./TaskGroupView.vue";
import { useRoute, useRouter } from "vue-router";
import { appMessage as message } from "@/shared/lib/notification";

import TaskDetailPageView from "./TaskDetailPageView.vue";
import { useTaskDetailRuntime } from "../model/runtime/useTaskDetailRuntime";

const feed = useTaskFeedStore();
const route = useRoute();
const router = useRouter();
const refreshShellSession = inject("refreshShellSession", async () => {});
const shellSession = inject("shellSession", null);

const {
  group,
  groupError,
  jobId,
  refreshDetail,
  agentEventColor,
  agentEventLabel,
  agentRuntime,
  agentToolLabel,
  agentTrace,
  article,
  articleHumanizer,
  cancelTask,
  canViewTaskData,
  draftReview,
  formatTraceTime,
  jobArtifacts,
  jobDetailError,
  jobEvents,
  openArticle,
  partialContent,
  platformCommand,
  platformJob,
  prettyInput,
  prettyOutput,
  qualityLoop,
  retryTask,
  state,
  task,
  taskAccount,
} = useTaskDetailRuntime({
  route,
  router,
  refreshShellSession,
  shellSession,
  notify: message,
});
</script>

<template>
  <div class="mb-5 flex flex-wrap items-center justify-between gap-3">
    <RouterLink
      :to="feed.historyPath || '/tasks'"
      class="flex items-center gap-1 text-sm text-studio-secondary hover:text-studio-ai"
    >
      <ChevronLeft class="size-4" />返回任务列表
    </RouterLink>
    <AppButton type="text" size="small" :disabled="state.loading" @click="refreshDetail">重新读取</AppButton>
  </div>
  <TaskGroupView v-if="group" :key="group.groupKey" :item="group" :current-job-id="jobId" class="mb-6" />
  <p v-if="groupError && !state.error" role="status" class="mb-3 text-sm text-studio-secondary">{{ groupError }}</p>
  <TaskDetailPageView
    :can-cancel="Boolean(group?.actions.includes('cancel') && group.jobId === jobId)"
    :can-retry="Boolean(group?.actions.includes('retry') && group.jobId === jobId)"
    :title="group?.title || ''"
    :agent-event-color="agentEventColor"
    :agent-event-label="agentEventLabel"
    :agent-runtime="agentRuntime"
    :agent-tool-label="agentToolLabel"
    :agent-trace="agentTrace"
    :article="article"
    :article-humanizer="articleHumanizer"
    :can-view-task-data="canViewTaskData"
    :draft-review="draftReview"
    :format-trace-time="formatTraceTime"
    :job-artifacts="jobArtifacts"
    :job-detail-error="jobDetailError"
    :job-events="jobEvents"
    :partial-content="partialContent"
    :platform-command="platformCommand"
    :platform-job="platformJob"
    :pretty-input="prettyInput"
    :pretty-output="prettyOutput"
    :quality-loop="qualityLoop"
    :state="state"
    :task="task"
    :task-account="taskAccount"
    @cancel-task="cancelTask"
    @open-article="openArticle"
    @retry-task="retryTask"
  />
</template>
