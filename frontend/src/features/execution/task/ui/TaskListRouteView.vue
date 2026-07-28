<script setup lang="ts">
import { inject } from "vue";
import { appMessage as message } from "@/shared/lib/notification";

import TaskListPageView from "./TaskListPageView.vue";
import { useTasksPageRuntime } from "../model/runtime/useTasksPageRuntime";

const refreshShellSession = inject("refreshShellSession", async () => {});

const { cancelTask, openTask, state, taskStatusColor } = useTasksPageRuntime({
  refreshShellSession,
  notify: message,
});
</script>

<template>
  <TaskListPageView
    :state="state"
    :task-status-color="taskStatusColor"
    @cancel-task="cancelTask"
    @open-task="openTask"
  />
</template>
