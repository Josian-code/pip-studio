<script setup lang="ts">
import { computed, ref } from "vue";
import { AlertCircle, Check, ChevronRight, CircleMinus, Clock3 } from "lucide-vue-next";
import { AppButton, AppConfirmModal } from "@/shared/ui";
import { appMessage } from "@/shared/lib/notification";
import { dismissTaskFailure, type WorkspaceTask } from "../api/task-feed.api";
import { taskAction, taskDate, taskDestination, taskDetailRoute, targetAction } from "../lib/taskLinks";
import { useTaskFeedStore } from "../model/state/taskFeed.store";

const props = defineProps<{ item: WorkspaceTask; compact?: boolean; currentJobId?: string }>();
const feed = useTaskFeedStore();
const dismissing = ref(false);
const pendingDismiss = ref<WorkspaceTask | null>(null);
const destination = computed(() => taskDestination(props.item));
const targets = computed(() =>
  props.item.targets.map((target) => ({ ...target, to: taskDestination(props.item, target) }))
);
const statusIcon = computed(() => {
  if (props.item.bucket === "attention") return AlertCircle;
  if (props.item.inFlight) return Clock3;
  return ["failed", "canceled", "rejected", "withdrawn", "partial"].includes(props.item.resultStatus)
    ? CircleMinus
    : Check;
});
const tone = computed(() =>
  props.item.bucket === "attention"
    ? "text-studio-amber"
    : props.item.bucket === "active"
      ? "text-studio-ai"
      : "text-studio-secondary"
);
const explanation = computed(() => {
  switch (props.item.resultStatus) {
    case "needsAttention":
      return "执行记录和平台回执不一致，请联系管理员排查。";
    case "unknown":
      return "请先核对平台记录，确认前请勿重复提交。";
    case "draftSaved":
      return "草稿箱之后的状态未同步。";
    case "billing":
      return "用量尚未确认，请先核对本次费用，避免重复调用。";
    case "handoffReady":
      return "请回发布计划查看材料并完成交接。";
    case "partial":
      return "已生成的图片可以查看。补图时需重新确认本次用量。";
    case "accepted":
      return "平台已收到提交，后续状态以平台回执为准。";
    default:
      return props.item.locator.candidateBodyId ? "可先查看候选稿，再决定是否采用。" : "";
  }
});

async function dismiss() {
  const item = pendingDismiss.value;
  if (!item || dismissing.value) return;
  dismissing.value = true;
  try {
    await dismissTaskFailure(item);
    if (feed.workspaceId !== item.workspaceId) return;
    feed.changed(item.workspaceId);
    appMessage.success("已保留失败记录，不再提醒本次失败");
  } catch {
    if (feed.workspaceId !== item.workspaceId) return;
    feed.changed(item.workspaceId);
    appMessage.error("未能更新提醒，请重新查看任务状态");
  } finally {
    pendingDismiss.value = null;
    dismissing.value = false;
  }
}
</script>

<template>
  <section class="task-group min-w-0 text-sm text-studio-secondary" :class="{ 'max-w-3xl': !compact }">
    <p class="mb-2 text-xs">
      {{ item.displayType
      }}<template v-if="item.accountName && item.targets.length < 2"> · {{ item.accountName }}</template>
    </p>
    <h2 class="break-words font-semibold text-studio-text" :class="compact ? 'text-lg' : 'text-[22px] leading-[30px]'">
      {{ item.title }}
    </h2>
    <p class="mt-3 flex items-start gap-2 font-medium" :class="tone">
      <component :is="statusIcon" class="mt-0.5 size-4 shrink-0" aria-hidden="true" />
      {{ item.stageLabel }}
    </p>
    <p v-if="explanation" class="mt-2 leading-6">{{ explanation }}</p>
    <div v-if="item.progress" class="mt-4 flex flex-wrap gap-1.5" aria-label="本次图片步骤">
      <span
        v-for="position in item.progress.total"
        :key="position"
        class="grid size-8 place-items-center rounded-lg text-xs font-medium"
        :class="item.progress.positions.includes(position) ? 'bg-emerald-50 text-studio-success' : 'bg-studio-muted'"
        :title="`第 ${position} 张 · ${item.progress.positions.includes(position) ? '已生成' : '未完成'}`"
      >
        <span class="sr-only"
          >第 {{ position }} 张，{{ item.progress.positions.includes(position) ? "已生成" : "未完成" }}</span
        >
        <Check v-if="item.progress.positions.includes(position)" class="size-4" aria-hidden="true" />
        <span v-else aria-hidden="true">{{ position }}</span>
      </span>
    </div>
    <div v-if="item.targets.length" class="mt-5">
      <h3 class="mb-1 font-medium text-studio-text">发布目标 · {{ item.targets.length }}</h3>
      <div v-for="target in targets" :key="target.jobId" class="border-b border-studio-line py-3">
        <div class="flex flex-wrap items-center justify-between gap-x-2 gap-y-1">
          <span class="min-w-0 break-all font-medium text-studio-text"
            >{{ target.platformName }} · {{ target.accountName || "未命名账号" }}</span
          >
          <RouterLink v-if="target.to" class="task-link" :to="target.to">
            {{ targetAction(target) }}<ChevronRight class="size-3.5" aria-hidden="true" />
          </RouterLink>
        </div>
        <p class="mt-1 break-words text-xs">{{ target.stageLabel }} · {{ taskDate(target.changedAt) }}</p>
        <div class="mt-2 flex flex-wrap items-center justify-between gap-1 text-xs text-studio-secondary">
          <span>{{ target.actionLabel }} · 账号 {{ target.accountId }}</span>
          <RouterLink v-if="currentJobId !== target.jobId" class="task-link" :to="taskDetailRoute(target.jobId)"
            >执行记录</RouterLink
          >
          <span v-else>当前执行记录</span>
        </div>
      </div>
    </div>
    <div class="mt-5 flex flex-wrap gap-x-4 gap-y-1 text-xs text-studio-secondary">
      <span>发起于 {{ taskDate(item.createdAt) }}</span
      ><span>更新于 {{ taskDate(item.changedAt) }}</span>
    </div>
    <div class="mt-5 flex flex-wrap items-center gap-3">
      <RouterLink
        v-if="destination && !item.targets.length && item.category !== 'operation'"
        class="task-destination"
        :to="destination"
        >{{ item.resultStatus === "failed" ? "回到创作" : taskAction(item) }}</RouterLink
      >
      <RouterLink v-if="compact" :to="taskDetailRoute(item.jobId)" class="task-link"
        >任务详情<ChevronRight class="size-4"
      /></RouterLink>
      <AppButton v-if="item.actions.includes('dismiss')" type="text" size="small" @click="pendingDismiss = item"
        >不再提醒</AppButton
      >
    </div>
    <AppConfirmModal
      :open="Boolean(pendingDismiss)"
      title="不再提醒本次失败？"
      tone="info"
      description="仍可在已结束任务里查到失败原因。此操作不会重新执行任务。"
      ok-text="不再提醒"
      :confirm-loading="dismissing"
      @cancel="pendingDismiss = null"
      @confirm="dismiss"
    />
  </section>
</template>

<style scoped>
.task-link,
.task-destination {
  display: inline-flex;
  align-items: center;
  color: var(--studio-ui-ai);
  font-size: 14px;
  line-height: 20px;
  font-weight: 500;
}
.task-link:hover {
  text-decoration: underline;
}
.task-destination {
  padding: 9px 16px;
  border-radius: 999px;
  background: var(--studio-ui-primary-gradient);
  color: white;
}
</style>
