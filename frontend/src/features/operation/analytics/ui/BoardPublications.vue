<script setup lang="ts">
import { onBeforeUnmount, ref, shallowRef } from "vue";
import { ChevronRight } from "lucide-vue-next";
import { AppDrawer, AppButton, AppAlert, AppPagination, AppWorkspaceLoading } from "@/shared/ui";
import { analyticsApi, type Page, type Publication, type Drill } from "../api/analytics.api";
import { accountLabel, contentTypes, failure, format, interactions, kinds, metrics } from "../lib/analytics";
import { useAnalyticsStore } from "../model/analytics.store";

const props = defineProps<{ title: string; query: Drill; open: boolean }>();
defineEmits<{ close: []; select: [item: Publication] }>();
const store = useAnalyticsStore();
const data = shallowRef<Page<Publication>>();
const error = ref("");
const loading = ref(false);
const page = ref(1);
let pending: AbortController | undefined;
async function load(next: number) {
  if (!store.board) return;
  pending?.abort();
  const request = new AbortController();
  pending = request;
  error.value = "";
  loading.value = true;
  try {
    const result = await analyticsApi.publications(
      store.workspaceId,
      store.board.endDate,
      props.query,
      next,
      request.signal
    );
    if (request.signal.aborted) return;
    if (!result.records.length && next > 1) return void load(1);
    data.value = result;
    page.value = next;
  } catch (e) {
    if (!request.signal.aborted) error.value = failure(e);
  } finally {
    if (pending === request) loading.value = false;
  }
}
void load(1);
onBeforeUnmount(() => pending?.abort());
</script>
<template>
  <AppDrawer
    :open="open"
    :title="title + ' · 发布明细'"
    width="min(720px,100vw)"
    class="sm:max-w-none"
    @close="$emit('close')"
  >
    <div v-if="error" class="flex flex-wrap gap-2">
      <AppAlert type="error" :message="error" /><AppButton @click="load(page)">重试</AppButton>
    </div>
    <AppWorkspaceLoading v-else-if="!data" />
    <template v-else>
      <p class="mb-3 text-xs text-studio-secondary">
        共 {{ format(data.totalCount) }} 条 · 指标取截至 {{ store.range.endDate }} 最近一次登记的累计值
      </p>
      <button
        v-for="item in data.records"
        :key="item.postId"
        type="button"
        class="flex w-full items-center gap-3 border-b border-studio-line py-4 text-left text-sm hover:bg-studio-muted"
        @click="$emit('select', item)"
      >
        <span class="min-w-0 flex-1">
          <span class="block break-all text-xs leading-5 text-studio-secondary"
            >{{ item.publishedOn }} 发布 · {{ accountLabel(store.accountMap.get(item.accountId)) }} ·
            {{ contentTypes[item.contentType] }} · {{ item.category }}</span
          >
          <strong class="my-2 block break-all font-medium">{{ item.title }}</strong>
          <span class="flex flex-wrap gap-x-4 gap-y-1 text-xs tabular-nums">
            <span>{{ kinds[item.viewKind] }} {{ format(item.values.views) }}</span>
            <span v-for="key in interactions" :key="key">{{ metrics[key] }} {{ format(item.values[key]) }}</span>
            <span v-if="!item.observedOn" class="text-studio-secondary">待补数据</span>
            <span v-else-if="item.observedOn !== store.range.endDate" class="text-studio-secondary"
              >统计于 {{ item.observedOn }}</span
            >
          </span>
        </span>
        <ChevronRight class="size-4 shrink-0 text-studio-secondary" />
      </button>
    </template>
    <template v-if="data && data.totalCount > 20" #footer>
      <AppPagination
        :offset="(page - 1) * 20"
        :limit="20"
        :total="data.totalCount"
        :loading="loading"
        @change="load($event / 20 + 1)"
      />
    </template>
  </AppDrawer>
</template>
