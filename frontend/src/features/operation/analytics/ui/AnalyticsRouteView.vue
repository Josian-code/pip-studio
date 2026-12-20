<script setup lang="ts">
import { computed, inject, onBeforeUnmount, ref, watch, type Ref } from "vue";
import { ChartColumn, History, Plus, RefreshCw, Search, Upload } from "lucide-vue-next";
import { AppAlert, AppButton, AppInput, AppPagination, AppSelect, AppSwitch, AppWorkspaceLoading } from "@/shared/ui";
import { useAnalyticsStore } from "../model/analytics.store";
import type { Period, Point, Post, Sort } from "../api/analytics.api";
import {
  accountOptions,
  byKind,
  format,
  interactions,
  kinds,
  metrics,
  periods,
  shiftDay,
  subtotal,
  today,
} from "../lib/analytics";
import AccountTable from "./AccountTable.vue";
import WorkTable from "./WorkTable.vue";
import EntryDialog from "./EntryDialog.vue";
import ImportDialog from "./ImportDialog.vue";
import BatchDrawer from "./BatchDrawer.vue";
import WorkDrawer from "./WorkDrawer.vue";

type Session = {
  activeWorkspaceId: string | number | null;
  authenticated: boolean;
  permissions: string[];
  user?: { id?: string | number };
};
const session = inject<Ref<Session | null>>("shellSession");
const store = useAnalyticsStore();
const tab = ref<"works" | "accounts">("works");
const search = ref("");
const panel = ref<"import" | "entry" | "batches" | "">("");
const detail = ref("");
const selectedId = ref("");
const edit = ref<{ post?: Post; point?: Point }>({});
const access = computed(() => {
  const current = session?.value;
  return current?.authenticated && current.permissions.includes("operation.read")
    ? String(current.activeWorkspaceId ?? "")
    : "";
});
const query = computed(() => store.filters);
const consumption = computed(() => byKind(store.selected));
const total = computed(() => store.selected.reduce((sum, a) => sum + a.posts, 0));
const numbers = computed(() => interactions.map((key) => ({ key, ...subtotal(store.selected, key) })));
const options = computed(() => [{ value: "", label: "全部账号" }, ...accountOptions(store.accounts)]);
const sortOptions = computed(() => [
  { value: "published", label: "最近发布" },
  ...(store.selected.length === 1 && store.selected[0]?.viewKind ? [{ value: "views", label: "阅读 / 播放优先" }] : []),
  ...interactions.map((value) => ({ value, label: metrics[value] + "优先" })),
]);
const caption = computed(() => {
  const { endDate: end, period } = query.value;
  if (period === "first") return "每条作品从发布日算起的 7 个自然日，需有第 7 天的累计数据";
  if (period === "total") return "按作品最近一次登记的累计值汇总，实际统计日见作品明细";
  return shiftDay(end, period === "week" ? -6 : -29) + " 至 " + end + " 的净变化，缺少期初或期末数据时显示 —";
});

watch(
  () => [access.value, session?.value?.user?.id, session?.value?.permissions.join("|")],
  () => {
    panel.value = "";
    detail.value = "";
    search.value = "";
    edit.value = {};
    store.reset(access.value);
    if (access.value) void store.load();
  },
  { immediate: true }
);
onBeforeUnmount(() => store.reset());

function selectAccount(value: unknown) {
  void store.filter({
    accountId: String(value ?? ""),
    sort: query.value.sort === "views" ? "published" : query.value.sort,
  });
}
function openEntry(post?: Post, point?: Point) {
  edit.value = { ...(post && { post }), ...(point && { point }) };
  panel.value = "entry";
}
function showDetail(groupId: string, postId = "") {
  selectedId.value = postId;
  detail.value = groupId;
}
function resetFilters() {
  search.value = "";
  void store.filter({ accountId: "", keyword: "", newOnly: false, sort: "published" });
}
function changed(date?: string) {
  panel.value = "";
  detail.value = "";
  void store.filter(date && date > query.value.endDate ? { endDate: date } : {});
}
function switchPeriod(value: Period) {
  void store.period(value);
}
</script>

<template>
  <div class="space-y-5 pb-8 text-sm text-studio-text">
    <header class="flex flex-wrap items-center justify-between gap-3">
      <h1 class="text-2xl font-semibold tracking-tight">数据复盘</h1>
      <div v-if="store.accounts.length" class="flex flex-wrap items-center gap-1 sm:gap-2">
        <AppButton type="text" size="small" :icon="History" @click="panel = 'batches'">登记历史</AppButton>
        <template v-if="store.writable && store.accounts.some((a) => a.posts > 0)">
          <AppButton size="small" :icon="Plus" @click="openEntry()">登记粉丝</AppButton>
          <AppButton type="primary" size="small" :icon="Upload" @click="panel = 'import'">导入报表</AppButton>
        </template>
      </div>
    </header>
    <AppAlert v-if="!access" type="warning" message="当前空间未开放运营数据查看权限。" />
    <div v-else-if="store.error" class="flex flex-wrap gap-3">
      <AppAlert class="grow" type="error" :message="store.error" />
      <AppButton @click="resetFilters">重试</AppButton>
    </div>
    <AppWorkspaceLoading v-else-if="!store.data" />
    <div
      v-else-if="!store.accounts.length"
      class="flex min-h-80 flex-col items-center justify-center gap-4 rounded-studioLg border border-studio-line bg-studio-surface p-8 text-center"
    >
      <ChartColumn class="size-10 text-studio-secondary" />
      <h2 class="text-lg font-semibold">先添加一个社交媒体账号</h2>
      <p class="text-studio-secondary">从 Pip Studio 发布并取得有效回执后，就能按作品补录或导入累计指标。</p>
      <RouterLink
        v-if="session?.permissions.includes('account.manage')"
        class="text-studio-blue"
        to="/settings?section=accounts"
        >管理社交媒体账号 →</RouterLink
      >
    </div>
    <template v-else>
      <section class="space-y-3" aria-label="统计范围">
        <div class="flex flex-wrap items-center gap-3">
          <AppSelect
            class="w-full sm:w-60"
            aria-label="筛选账号"
            :value="query.accountId"
            :options="options"
            :disabled="store.loading"
            @change="selectAccount"
          />
          <div class="flex rounded-studioSm bg-studio-muted p-1">
            <button
              v-for="p in periods"
              :key="p.value"
              type="button"
              class="rounded-studioXs px-3 py-1.5 text-xs sm:text-sm"
              :class="p.value === query.period ? 'bg-studio-surface font-medium shadow-sm' : 'text-studio-secondary'"
              :aria-pressed="p.value === query.period"
              :disabled="store.loading"
              @click="switchPeriod(p.value)"
            >
              {{ p.label }}
            </button>
          </div>
          <label class="flex items-center gap-2 whitespace-nowrap text-studio-secondary sm:ml-auto">
            截至
            <AppInput
              type="date"
              aria-label="统计截止日"
              :value="query.endDate"
              min="1990-01-01"
              :max="today()"
              :disabled="store.loading"
              @change="store.filter({ endDate: ($event.target as HTMLInputElement).value })"
            />
          </label>
          <AppButton
            size="icon"
            type="text"
            :loading="store.loading"
            :icon="RefreshCw"
            aria-label="刷新数据"
            @click="store.load()"
          />
        </div>
        <p class="text-xs leading-5 text-studio-secondary">仅本站发布 · {{ caption }} · 北京时间</p>
      </section>
      <section
        aria-label="数据汇总"
        class="overflow-hidden rounded-studioLg border border-studio-line bg-studio-surface"
        :aria-busy="store.loading"
      >
        <div
          v-if="consumption.length"
          class="flex flex-wrap gap-x-8 gap-y-3 border-b border-studio-line bg-gradient-to-r from-studio-muted to-studio-surface px-5 py-4"
        >
          <div v-for="item in consumption" :key="item.kind" class="flex flex-wrap items-baseline gap-2">
            <span>{{ kinds[item.kind] }}{{ store.delta ? "净增" : "次数" }}</span>
            <strong class="text-xl tabular-nums">{{ format(item.value, query.period) }}</strong>
            <span class="text-xs text-studio-secondary">覆盖 {{ item.covered }}/{{ item.posts }}</span>
          </div>
        </div>
        <div class="grid grid-cols-2 gap-4 p-4 sm:grid-cols-5 sm:gap-3 sm:p-5">
          <div>
            <div class="text-studio-secondary">平台作品</div>
            <div class="my-1 text-2xl font-semibold tabular-nums">{{ format(total) }}</div>
            <div class="text-xs text-studio-secondary">
              {{ store.selected.length }} 个账号 · {{ store.data.works.totalCount }} 组
            </div>
          </div>
          <div v-for="item in numbers" :key="item.key" class="min-w-0 sm:border-l sm:border-studio-line sm:pl-5">
            <div class="text-studio-secondary">{{ metrics[item.key] }}{{ store.delta ? "净增" : "" }}</div>
            <div class="my-1 break-all text-2xl font-semibold tabular-nums">{{ format(item.value, query.period) }}</div>
            <div class="text-xs text-studio-secondary">覆盖 {{ item.count }} / {{ total }} 条</div>
          </div>
        </div>
      </section>
      <section class="space-y-3">
        <div class="flex flex-wrap items-center gap-3">
          <div class="mr-auto flex items-center gap-5">
            <button
              v-for="t in ['works', 'accounts'] as const"
              :key="t"
              type="button"
              class="border-b-2 py-2 text-base"
              :class="tab === t ? 'border-studio-primary font-semibold' : 'border-transparent text-studio-secondary'"
              :aria-pressed="tab === t"
              @click="tab = t"
            >
              {{ t === "works" ? "作品表现" : "账号对比" }}
            </button>
          </div>
          <label v-if="store.delta" class="flex items-center gap-2 text-xs text-studio-secondary">
            <AppSwitch
              size="small"
              :checked="query.newOnly"
              :disabled="store.loading"
              @change="store.filter({ newOnly: $event })"
            />仅看本期新发
          </label>
          <form
            class="flex w-full items-center gap-1 sm:w-60"
            @submit.prevent="store.filter({ keyword: search.trim() })"
          >
            <AppInput
              v-model:value="search"
              type="search"
              maxlength="300"
              size="small"
              placeholder="搜索标题、本站发布编号或消息 ID"
              aria-label="搜索作品"
              @input="!search && query.keyword && store.filter({ keyword: '' })"
            />
            <AppButton type="submit" size="small" :icon="Search" aria-label="查找" />
          </form>
          <AppSelect
            v-if="tab === 'works'"
            class="w-36"
            size="small"
            aria-label="作品排序"
            :options="sortOptions"
            :value="query.sort"
            :disabled="store.loading"
            @change="store.filter({ sort: $event as Sort })"
          />
        </div>
        <AccountTable
          v-if="tab === 'accounts'"
          @select="
            selectAccount($event);
            tab = 'works';
          "
        />
        <template v-else-if="store.data.works.records.length">
          <WorkTable :works="store.data.works.records" @detail="showDetail" />
          <AppPagination
            v-if="store.data.works.totalCount > query.size"
            :offset="(query.page - 1) * query.size"
            :limit="query.size"
            :total="store.data.works.totalCount"
            :loading="store.loading"
            @change="store.load({ page: $event / query.size + 1 })"
          />
        </template>
        <div
          v-else
          class="grid min-h-60 place-items-center rounded-studioLg border border-studio-line bg-studio-surface p-6 text-center"
        >
          <div class="space-y-3">
            <h2 class="text-base font-semibold">
              {{ query.keyword || query.newOnly ? "没有符合筛选的作品" : "还没有作品数据" }}
            </h2>
            <p class="text-studio-secondary">
              这里只展示从 Pip Studio 发布并取得有效回执的作品。草稿和交接不计入，导入报表不能新增作品。
            </p>
            <AppButton v-if="query.keyword || query.newOnly || query.accountId" @click="resetFilters"
              >清除筛选</AppButton
            >
          </div>
        </div>
      </section>
    </template>
    <WorkDrawer
      v-if="detail"
      :key="detail"
      :group-id="detail"
      :post-id="selectedId"
      @close="detail = ''"
      @entry="openEntry"
      @changed="changed"
    />
    <EntryDialog v-if="panel === 'entry' && store.writable" v-bind="edit" @close="panel = ''" @saved="changed" />
    <ImportDialog v-if="panel === 'import' && store.writable" @close="panel = ''" @saved="changed" />
    <BatchDrawer v-if="panel === 'batches'" @close="panel = ''" />
  </div>
</template>
