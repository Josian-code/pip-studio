<script setup lang="ts">
import { onBeforeUnmount, ref, watch } from "vue";
import { History } from "lucide-vue-next";
import { AppAlert, AppButton } from "@/shared/ui";
import { analyticsApi, type Post, type Review } from "../api/analytics.api";
import { useAnalyticsStore } from "../model/analytics.store";
import { failure, format, keys, kinds, metrics, periods } from "../lib/analytics";

const props = defineProps<{ post: Post; latestId: string | null }>();
const store = useAnalyticsStore();
const scope = store.scope;
const open = ref(false);
const rows = ref<Review[]>([]);
const more = ref(false);
const loading = ref(false);
const error = ref("");
let request: AbortController | undefined;

async function load(reset = false) {
  request?.abort();
  const next = new AbortController();
  request = next;
  if (reset) {
    rows.value = [];
    more.value = false;
  }
  error.value = "";
  loading.value = true;
  try {
    const result = await analyticsApi.reviews(
      store.workspaceId,
      props.post.postId,
      rows.value.length / 20 + 1,
      next.signal
    );
    if (next.signal.aborted || store.scope !== scope) return;
    rows.value = [...rows.value, ...result];
    more.value = result.length === 20;
  } catch (e) {
    if (!next.signal.aborted) error.value = failure(e);
  } finally {
    if (!next.signal.aborted) loading.value = false;
  }
}
watch([open, () => props.latestId], () => {
  if (open.value) void load(true);
  else request?.abort();
});
onBeforeUnmount(() => request?.abort());
</script>

<template>
  <div class="space-y-2">
    <AppButton type="link" size="small" :icon="History" :aria-expanded="open" @click="open = !open">{{
      open ? "收起历史复盘" : "历史复盘"
    }}</AppButton>
    <div v-if="open" class="max-h-72 space-y-3 overflow-y-auto rounded-studioMd bg-studio-muted p-3 text-xs">
      <p class="text-studio-secondary">
        这里保留该版本参与复盘时的数据，包括调整同稿关联前的记录。后续修订和撤销不会改写历史。
      </p>
      <AppAlert v-if="error" type="error" :message="error" />
      <p v-else-if="!rows.length">{{ loading ? "正在加载…" : "该版本还没有复盘记录。" }}</p>
      <div v-for="row in rows" :key="row.noteId" class="space-y-2 border-t border-studio-line pt-3">
        <p class="text-studio-secondary">
          {{ row.createdAt.replace("T", " ").slice(0, 16) }} 保存 ·
          {{ periods.find((item) => item.value === row.period)?.label }} · 截至 {{ row.endDate }}
        </p>
        <p class="whitespace-pre-wrap break-words text-sm">{{ row.text }}</p>
        <div class="flex flex-wrap gap-x-4 gap-y-1 tabular-nums">
          <span v-for="key in keys" :key="key"
            >{{ key === "views" ? kinds[post.viewKind] : metrics[key] }} {{ format(row.values[key], row.period) }}</span
          >
        </div>
      </div>
      <AppButton v-if="more || error" size="small" :loading="loading" @click="load()">{{
        error ? "重试" : "更早的复盘"
      }}</AppButton>
    </div>
  </div>
</template>
