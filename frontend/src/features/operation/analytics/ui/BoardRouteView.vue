<script setup lang="ts">
import { computed, defineAsyncComponent, inject, onBeforeUnmount, ref, watch, type Ref } from "vue";
import { ArrowUpRight, ChartColumn, Maximize2, Minimize2, Plus, RefreshCw, Upload } from "lucide-vue-next";
import { AppAlert, AppButton, AppInput, AppSelect, AppWorkspaceLoading } from "@/shared/ui";
import { useAnalyticsStore } from "../model/analytics.store";
import { accountOptions, today } from "../lib/analytics";
import { byPlatform, ranges, selectAccounts } from "../lib/board";
import type { Drill, Point, Post, Publication } from "../api/analytics.api";
import BoardReceipts from "./BoardReceipts.vue";
import BoardAccounts from "./BoardAccounts.vue";
import BoardMetrics from "./BoardMetrics.vue";
import BoardDistributions from "./BoardDistributions.vue";
import BoardPublications from "./BoardPublications.vue";
import WorkDrawer from "./WorkDrawer.vue";
import ImportDialog from "./ImportDialog.vue";
import EntryDialog from "./EntryDialog.vue";
const PlatformCoverage = defineAsyncComponent(() => import("./PlatformCoverage.vue"));
const BoardDaily = defineAsyncComponent(() => import("./BoardDaily.vue"));
const session = inject<
  Ref<{
    authenticated: boolean;
    permissions: string[];
    activeWorkspaceId?: string | number | null;
    user?: { id?: string | number };
  } | null>
>("shellSession");
const access = computed(() => {
  const value = session?.value;
  return value?.authenticated && value.permissions.includes("operation.read")
    ? String(value.activeWorkspaceId ?? "")
    : "";
});
const store = useAnalyticsStore();
const board = computed(() => store.board);
const range = computed(() => store.range);
const platforms = computed(() => [
  { value: "", label: "全部平台" },
  ...byPlatform(store.accounts).map((p) => ({ value: p.key, label: p.name })),
]);
const options = computed(() => [
  { value: "", label: "全部账号" },
  ...accountOptions(selectAccounts(store.accounts, { ...range.value, accountId: "" })),
]);
const selected = computed(() => selectAccounts(store.accounts, range.value).filter((a) => a.posts > 0));
const expanded = ref(false);
const panel = ref<"entry" | "import" | "sources" | "">("");
const edit = ref<{ post?: Post; point?: Point }>({});
const drill = ref<{ title: string; query: Drill }>();
const active = ref<Publication>();
const root = ref<HTMLElement>();
let requestedFullscreen = false;
function closePanels() {
  panel.value = "";
  drill.value = undefined;
  active.value = undefined;
  edit.value = {};
}
function open(title: string, selection: Drill = {}) {
  const { accountId, platformKey } = range.value;
  const start = board.value?.startDate;
  drill.value = { title, query: { platformKey, accountId, ...(start && { publishedFrom: start }), ...selection } };
}
function day(date: string) {
  open(date, { publishedFrom: date, publishedTo: date });
}
function openEntry(post?: Post, point?: Point) {
  edit.value = { ...(post && { post }), ...(point && { point }) };
  panel.value = "entry";
}
function changed(date?: string) {
  closePanels();
  void store.loadBoard(date && date > range.value.endDate ? { endDate: date } : {});
}
function toggleScreen() {
  expanded.value = !expanded.value;
  if (expanded.value) {
    root.value?.scrollTo(0, 0);
    if (document.fullscreenEnabled && !document.fullscreenElement) {
      requestedFullscreen = true;
      void document.documentElement.requestFullscreen().catch(() => {
        requestedFullscreen = false;
        // 嵌入式工作台可能不允许浏览器全屏，保留铺满工作台的布局。
      });
    }
  }
}
function escape(event: KeyboardEvent) {
  if (event.key === "Escape" && !event.defaultPrevented && !panel.value && !drill.value && !active.value)
    expanded.value = false;
}
function onFullscreenChange() {
  if (!document.fullscreenElement) expanded.value = false;
}
watch(expanded, (value, _, onCleanup) => {
  if (!value) return;
  const original = document.body.style.overflow;
  document.body.style.overflow = "hidden";
  window.addEventListener("keydown", escape);
  document.addEventListener("fullscreenchange", onFullscreenChange);
  onCleanup(() => {
    document.removeEventListener("fullscreenchange", onFullscreenChange);
    if (requestedFullscreen && document.fullscreenElement === document.documentElement)
      void document.exitFullscreen().catch(() => {});
    requestedFullscreen = false;
    document.body.style.overflow = original;
    window.removeEventListener("keydown", escape);
  });
});
watch(
  () => [access.value, session?.value?.user?.id, session?.value?.permissions.join("|")],
  () => {
    closePanels();
    expanded.value = false;
    store.reset(access.value);
    if (access.value) void store.loadBoard();
  },
  { immediate: true }
);
onBeforeUnmount(() => store.reset());
</script>

<template>
  <Teleport to="body" :disabled="!expanded">
    <div
      ref="root"
      class="text-sm text-studio-text"
      :class="expanded ? 'fixed inset-0 z-40 overflow-y-auto bg-studio-bg p-4 sm:p-6' : 'pb-8'"
      :aria-busy="store.loading"
    >
      <div class="mx-auto grid min-w-0 max-w-[1920px] grid-cols-1" :class="expanded ? 'gap-3' : 'gap-4'">
        <header class="flex flex-wrap items-center justify-between gap-3">
          <h1 class="text-2xl font-semibold tracking-tight">运营总览</h1>
          <div class="flex flex-wrap items-center gap-2">
            <AppButton v-if="access" size="small" @click="panel = 'sources'">平台数据能力</AppButton>
            <template v-if="selected.length && store.writable">
              <AppButton size="small" :icon="Plus" @click="openEntry()">登记粉丝</AppButton>
              <AppButton type="primary" size="small" :icon="Upload" @click="panel = 'import'">导入报表</AppButton>
            </template>
            <AppButton size="small" :icon="expanded ? Minimize2 : Maximize2" @click="toggleScreen">{{
              expanded ? "退出大屏" : "大屏"
            }}</AppButton>
          </div>
        </header>
        <AppAlert v-if="!access" type="warning" message="当前空间未开放运营数据查看权限。" />
        <div v-else-if="store.error" class="flex flex-wrap gap-2">
          <AppAlert type="error" :message="store.error" />
          <AppButton @click="store.loadBoard({ platformKey: '', accountId: '' })">重试</AppButton>
        </div>
        <AppWorkspaceLoading v-else-if="!board" />
        <section
          v-else-if="!store.accounts.length"
          class="studio-card-base flex min-h-80 flex-col items-center justify-center gap-4 p-6 text-center"
        >
          <ChartColumn class="size-10 text-studio-secondary" />
          <h2 class="text-lg font-semibold">添加第一个运营账号</h2>
          <p class="text-studio-secondary">
            通过 Pip Studio 发布并取得可核实的回执后，这里会显示每日发布和各平台表现。
          </p>
          <RouterLink
            v-if="session?.permissions.includes('account.manage')"
            to="/settings?section=accounts"
            class="text-studio-blue"
            >管理社交媒体账号 →</RouterLink
          >
        </section>
        <template v-else>
          <section
            aria-label="看板筛选"
            class="grid grid-cols-[minmax(0,1fr)_minmax(0,1fr)_auto] items-center gap-2 sm:flex sm:flex-wrap sm:gap-3"
          >
            <div class="col-span-3 flex w-fit rounded-studioSm bg-studio-muted p-1">
              <button
                v-for="r in ranges"
                :key="r.days"
                type="button"
                class="whitespace-nowrap rounded-studioXs px-3 py-1.5 text-xs sm:text-sm"
                :aria-pressed="range.days === r.days"
                :class="range.days === r.days ? 'bg-studio-surface font-medium shadow-sm' : 'text-studio-secondary'"
                :disabled="store.loading"
                @click="store.loadBoard({ days: r.days })"
              >
                {{ r.label }}
              </button>
            </div>
            <label class="col-span-2 row-start-2 flex items-center gap-2 whitespace-nowrap text-studio-secondary">
              截至<AppInput
                type="date"
                min="1990-01-01"
                :max="today()"
                :value="range.endDate"
                aria-label="看板截止日"
                :disabled="store.loading"
                @change="store.loadBoard({ endDate: ($event.target as HTMLInputElement).value })"
              />
            </label>
            <AppSelect
              class="col-start-1 row-start-3 w-full sm:ml-auto sm:w-40"
              aria-label="筛选平台"
              :value="range.platformKey"
              :options="platforms"
              :disabled="store.loading"
              @change="store.loadBoard({ platformKey: String($event ?? ''), accountId: '' })"
            />
            <AppSelect
              class="col-span-2 row-start-3 min-w-0 w-full sm:w-56 sm:flex-none"
              aria-label="筛选账号"
              :value="range.accountId"
              :options="options"
              :disabled="store.loading"
              @change="store.loadBoard({ accountId: String($event ?? '') })"
            />
            <AppButton
              type="text"
              size="icon"
              :icon="RefreshCw"
              class="col-start-3 row-start-2"
              aria-label="刷新看板"
              :loading="store.loading"
              @click="store.loadBoard()"
            />
          </section>
          <BoardMetrics :board="board" :accounts="selected" @day="day" @open="open('全部作品')" />
          <div class="flex flex-wrap items-center justify-between gap-2 text-xs text-studio-secondary">
            <p class="leading-5">
              发布日
              {{ board.startDate ? board.startDate + " 至 " + board.endDate : board.endDate + " 及以前" }}（北京时间） ·
              仅统计本站发布，含 Telegram 频道已接收的消息。阅读与互动取最近补录值，缺失显示 —。
            </p>
            <AppButton v-if="board.posts" type="link" size="small" :icon="ArrowUpRight" @click="open('全部作品')"
              >查看全部作品</AppButton
            >
          </div>
          <div
            v-if="board.posts"
            class="grid min-w-0 grid-cols-1 gap-4 md:grid-cols-2 xl:grid-cols-[minmax(0,2fr)_minmax(0,1fr)_minmax(0,1fr)]"
          >
            <BoardDaily
              class="md:col-span-2 xl:col-span-1"
              :rows="board.daily"
              :days="range.days"
              :end="board.endDate"
              @choose="day"
            />
            <BoardDistributions :accounts="selected" :board="board" @open="open" />
          </div>
          <section
            v-else
            class="studio-card-base flex min-h-52 flex-col items-center justify-center gap-3 p-5 text-center"
          >
            <h2 class="text-base font-semibold">当前范围没有可核实的本站发布</h2>
            <p class="text-studio-secondary">
              草稿、网页或客户端交接、审核中的投稿均不计入发布量。报表只补充已匹配作品的指标。
            </p>
            <div class="flex flex-wrap justify-center gap-2">
              <AppButton
                v-if="range.accountId || range.platformKey || range.days || range.endDate !== today()"
                @click="store.loadBoard({ days: 0, accountId: '', platformKey: '', endDate: today() })"
                >查看全部历史</AppButton
              >
              <AppButton @click="panel = 'sources'">查看平台数据能力</AppButton>
            </div>
          </section>
          <BoardReceipts v-if="board.receipts?.length" :receipts="board.receipts" />
          <BoardAccounts
            v-if="selected.length"
            :accounts="selected"
            @select="open($event.name, { accountId: $event.accountId })"
          />
        </template>
      </div>
    </div>
  </Teleport>
  <PlatformCoverage v-if="panel === 'sources'" :accounts="store.accounts" @close="panel = ''" />
  <BoardPublications v-if="drill" :open="!active" v-bind="drill" @close="drill = undefined" @select="active = $event" />
  <WorkDrawer
    v-if="active"
    :group-id="active.groupId"
    :post-id="active.postId"
    @entry="openEntry"
    @close="active = undefined"
    @changed="changed"
  />
  <EntryDialog v-if="panel === 'entry' && store.writable" v-bind="edit" @close="panel = ''" @saved="changed" />
  <ImportDialog v-if="panel === 'import' && store.writable" @close="panel = ''" @saved="changed" />
</template>
