<script setup lang="ts">
import { onBeforeUnmount, ref, watch } from "vue";
import { AppAlert, AppButton, AppInput, AppModal, AppPagination } from "@/shared/ui";
import { analyticsApi, type Post, type Work } from "../api/analytics.api";
import { failure } from "../lib/analytics";
import { useAnalyticsStore } from "../model/analytics.store";
import { appMessage } from "@/shared/lib/notification";

const props = defineProps<{ post: Post; work: Work; split: boolean }>();
const emit = defineEmits<{ close: []; saved: [] }>();
const store = useAnalyticsStore();
const scope = store.scope;
const query = ref("");
const selected = ref("");
const matches = ref<Work[]>([]);
const page = ref(1);
const total = ref(0);
const error = ref("");
const saving = ref(false);
const loading = ref(false);
let search: AbortController | undefined;
async function find(next: number) {
  if (props.split) return;
  search?.abort();
  const request = new AbortController();
  search = request;
  error.value = "";
  selected.value = "";
  loading.value = true;
  try {
    const result = await analyticsApi.overview(
      store.workspaceId,
      { keyword: query.value.trim(), endDate: store.filters.endDate, size: 10, page: next },
      request.signal
    );
    if (scope !== store.scope || request.signal.aborted) return;
    matches.value = result.works.records.filter((work) => work.groupId !== props.work.groupId);
    page.value = next;
    total.value = result.works.totalCount;
  } catch (e) {
    if (!request.signal.aborted) error.value = failure(e);
  } finally {
    if (!request.signal.aborted) loading.value = false;
  }
}
watch(query, () => {
  selected.value = "";
});
void find(1);
onBeforeUnmount(() => search?.abort());
async function save() {
  if (saving.value || !store.writable || scope !== store.scope || (!props.split && !selected.value)) return;
  saving.value = true;
  try {
    await analyticsApi.link(store.workspaceId, props.post, props.split ? null : selected.value);
    if (scope !== store.scope) return;
    appMessage.success(props.split ? "已独立成组" : "已关联同稿作品");
    emit("saved");
  } catch (e) {
    error.value = failure(e);
  } finally {
    saving.value = false;
  }
}
</script>

<template>
  <AppModal
    open
    :title="split ? '将此版本拆出？' : '关联同稿作品'"
    :description="post.title"
    @cancel="!saving && emit('close')"
  >
    <div class="space-y-4">
      <p>
        只移动当前平台版本。原有复盘可在该版本的「历史复盘」中查看。{{
          split ? "拆出后，该版本会独立展示。" : "请选择同一篇内容的其他平台版本。"
        }}
      </p>
      <AppAlert v-if="error" type="error" :message="error" />
      <template v-if="!split">
        <form class="flex gap-2" @submit.prevent="find(1)">
          <AppInput v-model:value="query" maxlength="300" placeholder="输入标题、平台作品 ID 或链接" />
          <AppButton type="submit" :loading="loading">查找</AppButton>
        </form>
        <div class="max-h-72 overflow-auto">
          <label
            v-for="item in matches"
            :key="item.groupId"
            class="flex cursor-pointer gap-3 border-b border-studio-line py-3"
          >
            <input v-model="selected" type="radio" name="target" :value="item.groupId" />
            <span class="min-w-0">
              <span class="block truncate font-medium">{{ item.title }}</span>
              <span class="text-xs text-studio-secondary"
                >{{ item.publishedOn }} ·
                {{ item.versions.map((v) => store.accountMap.get(v.accountId)?.name).join("、") }}</span
              >
            </span>
          </label>
          <p v-if="!matches.length && !loading" class="py-5 text-studio-secondary">没有找到可关联的其他作品。</p>
        </div>
        <AppPagination
          v-if="total > 10"
          :total="total"
          :offset="(page - 1) * 10"
          :limit="10"
          :loading="loading"
          @change="find($event / 10 + 1)"
        />
      </template>
    </div>
    <template #footer>
      <AppButton :disabled="saving" @click="emit('close')">取消</AppButton>
      <AppButton type="primary" :disabled="!split && !selected" :loading="saving" @click="save">{{
        split ? "确认拆分" : "确认关联"
      }}</AppButton>
    </template>
  </AppModal>
</template>
