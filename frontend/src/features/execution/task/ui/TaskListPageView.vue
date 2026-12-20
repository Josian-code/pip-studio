<script setup lang="ts">
import { useRouter } from "vue-router";
import { ChevronLeft, ChevronRight, RefreshCw, Search } from "lucide-vue-next";
import { AppButton, AppEmpty, AppInput, AppSelect, AppWorkspaceLoading } from "@/shared/ui";
import { TASK_BUCKETS, TASK_CATEGORIES, taskDetailRoute } from "../lib/taskLinks";
import type { TaskFilters, WorkspaceTaskPage } from "../api/task-feed.api";
import TaskRow from "./TaskRow.vue";

const router = useRouter();
defineProps<{
  page: WorkspaceTaskPage | null;
  filters: TaskFilters;
  loading: boolean;
  error: string;
  search: string;
}>();
const emit = defineEmits<{
  change: [patch: Partial<TaskFilters>];
  search: [value: string];
  paginate: [forward: boolean];
  refresh: [];
}>();
function selectCategory(value: unknown) {
  const selected = TASK_CATEGORIES.find((option) => option.value === value);
  if (selected) emit("change", { category: selected.value });
}
</script>

<template>
  <section class="task-history mx-auto w-full max-w-6xl text-studio-text" :aria-busy="loading">
    <div class="mb-5 flex flex-wrap items-center justify-between gap-x-5 gap-y-3">
      <h1 class="text-[22px] font-semibold leading-[30px]">我的任务</h1>
      <form class="task-filters" role="search" @submit.prevent="emit('change', {})">
        <AppSelect
          class="w-full"
          aria-label="按任务类型筛选"
          :options="TASK_CATEGORIES"
          :value="filters.category"
          @update:value="selectCategory"
        />
        <AppInput
          type="search"
          aria-label="搜索作品或账号"
          placeholder="搜索作品或账号"
          :maxlength="100"
          :value="search"
          @update:value="emit('search', $event)"
        >
          <template #prefix><Search class="size-4 shrink-0 text-studio-secondary" aria-hidden="true" /></template>
        </AppInput>
        <AppButton type="text" size="icon" aria-label="刷新任务列表" :disabled="loading" @click="emit('refresh')">
          <RefreshCw :class="{ 'motion-safe:animate-spin': loading }" />
        </AppButton>
      </form>
    </div>
    <nav aria-label="任务状态" class="flex flex-wrap items-center gap-x-1 gap-y-2 border-b border-studio-line pb-4">
      <AppButton
        v-for="option in TASK_BUCKETS"
        :key="option.value"
        type="text"
        class="task-filter"
        :aria-pressed="filters.bucket === option.value"
        @click="emit('change', { bucket: option.value })"
      >
        {{ option.label }}<span v-if="page" class="text-xs tabular-nums">{{ page.counts[option.value || "all"] }}</span>
      </AppButton>
    </nav>
    <div v-if="error" role="status" class="my-4 flex flex-wrap items-center gap-3 text-sm text-studio-secondary">
      {{ error }}<AppButton type="link" @click="emit('refresh')">重新读取</AppButton>
    </div>
    <AppWorkspaceLoading v-if="!page && loading" compact />
    <template v-else-if="page">
      <div v-if="page.tasks.length" class="task-results">
        <TaskRow
          v-for="item in page.tasks"
          :key="item.groupKey"
          :item="item"
          @inspect="router.push(taskDetailRoute(item.jobId))"
          @navigate="router.push($event)"
        />
      </div>
      <div v-else class="grid justify-items-center gap-3 py-12">
        <AppEmpty
          :description="
            filters.keyword || filters.category || filters.bucket || filters.cursor
              ? '没有符合条件的任务'
              : '还没有任务，开始创作后可在这里查看进度'
          "
        />
        <AppButton
          v-if="filters.keyword || filters.category || filters.bucket || filters.cursor"
          type="link"
          @click="emit('change', { bucket: '', category: '', keyword: '' })"
          >查看全部任务</AppButton
        >
      </div>
      <footer
        v-if="page.nextCursor || filters.cursor"
        class="flex items-center justify-end gap-2 border-t border-studio-line py-4"
      >
        <AppButton size="small" :disabled="!filters.cursor || loading" @click="emit('paginate', false)"
          ><ChevronLeft />上一页</AppButton
        >
        <AppButton size="small" :disabled="!page.nextCursor || loading" @click="emit('paginate', true)"
          >下一页<ChevronRight
        /></AppButton>
      </footer>
    </template>
  </section>
</template>

<style scoped>
.task-history {
  container-type: inline-size;
}
.task-filters {
  display: grid;
  grid-template-columns: 132px minmax(0, 240px) 36px;
  gap: 12px;
  align-items: center;
}
.task-filter {
  border-radius: 999px;
  padding: 0 14px;
  height: 36px;
}
.task-filter[aria-pressed="true"] {
  background: #efedff;
  color: #5541be;
}
.task-results > article + article {
  border-top: 1px solid var(--studio-ui-line);
}
@container (width < 580px) {
  .task-filters {
    width: 100%;
    grid-template-columns: 1fr 36px;
    gap: 8px;
  }
  .task-filters > :nth-child(2) {
    grid-row: 2;
    grid-column: 1 / -1;
  }
  .task-filter {
    padding: 0 9px;
    gap: 4px;
  }
}
</style>
