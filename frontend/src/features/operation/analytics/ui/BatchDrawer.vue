<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from "vue";
import { AppAlert, AppButton, AppDrawer, AppModal, AppPagination, AppSelect, AppWorkspaceLoading } from "@/shared/ui";
import { appMessage } from "@/shared/lib/notification";
import { analyticsApi, type Batch, type Page } from "../api/analytics.api";
import { useAnalyticsStore } from "../model/analytics.store";
import { accountLabel, accountOptions, failure, sourceLabel } from "../lib/analytics";
defineEmits<{ close: [] }>();
const store = useAnalyticsStore();
const scope = store.scope;
const accountId = ref(store.filters.accountId);
const options = computed(() => [{ value: "", label: "全部账号" }, ...accountOptions(store.accounts)]);
const page = ref(1);
const data = ref<Page<Batch>>();
const undo = ref<Batch>();
const loading = ref(false);
const busy = ref(false);
const error = ref("");
let request = 0;
onBeforeUnmount(() => {
  request++;
});

async function load() {
  const current = ++request;
  error.value = "";
  loading.value = true;
  try {
    const result = await analyticsApi.batches(store.workspaceId, accountId.value, page.value);
    if (scope === store.scope && request === current) data.value = result;
  } catch (e) {
    if (request === current) {
      error.value = failure(e);
      data.value = undefined;
    }
  } finally {
    if (request === current) loading.value = false;
  }
}

watch([accountId, page], load, { immediate: true });
async function revoke() {
  if (!undo.value || busy.value || scope !== store.scope || !store.writable) return;
  busy.value = true;
  try {
    await analyticsApi.undo(store.workspaceId, undo.value.sourceId);
    if (scope !== store.scope) return;
    appMessage.success("已撤销本次登记");
    await Promise.all([load(), store.load()]);
  } catch (e) {
    error.value = failure(e);
  } finally {
    busy.value = false;
    undo.value = undefined;
  }
}
</script>

<template>
  <AppDrawer open class="sm:max-w-none" width="min(560px, 100vw)" title="登记历史" @close="$emit('close')">
    <div class="space-y-4 text-sm">
      <AppSelect v-model:value="accountId" aria-label="历史账号" :options="options" @change="page = 1" />
      <AppAlert v-if="error" type="error" :message="error" />
      <AppWorkspaceLoading v-if="loading && !data" compact />
      <p v-else-if="!data?.records.length" class="py-8 text-center text-studio-secondary">暂无登记历史</p>
      <div
        v-for="batch in data?.records"
        :key="batch.sourceId"
        class="flex items-center justify-between gap-3 border-b border-studio-line pb-4"
      >
        <div class="min-w-0">
          <p class="truncate font-medium">{{ accountLabel(store.accountMap.get(batch.accountId)) }}</p>
          <p class="my-1 text-studio-secondary">{{ sourceLabel(batch.sourceType) }} · {{ batch.count }} 条记录</p>
          <p class="text-xs text-studio-secondary">{{ batch.createdAt.replace("T", " ").slice(0, 19) }}</p>
        </div>
        <span v-if="batch.status === 'revoked'" class="text-xs text-studio-secondary">已撤销</span>
        <AppButton v-else-if="store.writable" size="small" :disabled="busy || loading" @click="undo = batch"
          >撤销</AppButton
        >
      </div>
      <AppPagination
        v-if="data && data.totalCount > 20"
        :total="data.totalCount"
        :offset="(page - 1) * 20"
        :loading="loading"
        @change="page = $event / 20 + 1"
      />
    </div>
  </AppDrawer>
  <AppModal
    v-if="undo"
    open
    size="sm"
    title="撤销这次登记？"
    description="请核对账号和受影响的记录数。"
    :confirm-loading="busy"
    ok-text="确认撤销"
    @cancel="!busy && (undo = undefined)"
    @ok="revoke"
  >
    {{ accountLabel(store.accountMap.get(undo.accountId)) }} 的这批
    {{ undo.count }} 条记录将退出统计。同日有旧版本时会恢复旧值，后续其他批次继续生效。
  </AppModal>
</template>
