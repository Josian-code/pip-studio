import { computed, onMounted, ref } from "vue";
import { useRoute, useRouter } from "vue-router";
import {
  getAdminPlatform,
  getAdminPlatformRunSummary,
  getAdminPlatformUserSummary,
  listAdminChannels,
  previewAdminPlatformChange,
  updateAdminPlatform,
  type AdminChangePreview,
  type AdminChannel,
  type AdminPlatform,
  type AdminPlatformCreatePayload,
  type AdminPlatformUpdatePayload,
} from "../../api";
import type { AppDataTableColumn } from "@/shared/ui";

export function useAdminPlatformDetailRuntime() {
const route = useRoute();
const router = useRouter();
const platformKey = computed(() => decodeURIComponent(String(route.params["platformKey"] || "")));
const platform = ref<AdminPlatform | null>(null);
const channels = ref<AdminChannel[]>([]);
const channelTotal = ref(0);
const channelOffset = ref(0);
const channelLimit = 30;
const runSummary = ref<Record<string, unknown> | null>(null);
const userSummary = ref<Record<string, unknown> | null>(null);
const loading = ref(true);
const error = ref("");
const editorOpen = ref(false);
const editorError = ref("");
const editorLoading = ref(false);
const previewOpen = ref(false);
const previewLoading = ref(false);
const previewError = ref("");
const preview = ref<AdminChangePreview | null>(null);
const pendingPayload = ref<AdminPlatformUpdatePayload | null>(null);

const channelColumns: AppDataTableColumn[] = [
  { key: "channelName", title: "渠道", minWidth: 220 },
  { key: "capability", title: "能力", width: 110 },
  { key: "collectMode", title: "采集", width: 90 },
  { key: "lifecycleStatus", title: "生命周期", width: 110 },
  { key: "collectable", title: "执行", width: 90 },
  { key: "lastSuccessTime", title: "最近成功", width: 160 },
  { key: "action", title: "操作", width: 80, align: "right" },
];

function capability(channel: AdminChannel) { if (channel.hotlistEnabled && channel.subscriptionEnabled) return "双能力"; if (channel.hotlistEnabled) return "仅热榜"; if (channel.subscriptionEnabled) return "仅订阅"; return "未启用"; }
function openChannel(channel: AdminChannel) { void router.push({ path: `/admin/inspiration/news/channels/${channel.channelId}`, query: route.query }); }
function summaryValue(summary: Record<string, unknown> | null, key: string) { return summary?.[key]; }

function openEdit() {
  editorError.value = "";
  editorOpen.value = true;
}

async function submitPlatform(payload: AdminPlatformCreatePayload | AdminPlatformUpdatePayload) {
  editorError.value = "";
  editorLoading.value = true;
  try {
    const updatePayload = payload as AdminPlatformUpdatePayload;
    pendingPayload.value = updatePayload;
    previewError.value = "";
    previewOpen.value = true;
    previewLoading.value = true;
    preview.value = await previewAdminPlatformChange(updatePayload);
  } catch (reason) {
    const message = reason instanceof Error ? reason.message : "平台变更预览失败";
    if (previewOpen.value) previewError.value = message;
    else editorError.value = message;
  } finally {
    editorLoading.value = false;
    previewLoading.value = false;
  }
}

function cancelPreview() {
  if (previewLoading.value) return;
  previewOpen.value = false;
  preview.value = null;
  pendingPayload.value = null;
}

async function confirmPreview() {
  if (!preview.value || !pendingPayload.value) return;
  previewLoading.value = true;
  previewError.value = "";
  try {
    platform.value = await updateAdminPlatform({ ...pendingPayload.value, previewToken: preview.value.previewToken });
    cancelPreview();
    editorOpen.value = false;
    await load();
  } catch (reason) {
    previewError.value = reason instanceof Error ? reason.message : "平台更新失败";
  } finally {
    previewLoading.value = false;
  }
}

async function load() {
  loading.value = true;
  error.value = "";
  try {
    const [platformResult, channelResult, runResult, userResult] = await Promise.all([
      getAdminPlatform(platformKey.value),
      listAdminChannels({ platformKey: platformKey.value, limit: channelLimit, offset: channelOffset.value }),
      getAdminPlatformRunSummary(platformKey.value),
      getAdminPlatformUserSummary(platformKey.value),
    ]);
    platform.value = platformResult;
    channels.value = channelResult.records || [];
    channelTotal.value = channelResult.totalCount || 0;
    runSummary.value = runResult;
    userSummary.value = userResult;
  } catch (reason) {
    error.value = reason instanceof Error ? reason.message : "平台详情加载失败";
  } finally {
    loading.value = false;
  }
}

function changeChannelPage(nextOffset: number) {
  channelOffset.value = nextOffset;
  void load();
}

onMounted(load);
  return {
    route,
    router,
    platformKey,
    platform,
    channels,
    channelTotal,
    channelOffset,
    channelLimit,
    runSummary,
    userSummary,
    loading,
    error,
    editorOpen,
    editorError,
    editorLoading,
    previewOpen,
    previewLoading,
    previewError,
    preview,
    pendingPayload,
    capability,
    openChannel,
    summaryValue,
    openEdit,
    submitPlatform,
    cancelPreview,
    confirmPreview,
    load,
    changeChannelPage,
    channelColumns,
  };
}

