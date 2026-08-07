<script setup lang="ts">
import { AppAlert, AppButton, AppCard, AppEmpty, AppTag, AppWorkspaceLoading } from "@/shared/ui";
import type { TaskListState, TaskRecord } from "../model/state";

type TaskId = string | number;

defineProps<{
  state: TaskListState;
  taskStatusColor: (status: unknown) => string;
}>();

const emit = defineEmits<{
  (event: "cancel-task", taskId: TaskId): void;
  (event: "open-task", taskId: TaskId): void;
}>();

function taskId(item: TaskRecord): TaskId {
  return item["id"] as TaskId;
}
</script>

<template>
  <div class="list-page-vue">
    <AppAlert v-if="state.error" type="error" show-icon :message="state.error" />

    <AppCard class="page-panel" :bordered="false" title="任务列表" :aria-busy="state.loading">
      <AppWorkspaceLoading v-if="state.loading && !state.payload" compact />
      <div v-else-if="state.payload?.tasks?.length" class="rich-list-vue">
        <article v-for="item in state.payload.tasks" :key="item.id" class="rich-row-vue">
          <button type="button" class="rich-row-main is-button" @click="emit('open-task', taskId(item))">
            <strong>#{{ item.id }} {{ item.displayType || item.type }}</strong>
            <span>{{ item.message || "等待状态更新" }}</span>
            <div class="rich-row-meta">
              <AppTag v-if="item.accountName" color="green">{{ item.accountName }}</AppTag>
              <AppTag :color="taskStatusColor(item.status)">{{ item.statusLabel || item.status }}</AppTag>
              <AppTag v-if="item.qualityLabel" color="blue">{{ item.qualityLabel }}</AppTag>
              <AppTag
                v-for="label in (item.qualityHumanizerLabels || []).slice(0, 2)"
                :key="`${item.id}-${label}`"
                color="orange"
              >
                {{ label }}
              </AppTag>
              <span>{{ item.updatedAt }}</span>
            </div>
            <span v-if="item.qualityHumanizerSummary">{{ item.qualityHumanizerSummary }}</span>
          </button>
          <div class="rich-row-actions">
            <AppButton type="primary" ghost @click="emit('open-task', taskId(item))">查看详情</AppButton>
            <AppButton
              v-if="['queued', 'running'].includes(item.status)"
              :loading="state.cancelingId === item.id"
              @click="emit('cancel-task', taskId(item))"
            >
              取消任务
            </AppButton>
          </div>
        </article>
      </div>
      <AppEmpty v-else-if="!state.loading" description="暂无任务" />
    </AppCard>
  </div>
</template>
