<script setup lang="ts">
import { computed, defineAsyncComponent, onBeforeUnmount, ref, watch } from "vue";
import { ExternalLink, Link2, Plus, Unlink } from "lucide-vue-next";
import { AppAlert, AppButton, AppDrawer, AppSelect, AppTextarea, AppWorkspaceLoading } from "@/shared/ui";
import { appMessage } from "@/shared/lib/notification";
import { analyticsApi, type Metric, type Point, type Post, type Work } from "../api/analytics.api";
import { useAnalyticsStore } from "../model/analytics.store";
import {
  accountLabel,
  contentTypes,
  failure,
  format,
  keys,
  kinds,
  metrics,
  periods,
  reason,
  sourceLabel,
} from "../lib/analytics";
import GroupDialog from "./GroupDialog.vue";
import ReviewHistory from "./ReviewHistory.vue";

const HistoryChart = defineAsyncComponent(() => import("./HistoryChart.vue"));
const props = defineProps<{ groupId: string; postId: string }>();
const emit = defineEmits<{ close: []; changed: []; entry: [post?: Post, point?: Point] }>();
const store = useAnalyticsStore();
const scope = store.scope;
const { period, endDate } = store.filters;
const label = periods.find((p) => p.value === period)?.label;
const work = ref<Work>();
const postId = ref(props.postId);
const post = computed(() => work.value?.versions.find((p) => p.postId === postId.value) ?? work.value?.versions[0]);
const error = ref("");
const note = ref("");
const saving = ref(false);
const mode = ref<"" | "link" | "split">("");
const points = ref<Point[]>([]);
const metric = ref<Metric>("views");
const more = ref(false);
const loading = ref(false);
const historyError = ref("");
const metricOptions = computed(() => keys.map((key) => ({ value: key, label: metricName(key) })));
const hasPoints = computed(() => points.value.some((row) => row.values[metric.value] != null));
let mounted = true;
let sequence = 0;
onBeforeUnmount(() => {
  mounted = false;
  sequence++;
});

function metricName(key: Metric) {
  return key === "views" && post.value ? kinds[post.value.viewKind] : metrics[key];
}

async function load() {
  try {
    const result = await analyticsApi.detail(store.workspaceId, props.groupId, period, endDate);
    if (!mounted || scope !== store.scope) return;
    work.value = result;
    note.value = result.note ?? "";
  } catch (e) {
    error.value = failure(e);
  }
}
void load();

async function history(reset: boolean) {
  const current = ++sequence;
  if (!post.value) return;
  if (reset) {
    points.value = [];
    more.value = false;
  }
  loading.value = true;
  historyError.value = "";
  try {
    const rows = await analyticsApi.history(
      store.workspaceId,
      post.value.postId,
      endDate,
      points.value.length / 60 + 1
    );
    if (current !== sequence || scope !== store.scope) return;
    points.value = [...points.value, ...rows];
    more.value = rows.length === 60;
  } catch (e) {
    if (current === sequence) historyError.value = failure(e);
  } finally {
    if (current === sequence) loading.value = false;
  }
}
watch(
  () => post.value?.postId,
  () => {
    metric.value = "views";
    void history(true);
  }
);

async function save() {
  if (!work.value || !store.writable || saving.value || scope !== store.scope || !note.value.trim()) return;
  saving.value = true;
  error.value = "";
  try {
    const submitted = note.value.trim();
    const result = await analyticsApi.note(store.workspaceId, work.value, period, endDate, submitted);
    if (scope !== store.scope) return;
    work.value.noteId = result.sourceId;
    work.value.note = submitted;
    appMessage.success("复盘已保存");
    if (store.board) await store.loadBoard();
    else await store.load();
  } catch (e) {
    error.value = failure(e);
  } finally {
    saving.value = false;
  }
}
</script>

<template>
  <AppDrawer open title="作品复盘" width="min(780px,100vw)" class="sm:max-w-none" @close="emit('close')">
    <div class="space-y-5 text-sm text-studio-text">
      <AppAlert v-if="error" type="error" :message="error" />
      <AppWorkspaceLoading v-if="!work && !error" compact />
      <template v-if="work && post">
        <div class="space-y-2">
          <h2 class="break-words text-xl font-semibold">{{ work.title }}</h2>
          <p class="text-xs text-studio-secondary">{{ work.posts }} 个平台版本 · {{ label }} · 截至 {{ endDate }}</p>
          <div class="flex flex-wrap gap-2">
            <AppButton
              v-for="v in work.versions"
              :key="v.postId"
              size="small"
              class="max-w-full"
              :type="v.postId === post.postId ? 'primary' : 'default'"
              @click="postId = v.postId"
            >
              <span class="truncate">{{ accountLabel(store.accountMap.get(v.accountId)) }}</span>
            </AppButton>
          </div>
        </div>
        <section class="space-y-3 rounded-studioMd border border-studio-line p-4">
          <div class="flex flex-wrap items-center justify-between gap-2">
            <div class="min-w-0">
              <h3 class="break-words font-semibold">{{ post.title }}</h3>
              <p class="mt-1 break-all text-xs text-studio-secondary">
                {{ post.publishedOn }}
                {{ store.accountMap.get(post.accountId)?.platformKey === "telegram" ? "频道已发送" : "已公开" }} ·
                {{ contentTypes[post.contentType ?? "unknown"] }} {{ post.category ? " · " + post.category : "" }} ·
                {{ post.sourceType ? sourceLabel(post.sourceType) : "待补数据" }}
                {{ post.externalId ? " · 消息 ID " + post.externalId : "" }}
              </p>
              <p class="mt-1 select-all break-all text-xs text-studio-secondary">本站发布编号 {{ post.postId }}</p>
            </div>
            <a
              v-if="post.originalUrl"
              :href="post.originalUrl"
              target="_blank"
              rel="noopener noreferrer"
              class="flex items-center gap-1 text-xs text-studio-blue"
              >查看原文 <ExternalLink class="size-3.5"
            /></a>
          </div>
          <div class="grid grid-cols-3 gap-4 sm:grid-cols-5">
            <div v-for="key in keys" :key="key">
              <span class="text-xs text-studio-secondary">{{ metricName(key) }}{{ store.delta ? "净增" : "" }}</span>
              <div class="mt-1 break-all text-lg font-semibold tabular-nums">
                {{ format(post.values[key], period) }}
              </div>
            </div>
          </div>
          <p class="text-xs text-studio-secondary">
            {{ reason(post, period, endDate) || "统计至 " + post.endOn }}
            <span v-if="post.baseOn"> · 期初基准 {{ post.baseOn }}</span>
            <span v-if="period !== 'total' && post.observedOn"> · 最近登记 {{ post.observedOn }}</span>
          </p>
          <div v-if="store.writable" class="flex flex-wrap gap-2">
            <AppButton size="small" :icon="Plus" @click="emit('entry', post)">补录数据</AppButton>
            <AppButton size="small" type="text" :icon="Link2" @click="mode = 'link'">关联同稿</AppButton>
            <AppButton
              v-if="work.posts > 1 || work.contentItemId"
              size="small"
              type="text"
              :icon="Unlink"
              @click="mode = 'split'"
              >拆出版本</AppButton
            >
          </div>
        </section>
        <section class="space-y-3">
          <div class="flex flex-wrap items-center justify-between gap-2">
            <h3 class="text-base font-semibold">复盘记录</h3>
            <AppButton
              v-if="store.writable"
              size="small"
              type="primary"
              :disabled="!note.trim() || note.trim() === work.note"
              :loading="saving"
              @click="save"
              >保存复盘</AppButton
            >
          </div>
          <AppTextarea
            v-if="store.writable"
            v-model:value="note"
            :rows="3"
            maxlength="2000"
            aria-label="复盘记录"
            :disabled="saving"
            placeholder="哪个版本表现好？下次准备改什么？"
          />
          <p v-else class="whitespace-pre-wrap">{{ work.note ?? "暂无复盘" }}</p>
          <p class="text-xs text-studio-secondary">同组版本共享复盘，保存时一并记录当前统计周期与各平台数据。</p>
          <ReviewHistory :key="post.postId" :post="post" :latest-id="work.noteId" />
        </section>
        <section class="space-y-3">
          <div class="flex items-center justify-between gap-3">
            <h3 class="text-base font-semibold">累计趋势</h3>
            <AppSelect
              v-model:value="metric"
              aria-label="趋势指标"
              size="small"
              class="w-32"
              :options="metricOptions"
            />
          </div>
          <AppAlert v-if="historyError" type="error" :message="historyError" />
          <HistoryChart
            v-if="hasPoints && points.length > 1"
            :points="points"
            :metric="metric"
            :label="metricName(metric)"
          />
          <p class="text-xs text-studio-secondary">
            {{
              points.length <= 1
                ? "至少登记两天的数据后可看趋势。"
                : hasPoints
                  ? "仅连接相邻统计日，缺失日期留空。"
                  : "这项指标暂无可用数据。"
            }}
          </p>
          <div class="max-h-72 overflow-auto">
            <table class="w-full whitespace-nowrap text-right text-xs tabular-nums">
              <thead class="sticky top-0 bg-studio-muted">
                <tr>
                  <th class="p-2 text-left">统计日</th>
                  <th v-for="key in keys" :key="key" class="p-2">{{ metricName(key) }}</th>
                  <th v-if="store.writable" class="p-2">操作</th>
                </tr>
              </thead>
              <tbody>
                <tr v-for="point in points" :key="point.date" class="border-b border-studio-line">
                  <td class="p-2 text-left">
                    {{ point.date }}
                    <div class="text-studio-secondary">{{ sourceLabel(point.sourceType) }}</div>
                  </td>
                  <td v-for="key in keys" :key="key" class="p-2">{{ format(point.values[key]) }}</td>
                  <td v-if="store.writable">
                    <AppButton type="link" size="small" @click="emit('entry', post, point)">修订</AppButton>
                  </td>
                </tr>
              </tbody>
            </table>
          </div>
          <AppButton v-if="more" :loading="loading" size="small" @click="history(false)">更早的记录</AppButton>
        </section>
        <GroupDialog
          v-if="mode"
          :post="post"
          :work="work"
          :split="mode === 'split'"
          @close="mode = ''"
          @saved="emit('changed')"
        />
      </template>
    </div>
  </AppDrawer>
</template>
