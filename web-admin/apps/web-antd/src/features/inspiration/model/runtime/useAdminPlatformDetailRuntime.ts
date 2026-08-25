import { computed, onMounted, ref } from "vue";
import { useRoute, useRouter } from "vue-router";
import {
  getAdminPlatform,
  getAdminPlatformRunSummary,
  getAdminPlatformUserSummary,
  listAdminChannels,
  updateAdminPlatform,
  type AdminChannel,
  type AdminPlatform,
  type AdminPlatformCreatePayload,
  type AdminPlatformUpdatePayload,
} from "../../api";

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
    platform.value = await updateAdminPlatform(payload as AdminPlatformUpdatePayload);
    editorOpen.value = false;
    await load();
  } catch (reason) {
    editorError.value = reason instanceof Error ? reason.message : "平台保存失败";
  } finally {
    editorLoading.value = false;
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
    capability,
    openChannel,
    summaryValue,
    openEdit,
    submitPlatform,
    load,
    changeChannelPage,
  };
}
