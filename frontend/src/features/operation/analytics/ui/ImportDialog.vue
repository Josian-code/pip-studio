<script setup lang="ts">
import { useTaskFeedStore } from "@/features/execution/task";
import { computed, onBeforeUnmount, ref, watch } from "vue";
import { Download, FileSpreadsheet } from "lucide-vue-next";
import { AppAlert, AppButton, AppInput, AppModal, AppPagination, AppSelect } from "@/shared/ui";
import { appMessage } from "@/shared/lib/notification";
import { analyticsApi, type ImportTask, type Preview } from "../api/analytics.api";
import { useAnalyticsStore } from "../model/analytics.store";
import { accountOptions, contentTypes, failure, format, keys, kinds, metrics, today } from "../lib/analytics";

const store = useAnalyticsStore();
const emit = defineEmits<{ close: []; saved: [date?: string] }>();
const scope = store.scope;
const candidates = store.accounts.filter((a) => a.posts > 0);
const accountId = ref(
  candidates.find((a) => a.accountId === store.filters.accountId)?.accountId ?? candidates[0]?.accountId ?? ""
);
const account = computed(() => store.accountMap.get(accountId.value));
const date = ref(store.filters.endDate);
const file = ref<File>();
const picker = ref<HTMLInputElement>();
const preview = ref<Preview>();
const busy = ref(false);
const task = ref<ImportTask>();
const taskFeed = useTaskFeedStore();
const error = ref("");
const offset = ref(0);
const onlyProblems = ref(false);
const rows = computed(() => preview.value?.rows.filter((r) => !onlyProblems.value || r.action === "error") ?? []);
const labels = { create: "新增", update: "修订", duplicate: "重复", error: "需修正" };
let controller: AbortController | undefined;
let timer: ReturnType<typeof setTimeout> | undefined;
let mounted = true;
onBeforeUnmount(() => {
  mounted = false;
  controller?.abort();
  clearTimeout(timer);
});

function download() {
  const header = "本站发布编号,平台作品ID,统计日,累计次数,点赞,评论,分享,收藏,粉丝总数,作品主题";
  const blob = new Blob(["\uFEFF", header, "\r\n"], { type: "text/csv;charset=utf-8" });
  const link = document.createElement("a");
  link.href = URL.createObjectURL(blob);
  link.download = "运营累计数据模板.csv";
  link.click();
  setTimeout(() => URL.revokeObjectURL(link.href), 1000);
}

async function parse() {
  controller?.abort();
  error.value = "";
  preview.value = undefined;
  onlyProblems.value = false;
  offset.value = 0;
  if (!account.value || !file.value || !date.value || store.scope !== scope) return;
  const request = new AbortController();
  controller = request;
  busy.value = true;
  try {
    const data = await analyticsApi.preview(store.workspaceId, account.value, date.value, file.value, request.signal);
    if (controller === request && mounted && scope === store.scope) preview.value = data;
  } catch (e) {
    if (controller === request) error.value = failure(e);
  } finally {
    if (controller === request) busy.value = false;
  }
}
watch([date, accountId], parse);
function choose(event: Event) {
  const input = event.target as HTMLInputElement;
  if (!input.files?.[0]) return;
  file.value = input.files[0];
  input.value = "";
  void parse();
}

async function poll() {
  if (!task.value || scope !== store.scope || !mounted) return;
  try {
    const current = await analyticsApi.status(store.workspaceId, task.value.jobId);
    if (scope !== store.scope || !mounted) return;
    if (task.value?.status !== current.status) taskFeed.changed(store.workspaceId);
    task.value = current;
    if (current.status === "completed") {
      appMessage.success(current.message);
      const last = preview.value?.rows.reduce((latest, row) => (row.date && row.date > latest ? row.date : latest), "");
      emit("saved", last);
    } else if (["queued", "running"].includes(current.status)) {
      timer = setTimeout(poll, 1500);
    } else {
      error.value = current.message || "导入中止，请重新预览";
    }
  } catch (e) {
    error.value = failure(e);
  }
}
async function confirm() {
  if (busy.value || !preview.value?.token || !store.writable || scope !== store.scope) return;
  busy.value = true;
  error.value = "";
  try {
    const workspaceId = store.workspaceId;
    const accepted = await analyticsApi.confirm(workspaceId, accountId.value, preview.value.token);
    if (accepted.jobId) taskFeed.changed(workspaceId);
    if (!mounted || scope !== store.scope) return;
    task.value = accepted;
    void poll();
  } catch (e) {
    error.value = failure(e);
  } finally {
    busy.value = false;
  }
}
</script>

<template>
  <AppModal
    open
    size="xl"
    title="导入报表"
    description="每次选择一个账号的累计报表。支持 UTF-8 CSV 或单工作表 XLSX，最多 2 MB、1,000 行。"
    :closable="!busy"
    :mask-closable="!busy"
    @cancel="!busy && emit('close')"
  >
    <div class="space-y-4">
      <AppAlert v-if="error" type="error" :message="error" />
      <div v-if="task" class="space-y-3 py-6">
        <p role="status">{{ task.message }}</p>
        <RouterLink class="text-studio-blue" :to="{ path: '/tasks/detail', query: { jobId: task.jobId } }"
          >在任务中心查看进度 →</RouterLink
        >
      </div>
      <template v-else>
        <div class="grid gap-4 sm:grid-cols-2">
          <label class="grid min-w-0 gap-2"
            >平台账号<AppSelect v-model:value="accountId" :options="accountOptions(candidates)" :disabled="busy"
          /></label>
          <label class="grid gap-2"
            >默认统计日（报表无统计日列时使用）<AppInput
              v-model:value="date"
              type="date"
              min="1990-01-01"
              :max="today()"
              :disabled="busy"
          /></label>
        </div>
        <div
          class="flex flex-wrap items-center gap-3 rounded-studioMd border border-dashed border-studio-lineStrong p-4"
        >
          <input ref="picker" hidden type="file" accept=".csv,.xlsx" aria-label="报表文件" @change="choose" />
          <AppButton :icon="FileSpreadsheet" :loading="busy" @click="picker?.click()">{{
            file ? "重新选择" : "选择报表"
          }}</AppButton>
          <span class="min-w-0 flex-1 truncate">{{ file?.name ?? "尚未选择文件" }}</span>
          <AppButton type="link" :icon="Download" @click="download">下载模板</AppButton>
        </div>
        <p class="text-xs leading-5 text-studio-secondary">
          只给本站发布的作品补数。请从作品详情复制「本站发布编号」，按文本保存。Telegram
          也可在「平台作品ID」填首条消息编号。
          填写统计日与累计指标，日期用年-月-日。粉丝总数可单独填一行。未匹配到发送回执的记录无法导入。
        </p>
        <template v-if="preview">
          <div class="flex flex-wrap items-center gap-3">
            <b>待导入 {{ preview.accepted }} 行</b>
            <span>跳过 {{ preview.duplicate }} 行</span>
            <span :class="{ 'text-studio-red': preview.invalid }">需修正 {{ preview.invalid }} 行</span>
            <AppButton
              v-if="preview.invalid"
              size="small"
              @click="
                onlyProblems = !onlyProblems;
                offset = 0;
              "
              >{{ onlyProblems ? "查看全部" : "只看错误" }}</AppButton
            >
          </div>
          <p v-if="preview.ignored.length" class="break-all text-xs text-studio-secondary">
            以下列将忽略：{{ preview.ignored.join("、") }}
          </p>
          <div class="max-h-64 overflow-auto rounded-studioSm border border-studio-line">
            <table class="w-full text-left text-xs">
              <thead class="sticky top-0 bg-studio-muted">
                <tr>
                  <th>行号</th>
                  <th>作品 / 统计日</th>
                  <th v-for="key in keys" :key="key">{{ metrics[key] }}</th>
                  <th>粉丝</th>
                  <th>处理方式</th>
                </tr>
              </thead>
              <tbody>
                <tr
                  v-for="row in rows.slice(offset, offset + 30)"
                  :key="row.number"
                  class="border-t border-studio-line"
                >
                  <td>{{ row.number }}</td>
                  <td>
                    <span class="block max-w-48 truncate" :title="row.title ?? ''">{{ row.title ?? "账号粉丝" }}</span
                    ><span class="text-studio-secondary">{{ row.date }}</span>
                    <span v-if="row.contentType || row.category" class="block max-w-48 break-all">{{
                      [contentTypes[row.contentType ?? ""], row.category].filter(Boolean).join(" · ")
                    }}</span>
                  </td>
                  <td v-for="key in keys" :key="key">
                    {{ format(row.values?.[key])
                    }}<span v-if="key === 'views' && row.viewKind" class="ml-1 text-studio-secondary">{{
                      kinds[row.viewKind]
                    }}</span>
                  </td>
                  <td>{{ format(row.followers) }}</td>
                  <td class="min-w-36" :class="row.action === 'error' ? 'text-studio-red' : 'text-studio-secondary'">
                    {{ labels[row.action] }} · {{ row.message }}
                  </td>
                </tr>
              </tbody>
            </table>
          </div>
          <AppPagination
            v-if="rows.length > 30"
            :total="rows.length"
            :limit="30"
            :offset="offset"
            @change="offset = $event"
          />
          <p v-if="preview.invalid" class="text-studio-red">请修正错误行后重新选择文件。当前预览还没有写入任何数据。</p>
          <p v-else-if="!preview.accepted">全部记录都已存在，无需重复导入。</p>
        </template>
      </template>
    </div>
    <template #footer>
      <AppButton :disabled="busy" @click="emit('close')">{{ task ? "关闭" : "取消" }}</AppButton>
      <AppButton v-if="!task" type="primary" :loading="busy" :disabled="!preview?.token" @click="confirm"
        >确认导入</AppButton
      >
      <AppButton
        v-else-if="error"
        @click="
          task = undefined;
          parse();
        "
        >重新预览</AppButton
      >
    </template>
  </AppModal>
</template>

<style scoped>
th,
td {
  padding: 10px 8px;
  white-space: nowrap;
}

td:last-child {
  white-space: normal;
}
</style>
