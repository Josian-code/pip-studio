<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, ref, watch } from "vue";
import { useEventListener, useMediaQuery } from "@vueuse/core";
import { isNavigationFailure, NavigationFailureType, useRouter } from "vue-router";
import { ArrowLeft, ArrowUpRight, ChevronRight, ListChecks, RefreshCw, X } from "lucide-vue-next";
import { AppButton, AppDrawer, AppWorkspaceLoading } from "@/shared/ui";
import { taskDate } from "../lib/taskLinks";
import { useTaskFeedStore } from "../model/state/taskFeed.store";
import { useTaskGroup } from "../model/runtime/useTaskGroup";
import TaskGroupView from "./TaskGroupView.vue";
import TaskRow from "./TaskRow.vue";

const props = defineProps<{ assistantOpen: boolean }>();
const feed = useTaskFeedStore();
const router = useRouter();
const panel = ref<HTMLElement>();
const title = ref<HTMLElement>();
const narrow = useMediaQuery("(max-width: 1160px)");
const limitedSpace = useMediaQuery("(max-width: 1520px)");
const overlay = computed(() => narrow.value || (props.assistantOpen && limitedSpace.value));
const selected = computed(() => (feed.open ? feed.selectedJobId : ""));
const { group, error, loading, reload } = useTaskGroup(selected);
const sections = computed(() => {
  const snapshot = feed.overview;
  if (!snapshot) return [];
  return [
    { key: "attention", label: "待处理", count: snapshot.counts.attention, items: snapshot.attention },
    { key: "active", label: "进行中", count: snapshot.counts.active, items: snapshot.active },
    { key: "ended", label: "最近完成", count: snapshot.counts.recent, items: snapshot.recent },
  ].filter((section) => section.items.length);
});
let previous: HTMLElement | null = null;
let range: Range | undefined;
let lastRow: HTMLElement | null = null;
let scroll = 0;

function inspect(jobId: string) {
  lastRow = document.activeElement as HTMLElement;
  scroll = panel.value?.scrollTop ?? 0;
  feed.selectedJobId = jobId;
}

async function back() {
  feed.selectedJobId = "";
  await nextTick();
  if (panel.value) panel.value.scrollTop = scroll;
  const key = lastRow?.closest("[data-task-key]")?.getAttribute("data-task-key");
  const match = Array.from(panel.value?.querySelectorAll<HTMLElement>("[data-task-key]") ?? []).find(
    (row) => row.dataset["taskKey"] === key
  );
  (match?.querySelector("button") ?? title.value)?.focus({ preventScroll: true });
}

watch(
  () => feed.open,
  async (open) => {
    if (open) {
      previous = document.activeElement as HTMLElement;
      const selection = window.getSelection();
      range = previous?.isContentEditable && selection?.rangeCount ? selection.getRangeAt(0).cloneRange() : undefined;
      await nextTick();
      title.value?.focus({ preventScroll: true });
    } else {
      const target = previous;
      const selectedRange = range;
      previous = null;
      range = undefined;
      lastRow = null;
      await nextTick();
      if (target?.isConnected) target.focus({ preventScroll: true });
      if (target?.isContentEditable && selectedRange && target.contains(selectedRange.commonAncestorContainer)) {
        window.getSelection()?.removeAllRanges();
        window.getSelection()?.addRange(selectedRange);
      }
    }
  }
);
watch(selected, async (id) => {
  if (!id) return;
  await nextTick();
  title.value?.focus({ preventScroll: true });
  if (panel.value) panel.value.scrollTop = 0;
});
// 同一地址再次点击也应收起面板。若离开保护拦下导航，保留用户正在看的任务。
const stopNavigation = router.afterEach((to, from, failure) => {
  if (!feed.open || (failure && !isNavigationFailure(failure, NavigationFailureType.duplicated))) return;
  if (to.path !== from.path) previous = null;
  feed.closePanel();
});
onBeforeUnmount(stopNavigation);
useEventListener(window, "keydown", (event: KeyboardEvent) => {
  if (
    event.key === "Escape" &&
    feed.open &&
    !overlay.value &&
    !event.defaultPrevented &&
    !document.querySelector('[role="dialog"][data-state="open"]')
  )
    feed.closePanel();
});
function refresh() {
  if (selected.value) reload();
  void feed.refresh();
}
</script>

<template>
  <component
    :is="overlay ? AppDrawer : 'aside'"
    v-if="feed.open"
    v-bind="
      overlay
        ? {
            open: true,
            placement: 'left',
            width: 'min(368px, 100vw)',
            closable: false,
            accessibleTitle: selected ? '任务进度' : '我的任务',
            description: '查看当前工作空间的任务',
          }
        : { 'aria-label': '我的任务' }
    "
    :class="overlay ? 'task-sheet' : 'task-aside'"
    @close="feed.closePanel"
  >
    <div id="workspace-task-panel" class="flex h-full min-h-0 flex-col text-studio-text">
      <header class="flex items-center gap-1 border-b border-studio-line pb-4">
        <AppButton v-if="selected" type="text" size="icon" aria-label="返回任务速览" @click="back"
          ><ArrowLeft
        /></AppButton>
        <h2 ref="title" tabindex="-1" class="flex-1 text-lg font-semibold outline-none">
          {{ selected ? "任务进度" : "我的任务" }}
        </h2>
        <AppButton
          type="text"
          size="icon"
          aria-label="刷新任务进度"
          :disabled="feed.loading || loading"
          @click="refresh"
        >
          <RefreshCw :class="{ 'motion-safe:animate-spin': feed.loading || loading }" />
        </AppButton>
        <AppButton type="text" size="icon" aria-label="收起任务面板" @click="feed.closePanel"><X /></AppButton>
      </header>
      <div ref="panel" class="-mx-2 min-h-0 flex-1 overflow-y-auto overscroll-contain px-2 py-5">
        <div
          v-if="feed.error || error"
          role="status"
          class="mb-4 rounded-xl bg-amber-50 p-3 text-sm text-studio-secondary"
        >
          <span>{{ error || feed.error }}</span>
          <p v-if="feed.overview" class="mt-1 text-xs">上次更新于 {{ taskDate(feed.overview.asOf) }}</p>
          <AppButton type="link" class="mt-1" @click="refresh">重新读取</AppButton>
        </div>
        <template v-if="selected">
          <TaskGroupView v-if="group" :item="group" compact />
          <AppWorkspaceLoading v-else-if="loading" compact />
        </template>
        <template v-else-if="sections.length">
          <section v-for="section in sections" :key="section.key" class="mb-5 last:mb-0">
            <header class="mb-1 flex items-center justify-between">
              <h3 class="flex items-center gap-2 text-sm font-semibold">
                {{ section.label }} <span class="text-xs font-medium text-studio-secondary">{{ section.count }}</span>
              </h3>
              <RouterLink
                v-if="section.count > section.items.length"
                :to="{ path: '/tasks', query: { bucket: section.key } }"
                class="inline-flex items-center gap-1 text-xs text-studio-secondary hover:text-studio-ai"
                :aria-label="'查看全部' + section.label"
                >更多<ChevronRight class="size-3.5"
              /></RouterLink>
            </header>
            <TaskRow
              v-for="item in section.items"
              :key="item.groupKey"
              :data-task-key="item.groupKey"
              :item="item"
              compact
              @inspect="inspect(item.jobId)"
              @navigate="router.push($event)"
            />
          </section>
        </template>
        <AppWorkspaceLoading v-else-if="feed.loading && !feed.overview" compact />
        <div v-else-if="!feed.error" class="flex flex-col items-center gap-3 py-16 text-center">
          <ListChecks class="size-8 text-studio-ai" aria-hidden="true" />
          <strong class="text-base font-medium">{{ feed.counts?.all ? "暂无进行中的任务" : "还没有任务" }}</strong>
          <p class="text-sm text-studio-secondary">
            {{ feed.counts?.all ? "历史记录可在全部任务中查看" : "开始创作后可在这里查看进度" }}
          </p>
        </div>
      </div>
      <RouterLink
        to="/tasks"
        class="flex items-center justify-between border-t border-studio-line pt-4 text-sm font-medium hover:text-studio-ai"
      >
        全部任务<ArrowUpRight class="size-4" aria-hidden="true" />
      </RouterLink>
    </div>
  </component>
</template>

<style scoped>
.task-aside {
  flex: 0 0 368px;
  min-height: 0;
  margin: 8px 8px 8px 0;
  padding: 20px;
  background: var(--studio-ui-surface);
  border-radius: 24px;
  box-shadow: 0 4px 16px var(--studio-ui-shadow);
}
</style>
