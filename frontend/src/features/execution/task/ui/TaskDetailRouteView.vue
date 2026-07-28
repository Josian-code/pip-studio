<script setup lang="ts">
import { inject } from "vue";
import { useRoute, useRouter } from "vue-router";
import { appMessage as message } from "@/shared/lib/notification";

import TaskDetailPageView from "./TaskDetailPageView.vue";
import { useTaskDetailRuntime } from "../model/runtime/useTaskDetailRuntime";

const route = useRoute();
const router = useRouter();
const refreshShellSession = inject("refreshShellSession", async () => {});
const shellSession = inject("shellSession", null);

const {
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
  <TaskDetailPageView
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
