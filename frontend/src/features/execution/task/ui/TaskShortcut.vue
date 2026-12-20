<script setup lang="ts">
import { computed } from "vue";
import { CloudOff, ListChecks } from "lucide-vue-next";
import { AppButton } from "@/shared/ui";
import { useTaskFeedStore } from "../model/state/taskFeed.store";

defineProps<{ mobile?: boolean }>();
const feed = useTaskFeedStore();
const label = computed(() => {
  const count = feed.counts;
  return (
    (count ? `任务，${count.active} 项进行中，${count.attention} 项待处理` : "任务") +
    (feed.error ? "，" + feed.error : "")
  );
});
</script>

<template>
  <AppButton
    v-if="feed.memberKey"
    type="text"
    size="icon"
    :class="mobile ? 'studio-mobile-menu relative' : 'studio-side-tool'"
    :aria-label="label"
    :aria-expanded="feed.open"
    :aria-controls="feed.open ? 'workspace-task-panel' : undefined"
    :data-tip="mobile ? undefined : '任务'"
    @mousedown.prevent
    @click="feed.open ? feed.closePanel() : feed.showPanel()"
  >
    <span class="studio-side-icon-slot relative">
      <ListChecks class="task-list-icon size-6" :class="{ '!text-studio-ai': feed.open }" aria-hidden="true" />
      <span v-if="feed.counts?.active" class="task-count" aria-hidden="true">
        {{ feed.counts.active > 99 ? "99+" : feed.counts.active }}
      </span>
      <span v-if="feed.counts?.attention" class="task-attention-dot" aria-hidden="true" />
      <CloudOff v-if="feed.error" class="task-disconnected" aria-hidden="true" />
    </span>
    <span class="sr-only">任务</span>
  </AppButton>
</template>

<style scoped>
.studio-side-tool:is(:hover, :focus-visible, [aria-expanded="true"]) .task-list-icon {
  color: var(--studio-ui-ai);
  stroke-width: 2.5;
}

.task-disconnected {
  position: absolute;
  left: -5px;
  bottom: -5px;
  width: 14px;
  height: 14px;
  color: var(--studio-ui-text-secondary);
  background: var(--studio-ui-surface);
}

.task-count,
.task-attention-dot {
  position: absolute;
  border-radius: 999px;
  box-shadow: 0 0 0 2px var(--studio-workspace-bg);
}

.task-count {
  top: -5px;
  right: -9px;
  min-width: 16px;
  padding: 0 4px;
  background: var(--studio-ui-ai);
  color: white;
  font-size: 10px;
  font-weight: 600;
  line-height: 16px;
  text-align: center;
}

.task-attention-dot {
  bottom: -2px;
  right: -4px;
  width: 8px;
  height: 8px;
  background: #e88a16;
}
</style>
