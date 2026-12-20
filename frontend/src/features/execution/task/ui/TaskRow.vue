<script setup lang="ts">
import { computed } from "vue";
import type { RouteLocationRaw } from "vue-router";
import { ArrowUpFromLine, Bot, ChartColumn, FileText, Image, Lightbulb, Link2, UserRound } from "lucide-vue-next";
import { AppButton } from "@/shared/ui";
import type { WorkspaceTask } from "../api/task-feed.api";
import { taskAction, taskDate, taskDestination } from "../lib/taskLinks";

const props = defineProps<{ item: WorkspaceTask; compact?: boolean }>();
const emit = defineEmits<{ inspect: []; navigate: [to: RouteLocationRaw] }>();
const icon = computed(
  () =>
    ({
      article: FileText,
      image: Image,
      source: Link2,
      publish: ArrowUpFromLine,
      inspiration: Lightbulb,
      assistant: Bot,
      account: UserRound,
      operation: ChartColumn,
    })[props.item.category]
);
const subtitle = computed(() => {
  const { targets, displayType, accountName } = props.item;
  if (targets.length > 1) return `发布 · ${targets.length} 个目标`;
  const target = targets[0];
  if (target) return [target.platformName, target.accountName || `账号 ${target.accountId}`].join(" · ");
  return [displayType, accountName].filter(Boolean).join(" · ");
});
const destination = computed(() =>
  props.item.targets.length > 1 || props.item.resultStatus === "needsAttention" ||
    (props.item.resultStatus === "failed" && props.item.targets.length === 0)
    ? null
    : taskDestination(props.item)
);
</script>

<template>
  <article
    class="task-row"
    :class="[
      { compact, neutral: ['failed', 'canceled', 'rejected', 'withdrawn', 'partial'].includes(item.resultStatus) },
      item.bucket,
    ]"
  >
    <button class="task-main" type="button" @click="emit('inspect')">
      <span class="task-icon" aria-hidden="true"><component :is="icon" class="size-[18px]" /></span>
      <span class="min-w-0">
        <span class="block truncate text-sm font-medium text-studio-text" :title="item.title">{{ item.title }}</span>
        <span class="mt-1 block truncate text-xs text-studio-secondary" :title="subtitle">{{ subtitle }}</span>
      </span>
      <span class="task-stage">
        <span class="line-clamp-2" :title="item.stageLabel">{{ item.stageLabel }}</span>
        <progress
          v-if="item.progress && item.bucket === 'active'"
          class="task-progress"
          :value="item.progress.done"
          :max="item.progress.total"
          :aria-label="item.stageLabel"
        />
      </span>
      <time class="task-time" :datetime="item.changedAt" :title="item.changedAt">{{ taskDate(item.changedAt) }}</time>
    </button>
    <AppButton
      class="task-action"
      type="text"
      size="small"
      :aria-label="taskAction(item) + '，' + item.title"
      @click="destination ? emit('navigate', destination) : emit('inspect')"
    >
      {{ taskAction(item) }}
    </AppButton>
  </article>
</template>

<style scoped>
.task-row {
  --task-tone: var(--studio-ui-text-secondary);
  --task-fill: var(--studio-ui-surface-muted);
  display: flex;
  align-items: center;
  gap: 16px;
  padding: 16px 12px;
  position: relative;
  border-radius: 14px;
  container-type: inline-size;
}
.task-row.attention {
  --task-tone: #a15a0b;
  --task-fill: #fff3de;
}
.task-row.active {
  --task-tone: #5942c2;
  --task-fill: #f0edff;
}
.task-row.ended:not(.neutral) {
  --task-tone: #237152;
  --task-fill: #e8f7ef;
}
.task-row:hover,
.task-row:focus-within {
  background: var(--studio-ui-bg-elevated);
}
.task-main {
  display: grid;
  grid-template-columns: 36px minmax(0, 1fr) minmax(136px, 30%) 98px;
  flex: 1;
  min-width: 0;
  align-items: center;
  gap: 14px;
  text-align: left;
  border-radius: 8px;
}
.task-icon {
  display: grid;
  place-items: center;
  width: 36px;
  height: 36px;
  border-radius: 12px;
  background: var(--task-fill);
  color: var(--task-tone);
}
.task-stage {
  min-width: 0;
  color: var(--task-tone);
  font-size: 12px;
  line-height: 18px;
}
.task-progress {
  display: block;
  appearance: none;
  width: 100%;
  margin: 7px 0 2px;
  height: 4px;
  background: var(--studio-ui-surface-muted);
  border-radius: 4px;
  overflow: hidden;
}
.task-progress::-webkit-progress-bar {
  background: var(--studio-ui-surface-muted);
}
.task-progress::-webkit-progress-value {
  background: var(--studio-ui-primary-gradient);
  border-radius: 4px;
}
.task-progress::-moz-progress-bar {
  background: var(--studio-ui-ai);
}
.task-time {
  font-size: 12px;
  line-height: 16px;
  color: var(--studio-ui-text-muted);
  font-variant-numeric: tabular-nums;
}
.task-action {
  font-size: 12px;
  line-height: 16px;
  min-width: 80px;
  color: var(--task-tone);
  font-weight: 500;
}
.task-row.compact {
  padding: 12px 8px;
}
@container (width < 620px) {
  .task-main {
    grid-template-columns: 32px minmax(0, 1fr);
    gap: 6px 10px;
    align-items: start;
    width: 100%;
  }
  .task-time {
    display: none;
  }
  .task-icon {
    width: 32px;
    height: 32px;
    border-radius: 10px;
  }
  .task-stage {
    grid-column: 2;
    min-height: 20px;
    padding-right: 84px;
  }
  .task-action {
    position: absolute;
    bottom: 8px;
    right: 0;
    min-width: 0;
    height: 28px;
    padding: 0 8px;
  }
}
</style>
