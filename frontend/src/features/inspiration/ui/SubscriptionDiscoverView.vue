<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from "vue";
import { useRoute, useRouter } from "vue-router";
import {
  ArrowLeft,
  BookOpenText,
  Check,
  ChevronRight,
  CirclePlus,
  Eye,
  FileUp,
  Globe2,
  HelpCircle,
  Image as ImageIcon,
  LoaderCircle,
  MessageCircle,
  Music2,
  Rss,
  Search,
  Settings2,
  Users,
  Video,
  WandSparkles,
  Wrench,
} from "lucide-vue-next";

import { getJobDetail } from "@/features/execution";
import {
  AppAlert,
  AppButton,
  AppEmpty,
  AppInput,
  AppInputPassword,
  AppModal,
  AppSegmented,
  AppSelect,
  AppTooltip,
} from "@/shared/ui";
import { appMessage as message } from "@/shared/lib/notification";
import { PlatformAvatar } from "@/entities/platform";
import {
  inspirationDiscoverPath,
  inspirationPath,
  normalizeInspirationRoute,
  routeTypeForSubscription,
  subscriptionTypeForRoute,
} from "../model/route-state";
import { useInspirationStore } from "../model/inspiration.store";
import { useInfiniteScrollLoader } from "../model/useInfiniteScrollLoader";
import {
  createHtmlInspirationSubscription,
  importInspirationOpml,
  previewInspirationDiscoveryChannel,
  previewHtmlInspirationSubscription,
  previewInspirationOpml,
  recognizeInspirationSubscriptionSource,
} from "../api";
import {
  buildSubscriptionTemplateFields as templateFields,
  subscriptionTemplateFieldHelp as templateFieldHelp,
  subscriptionTemplateInputId as templateFieldInputId,
  subscriptionTemplateParameterError as templateParameterError,
  subscriptionTemplateServerPrerequisite as templateServerPrerequisite,
} from "../lib/subscription-template";
import { subscriptionChannelDescription } from "../lib/subscription-channel-description";
import {
  formatInspirationFeedTime,
  inspirationMediaPosterUrl,
  inspirationMediaUrl,
} from "../model/feed-presentation";
import type {
  InspirationContentType,
  InspirationDiscoveryChannel,
  InspirationDiscoveryMode,
  InspirationDiscoveryPlatform,
  InspirationHtmlSubscriptionPreview,
  InspirationOpmlPreview,
  InspirationSourceRecognition,
  InspirationSubscriptionItem,
} from "../api";

const route = useRoute();
const router = useRouter();
const inspirationStore = useInspirationStore();

const routeState = computed(() => normalizeInspirationRoute(route.query, route.path));
const discoveryMode = computed<InspirationDiscoveryMode>(
  () => routeState.value.discoverMode || "popular"
);
const subscriptionType = computed(() => subscriptionTypeForRoute(routeState.value.type));
const searchKeyword = ref("");
const subscribeModalOpen = ref(false);
const subscribeType = ref<InspirationContentType>("article");
const subscribeChannel = ref<InspirationDiscoveryChannel | null>(null);
const subscribePreviewItems = ref<InspirationSubscriptionItem[]>([]);
const subscribePreviewLoading = ref(false);
const subscribePreviewError = ref("");
type AddRssStep = "source" | "feed" | "template" | "opml" | "html" | "complete";
const addRssModalOpen = ref(false);
const addRssStep = ref<AddRssStep>("source");
const addRssUrl = ref("");
const addRssName = ref("");
const addRssType = ref<InspirationContentType>("article");
const addRssLoading = ref(false);
const addRssError = ref("");
const sourceRecognition = ref<InspirationSourceRecognition | null>(null);
const templateChannel = ref<InspirationDiscoveryChannel | null>(null);
const templateType = ref<InspirationContentType>("article");
const templateValues = ref<Record<string, string>>({});
const templateCreating = ref(false);
const templateError = ref("");
const opmlInputRef = ref<HTMLInputElement | null>(null);
const opmlFile = ref<File | null>(null);
const opmlPreview = ref<InspirationOpmlPreview | null>(null);
const opmlSelectedKeys = ref<string[]>([]);
const opmlKeyword = ref("");
const opmlVisibleLimit = ref(200);
const htmlPreview = ref<InspirationHtmlSubscriptionPreview | null>(null);
const htmlItemSelector = ref("");
const htmlTitleSelector = ref("");
const htmlLinkSelector = ref("");
const htmlLinkAttribute = ref("href");
const htmlSummarySelector = ref("");
const htmlPublishedTimeSelector = ref("");
const htmlPublishedTimeAttribute = ref("");
const htmlImageSelector = ref("");
const htmlImageAttribute = ref("");
const completionMessage = ref("");
const opmlImportStatus = ref("");
const followOperatingChannelId = ref("");
let opmlImportPollTimer = 0;
let opmlImportPollSequence = 0;

const TYPE_OPTIONS = [
  { icon: BookOpenText, label: "文章", value: "article" },
  { icon: MessageCircle, label: "社交媒体", value: "social" },
  { icon: ImageIcon, label: "图片", value: "image" },
  { icon: Music2, label: "音乐", value: "audio" },
  { icon: Video, label: "视频", value: "video" },
];
const DISCOVERY_MODE_OPTIONS = [
  { label: "高热", value: "popular" },
  { label: "分类", value: "category" },
];
const selectedPlatform = computed(() =>
  inspirationStore.discoveryPlatforms.find(
    (item) => String(item.platformId) === String(routeState.value.platformId || "")
  )
);
const showCategoryDirectory = computed(
  () => discoveryMode.value === "category" && !routeState.value.subscriptionTypeKey
);
const showPlatforms = computed(
  () =>
    discoveryMode.value !== "platform" &&
    discoveryMode.value !== "popular" &&
    !showCategoryDirectory.value
);
const discoveryHasMore = computed(() =>
  showPlatforms.value
    ? inspirationStore.discoveryPlatformsHasMore
    : inspirationStore.discoveryChannelsHasMore
);
const discoveryHasItems = computed(() =>
  showPlatforms.value
    ? inspirationStore.discoveryPlatforms.length > 0
    : inspirationStore.discoveryChannels.length > 0
);
const pageHeading = computed(() => {
  if (discoveryMode.value === "platform") {
    return (
      selectedPlatform.value?.platformName ||
      inspirationStore.discoveryChannelsPlatformName ||
      "平台 RSS 频道"
    );
  }
  if (discoveryMode.value === "search") return `搜索：${routeState.value.keyword || ""}`;
  if (routeState.value.subscriptionTypeKey) {
    return (
      inspirationStore.discoveryCategories.find(
        (item) => item.key === routeState.value.subscriptionTypeKey
      )?.label || "分类平台"
    );
  }
  return discoveryMode.value === "popular" ? "高热 RSS 频道" : "订阅类型";
});
const filteredOpmlItems = computed(() => {
  const items = opmlPreview.value?.items || [];
  const keyword = opmlKeyword.value.trim().toLowerCase();
  if (!keyword) return items;
  return items.filter((item) =>
    [item.title, item.folderPath, item.feedUrl]
      .filter(Boolean)
      .some((value) => String(value).toLowerCase().includes(keyword))
  );
});
const visibleOpmlItems = computed(() =>
  filteredOpmlItems.value.slice(0, opmlVisibleLimit.value)
);
const hiddenOpmlItemCount = computed(() =>
  Math.max(0, filteredOpmlItems.value.length - visibleOpmlItems.value.length)
);
const activeDiscoveryType = computed<InspirationContentType>(() =>
  subscriptionType.value || "article"
);
const subscribeTypeMeta = computed(() =>
  TYPE_OPTIONS.find((item) => item.value === subscribeType.value) || TYPE_OPTIONS[0]
);
const discoverySearchPlaceholder = computed(() => {
  const label = typeLabel(activeDiscoveryType.value);
  if (discoveryMode.value === "popular") return `搜索${label} RSS 频道`;
  if (discoveryMode.value === "platform") return `搜索当前平台的${label}频道`;
  return "搜索平台、RSS 频道、订阅类型或模板";
});

function contentType(value: unknown): InspirationContentType {
  const type = String(value || "");
  return ["article", "social", "image", "audio", "video"].includes(type)
    ? (type as InspirationContentType)
    : "article";
}

function defaultContentType() {
  return subscriptionType.value || "article";
}

function typeLabel(value: InspirationContentType | undefined) {
  return TYPE_OPTIONS.find((item) => item.value === value)?.label || "文章";
}

function discoveryFollow(item: InspirationDiscoveryChannel) {
  return inspirationStore.follows.find(
    (follow) =>
      follow.followScene === "subscription" &&
      String(follow.channelId || follow.targetId) === String(item.channelId)
  );
}

function templateParameters(item: InspirationDiscoveryChannel) {
  return templateFields(item).map((field) => field.title);
}

async function loadCurrentDiscovery(refreshCategories = false, append = false) {
  if (refreshCategories || !inspirationStore.discoveryCategories.length) {
    await inspirationStore.loadDiscoveryCategories().catch(() => undefined);
  }
  if (showCategoryDirectory.value) {
    await refreshDiscoveryObserver();
    return;
  }
  if (discoveryMode.value === "popular") {
    await inspirationStore
      .loadPopularDiscoveryChannels({
        inspirationType: activeDiscoveryType.value,
        keyword: routeState.value.keyword || "",
        pageNo: append ? inspirationStore.discoveryChannelsPageNo + 1 : 1,
        pageSize: 20,
        sort: "hot",
      }, { append })
      .catch(() => undefined);
    await refreshDiscoveryObserver();
    return;
  }
  if (discoveryMode.value === "platform" && routeState.value.platformId) {
    await inspirationStore
      .loadDiscoveryChannels({
        inspirationType: activeDiscoveryType.value,
        keyword: searchKeyword.value.trim(),
        pageNo: append ? inspirationStore.discoveryChannelsPageNo + 1 : 1,
        pageSize: 20,
        platformId: routeState.value.platformId,
        sort: "hot",
      }, { append })
      .catch(() => undefined);
    await refreshDiscoveryObserver();
    return;
  }
  const mode: Extract<InspirationDiscoveryMode, "category" | "search"> =
    discoveryMode.value === "search"
      ? "search"
      : "category";
  await inspirationStore
    .loadDiscoveryPlatforms(mode, {
      inspirationType: activeDiscoveryType.value,
      keyword: routeState.value.keyword || "",
      pageNo: append ? inspirationStore.discoveryPlatformsPageNo + 1 : 1,
      pageSize: 20,
      sort: mode === "category" ? "catalog" : "hot",
      subscriptionTypeKey: routeState.value.subscriptionTypeKey || "",
    }, { append })
    .catch(() => undefined);
  await refreshDiscoveryObserver();
}

async function loadMoreDiscovery() {
  if (inspirationStore.discoveryLoading || !discoveryHasMore.value) return;
  await loadCurrentDiscovery(false, true);
}

const {
  loaderRef: discoveryLoaderRef,
  refreshObserver: refreshDiscoveryObserver,
  resetScrollIntent: resetDiscoveryScrollIntent,
} = useInfiniteScrollLoader({
  canLoadMore: () => discoveryHasMore.value,
  isLoading: () => inspirationStore.discoveryLoading,
  loadMore: loadMoreDiscovery,
});

function switchDiscoveryMode(value: unknown) {
  const mode = value === "category" ? "category" : "popular";
  void router.push(inspirationDiscoverPath(routeState.value.type, { mode }));
}

function switchPopularType(value: unknown) {
  const type = contentType(value);
  void router.push(inspirationDiscoverPath(routeTypeForSubscription(type), {
    keyword: searchKeyword.value.trim(),
    mode: "popular",
  }));
}

function selectCategory(subscriptionTypeKey: string) {
  void router.push(
    inspirationDiscoverPath(routeState.value.type, {
      mode: "category",
      subscriptionTypeKey,
    })
  );
}

function openPlatform(platform: InspirationDiscoveryPlatform) {
  void router.push(
    inspirationDiscoverPath(routeState.value.type, {
      mode: "platform",
      platformId: platform.platformId,
      subscriptionTypeKey: routeState.value.subscriptionTypeKey,
    })
  );
}

function backToPlatforms() {
  void router.push(
    inspirationDiscoverPath(routeState.value.type, {
      mode: routeState.value.subscriptionTypeKey ? "category" : "popular",
      subscriptionTypeKey: routeState.value.subscriptionTypeKey,
    })
  );
}

function submitSearch() {
  const keyword = searchKeyword.value.trim();
  if (discoveryMode.value === "popular") {
    void router.push(
      inspirationDiscoverPath(routeState.value.type, {
        keyword,
        mode: "popular",
      })
    );
    return;
  }
  if (discoveryMode.value === "platform" && routeState.value.platformId) {
    void router.push(
      inspirationDiscoverPath(routeState.value.type, {
        keyword,
        mode: "platform",
        platformId: routeState.value.platformId,
        subscriptionTypeKey: routeState.value.subscriptionTypeKey,
      })
    );
    return;
  }
  if (!keyword) return;
  void router.push(
    inspirationDiscoverPath(routeState.value.type, {
      keyword,
      mode: "search",
    })
  );
}

async function openSubscribePreview(item: InspirationDiscoveryChannel) {
  if (!item.subscriptionAvailable) return;
  subscribeChannel.value = item;
  subscribeType.value = contentType(item.recommendedType || defaultContentType());
  subscribePreviewItems.value = [];
  subscribePreviewError.value = "";
  subscribeModalOpen.value = true;
  if (!item.followable) return;
  subscribePreviewLoading.value = true;
  try {
    subscribePreviewItems.value = await previewInspirationDiscoveryChannel(item.channelId, 6);
  } catch (error) {
    subscribePreviewError.value = error instanceof Error ? error.message : "频道预览加载失败";
  } finally {
    subscribePreviewLoading.value = false;
  }
}

function requestSubscribe(item: InspirationDiscoveryChannel) {
  if (!item.subscriptionAvailable) return;
  const follow = discoveryFollow(item);
  if (follow) {
    void toggleExistingFollow(item, follow.followId);
    return;
  }
  if (!item.followable) {
    openTemplateModal(item);
    return;
  }
  void openSubscribePreview(item);
}

function previewCoverUrl(item: InspirationSubscriptionItem) {
  return item.coverSourceUrl
    || (subscribeType.value === "video"
      ? inspirationMediaPosterUrl(item, "video") || inspirationMediaUrl(item, "image")
      : inspirationMediaUrl(item, "image"))
    || item.platformLogoSourceUrl
    || subscribeChannel.value?.iconSourceUrl
    || subscribeChannel.value?.logoSourceUrl
    || "";
}

function previewTime(item: InspirationSubscriptionItem) {
  return formatInspirationFeedTime(item.publishedTime || item.feedTime);
}

function openTemplateModal(item: InspirationDiscoveryChannel) {
  if (!item.subscriptionAvailable) return;
  resetAddRss();
  const values: Record<string, string> = {};
  templateFields(item).forEach((field) => {
    values[field.key] = field.defaultValue;
  });
  templateChannel.value = item;
  templateType.value = defaultContentType();
  templateValues.value = values;
  templateError.value = "";
  addRssStep.value = "template";
  addRssModalOpen.value = true;
}

async function createTemplateFeed() {
  const item = templateChannel.value;
  if (!item || !item.subscriptionAvailable) return;
  const parameterError = templateParameterError(
    item,
    templateValues.value
  );
  if (parameterError) {
    templateError.value = parameterError;
    const focusField = templateFields(item).find((field) =>
      parameterError.includes(field.title)
    );
    void nextTick(() => {
      if (focusField) {
        document.getElementById(templateFieldInputId(focusField.key))?.focus();
      }
    });
    return;
  }
  templateCreating.value = true;
  templateError.value = "";
  try {
    const createdType = templateType.value;
    const follow = await inspirationStore.createTemplateSubscription({
      inspirationType: createdType,
      parameters: Object.fromEntries(
        Object.entries(templateValues.value)
          .map(([key, value]) => [key, value.trim()])
          .filter(([, value]) => value)
      ),
      templateChannelId: item.channelId,
    });
    addRssModalOpen.value = false;
    message.success("模板订阅已创建，首次采集任务已提交");
    await router.push(
      inspirationPath(
        routeTypeForSubscription(createdType),
        "subscription",
        follow.channelId || follow.targetId
      )
    );
  } catch (error) {
    templateError.value = error instanceof Error ? error.message : "模板订阅创建失败";
  } finally {
    templateCreating.value = false;
  }
}

async function toggleExistingFollow(
  item: InspirationDiscoveryChannel,
  followId: string | number
) {
  const channelId = String(item.channelId);
  if (followOperatingChannelId.value === channelId) return;
  followOperatingChannelId.value = channelId;
  try {
    await inspirationStore.cancelFollow(followId);
    message.success("已取消订阅");
  } catch (error) {
    message.error(error instanceof Error ? error.message : "取消订阅失败");
  } finally {
    followOperatingChannelId.value = "";
  }
}

async function confirmSubscribe() {
  const item = subscribeChannel.value;
  if (!item || !item.subscriptionAvailable) return;
  const channelId = String(item.channelId);
  if (followOperatingChannelId.value === channelId) return;
  followOperatingChannelId.value = channelId;
  try {
    const selectedType = subscribeType.value;
    await inspirationStore.followTarget("channel", item.channelId, "subscription", selectedType);
    subscribeModalOpen.value = false;
    message.success("订阅成功，系统将开始采集该频道");
    await router.push(
      inspirationPath(routeTypeForSubscription(selectedType), "subscription", item.channelId)
    );
  } catch (error) {
    message.error(error instanceof Error ? error.message : "订阅失败");
  } finally {
    followOperatingChannelId.value = "";
  }
}

function openCustomModal() {
  resetAddRss();
  addRssType.value = defaultContentType();
  addRssModalOpen.value = true;
}

function resetAddRss() {
  clearOpmlImportPolling();
  addRssStep.value = "source";
  addRssUrl.value = "";
  addRssName.value = "";
  addRssType.value = defaultContentType();
  addRssLoading.value = false;
  addRssError.value = "";
  sourceRecognition.value = null;
  templateChannel.value = null;
  templateValues.value = {};
  templateError.value = "";
  opmlFile.value = null;
  opmlPreview.value = null;
  opmlSelectedKeys.value = [];
  opmlKeyword.value = "";
  opmlVisibleLimit.value = 200;
  htmlPreview.value = null;
  htmlItemSelector.value = "";
  htmlTitleSelector.value = "";
  htmlLinkSelector.value = "";
  htmlLinkAttribute.value = "href";
  htmlSummarySelector.value = "";
  htmlPublishedTimeSelector.value = "";
  htmlPublishedTimeAttribute.value = "";
  htmlImageSelector.value = "";
  htmlImageAttribute.value = "";
  completionMessage.value = "";
  opmlImportStatus.value = "";
}

function returnToAddRssSource() {
  addRssStep.value = "source";
  addRssError.value = "";
}

async function recognizeSource() {
  if (!addRssUrl.value.trim()) {
    addRssError.value = "请输入 RSS、Atom、JSON Feed 或网站地址";
    return;
  }
  addRssLoading.value = true;
  addRssError.value = "";
  try {
    const result = await recognizeInspirationSubscriptionSource({
      inspirationType: addRssType.value,
      name: addRssName.value.trim(),
      url: addRssUrl.value.trim(),
    });
    sourceRecognition.value = result;
    addRssUrl.value = result.normalizedUrl || addRssUrl.value;
    if (!addRssName.value.trim() && result.suggestedName) {
      addRssName.value = result.suggestedName;
    }
    if (result.status === "html_convertible") {
      addRssStep.value = "html";
      return;
    }
    if (result.status === "feed_ready" || result.status === "feed_discovered") {
      addRssStep.value = "feed";
      return;
    }
    addRssError.value = result.message || "暂时无法识别这个来源";
  } catch (error) {
    addRssError.value = error instanceof Error ? error.message : "来源识别失败";
  } finally {
    addRssLoading.value = false;
  }
}

async function createCustomFeed() {
  if (!addRssUrl.value.trim()) {
    addRssError.value = "订阅地址不能为空";
    return;
  }
  addRssLoading.value = true;
  addRssError.value = "";
  try {
    const createdType = addRssType.value;
    const follow = await inspirationStore.createCustomSubscription({
      inspirationType: createdType,
      name: addRssName.value.trim(),
      url: addRssUrl.value.trim(),
    });
    addRssModalOpen.value = false;
    message.success("订阅已创建，首次采集任务已提交");
    await router.push(
      inspirationPath(
        routeTypeForSubscription(createdType),
        "subscription",
        follow.channelId || follow.targetId
      )
    );
  } catch (error) {
    addRssError.value = error instanceof Error ? error.message : "创建订阅失败";
  } finally {
    addRssLoading.value = false;
  }
}

function openOpmlStep() {
  addRssStep.value = "opml";
  addRssError.value = "";
}

function openHtmlStep() {
  addRssStep.value = "html";
  addRssError.value = "";
}

function chooseOpmlFile() {
  opmlInputRef.value?.click();
}

function onOpmlFileChange(event: Event) {
  const input = event.target as HTMLInputElement;
  opmlFile.value = input.files?.[0] || null;
  opmlPreview.value = null;
  opmlSelectedKeys.value = [];
  opmlKeyword.value = "";
  opmlVisibleLimit.value = 200;
  addRssError.value = "";
  input.value = "";
}

async function previewOpmlFile() {
  if (!opmlFile.value) {
    addRssError.value = "请选择 OPML 或 XML 文件";
    return;
  }
  addRssLoading.value = true;
  addRssError.value = "";
  try {
    const result = await previewInspirationOpml(opmlFile.value);
    opmlPreview.value = result;
    opmlVisibleLimit.value = 200;
    opmlSelectedKeys.value = result.items
      .filter((item) => item.status !== "duplicate")
      .map((item) => item.itemKey);
  } catch (error) {
    addRssError.value = error instanceof Error ? error.message : "OPML 预览失败";
  } finally {
    addRssLoading.value = false;
  }
}

function toggleOpmlItem(itemKey: string) {
  const selected = new Set(opmlSelectedKeys.value);
  if (selected.has(itemKey)) {
    selected.delete(itemKey);
  } else {
    selected.add(itemKey);
  }
  opmlSelectedKeys.value = [...selected];
}

function showMoreOpmlItems() {
  opmlVisibleLimit.value += 200;
}

async function submitOpmlImport() {
  const preview = opmlPreview.value;
  if (!preview || !opmlSelectedKeys.value.length) {
    addRssError.value = "至少选择一个订阅来源";
    return;
  }
  addRssLoading.value = true;
  addRssError.value = "";
  try {
    const result = await importInspirationOpml({
      inspirationType: addRssType.value,
      previewToken: preview.previewToken,
      selectedKeys: opmlSelectedKeys.value,
    });
    if (!result.jobId || !result.workspaceId) {
      throw new Error("OPML 导入任务没有返回有效的任务标识");
    }
    opmlImportStatus.value = result.status || "queued";
    completionMessage.value = `${result.selectedCount} 个订阅已进入导入队列，正在创建频道和关注关系。`;
    addRssStep.value = "complete";
    startOpmlImportPolling(result.jobId, result.workspaceId);
  } catch (error) {
    addRssError.value = error instanceof Error ? error.message : "OPML 导入提交失败";
  } finally {
    addRssLoading.value = false;
  }
}

function clearOpmlImportPolling() {
  opmlImportPollSequence += 1;
  if (opmlImportPollTimer) {
    window.clearTimeout(opmlImportPollTimer);
    opmlImportPollTimer = 0;
  }
}

function recordValue(value: unknown): Record<string, unknown> {
  return value && typeof value === "object" && !Array.isArray(value)
    ? (value as Record<string, unknown>)
    : {};
}

function parsedJsonRecord(value: unknown): Record<string, unknown> {
  if (value && typeof value === "object" && !Array.isArray(value)) {
    return value as Record<string, unknown>;
  }
  if (typeof value !== "string" || !value.trim()) return {};
  try {
    return recordValue(JSON.parse(value));
  } catch {
    return {};
  }
}

function latestOpmlProgress(events: unknown) {
  if (!Array.isArray(events)) return {};
  for (let index = events.length - 1; index >= 0; index -= 1) {
    const event = recordValue(events[index]);
    const payload = recordValue(event["payload"]);
    if (Object.keys(payload).length) return payload;
  }
  return {};
}

function opmlProgressMessage(detail: Awaited<ReturnType<typeof getJobDetail>>) {
  const job = recordValue(detail?.job);
  const status = String(job["status"] || "");
  const progress = latestOpmlProgress(detail?.events);
  const processed = Number(progress["processed"] || 0);
  const total = Number(progress["total"] || 0);
  const succeeded = Number(progress["succeeded"] || 0);
  const failed = Number(progress["failed"] || 0);
  if (total > 0) {
    return `已处理 ${processed} / ${total} 个，成功 ${succeeded} 个，失败 ${failed} 个。`;
  }
  return status === "running"
    ? "正在创建订阅频道和关注关系。"
    : "导入任务正在等待执行。";
}

function startOpmlImportPolling(
  jobId: string | number,
  workspaceId: string | number
) {
  clearOpmlImportPolling();
  const sequence = opmlImportPollSequence;
  const poll = async () => {
    if (sequence !== opmlImportPollSequence) return;
    try {
      const detail = await getJobDetail({ jobId, workspaceId });
      if (sequence !== opmlImportPollSequence) return;
      const job = recordValue(detail?.job);
      const status = String(job["status"] || "");
      opmlImportStatus.value = status;
      if (status === "completed") {
        const output = parsedJsonRecord(job["outputJson"]);
        const succeeded = Number(output["succeeded"] || 0);
        const failed = Number(output["failed"] || 0);
        completionMessage.value = failed > 0
          ? `已导入 ${succeeded} 个订阅，另有 ${failed} 个来源失败，可在任务详情查看原因。`
          : `已成功导入 ${succeeded} 个订阅，首次采集将按计划分批执行。`;
        await inspirationStore.loadFollows(true).catch(() => undefined);
        clearOpmlImportPolling();
        return;
      }
      if (status === "failed" || status === "canceled") {
        completionMessage.value = String(
          job["message"] || (status === "canceled" ? "导入任务已取消。" : "OPML 导入失败。")
        );
        clearOpmlImportPolling();
        return;
      }
      completionMessage.value = opmlProgressMessage(detail);
    } catch {
      completionMessage.value = "导入任务仍在后台执行，正在重新获取进度。";
    }
    opmlImportPollTimer = window.setTimeout(poll, 1500);
  };
  opmlImportPollTimer = window.setTimeout(poll, 500);
}

function htmlPayload() {
  return {
    imageAttribute: htmlImageAttribute.value.trim(),
    imageSelector: htmlImageSelector.value.trim(),
    inspirationType: addRssType.value,
    itemSelector: htmlItemSelector.value.trim(),
    linkAttribute: htmlLinkAttribute.value.trim() || "href",
    linkSelector: htmlLinkSelector.value.trim(),
    name: addRssName.value.trim(),
    publishedTimeAttribute: htmlPublishedTimeAttribute.value.trim(),
    publishedTimeSelector: htmlPublishedTimeSelector.value.trim(),
    summarySelector: htmlSummarySelector.value.trim(),
    titleSelector: htmlTitleSelector.value.trim(),
    url: addRssUrl.value.trim(),
  };
}

async function previewHtmlFeed() {
  if (!addRssUrl.value.trim()) {
    addRssError.value = "请输入要转换的网页地址";
    return;
  }
  addRssLoading.value = true;
  addRssError.value = "";
  try {
    const result = await previewHtmlInspirationSubscription(htmlPayload());
    htmlPreview.value = result;
    addRssUrl.value = result.normalizedUrl || addRssUrl.value;
    if (!addRssName.value.trim()) addRssName.value = result.suggestedName;
    htmlItemSelector.value = result.itemSelector || "";
    htmlTitleSelector.value = result.titleSelector || "";
    htmlLinkSelector.value = result.linkSelector || "";
    htmlLinkAttribute.value = result.linkAttribute || "href";
    htmlSummarySelector.value = result.summarySelector || "";
    htmlPublishedTimeSelector.value = result.publishedTimeSelector || "";
    htmlPublishedTimeAttribute.value = result.publishedTimeAttribute || "";
    htmlImageSelector.value = result.imageSelector || "";
    htmlImageAttribute.value = result.imageAttribute || "";
  } catch (error) {
    addRssError.value = error instanceof Error ? error.message : "网页转 RSS 预览失败";
  } finally {
    addRssLoading.value = false;
  }
}

async function createHtmlFeed() {
  if (!htmlPreview.value) {
    await previewHtmlFeed();
    if (!htmlPreview.value) return;
  }
  addRssLoading.value = true;
  addRssError.value = "";
  try {
    const createdType = addRssType.value;
    const follow = await createHtmlInspirationSubscription(htmlPayload());
    inspirationStore.upsertFollow(follow);
    addRssModalOpen.value = false;
    message.success("网页订阅已创建，首次采集任务已提交");
    await router.push(
      inspirationPath(
        routeTypeForSubscription(createdType),
        "subscription",
        follow.channelId || follow.targetId
      )
    );
  } catch (error) {
    addRssError.value = error instanceof Error ? error.message : "网页订阅创建失败";
  } finally {
    addRssLoading.value = false;
  }
}

watch(
  () => [
    routeState.value.type,
    routeState.value.view,
    routeState.value.discoverMode,
    routeState.value.keyword,
    routeState.value.platformId,
    routeState.value.subscriptionTypeKey,
  ],
  async () => {
    resetDiscoveryScrollIntent();
    searchKeyword.value = routeState.value.keyword || "";
    await loadCurrentDiscovery();
  }
);

watch(opmlKeyword, () => {
  opmlVisibleLimit.value = 200;
});

onMounted(async () => {
  searchKeyword.value = routeState.value.keyword || "";
  await Promise.all([
    inspirationStore.loadFollows().catch(() => undefined),
    loadCurrentDiscovery(true),
  ]);
});

onBeforeUnmount(clearOpmlImportPolling);
</script>

<template>
  <section class="inspiration-discovery" :aria-busy="inspirationStore.discoveryLoading">
    <div class="inspiration-discovery-search">
      <label class="studio-workspace-search">
        <Search aria-hidden="true" />
        <AppInput
          v-model:value="searchKeyword"
          type="search"
          :placeholder="discoverySearchPlaceholder"
          aria-label="搜索订阅目录"
          @keydown.enter.prevent="submitSearch"
        />
      </label>
      <AppButton type="primary" class="studio-workspace-button-4char" @click="submitSearch">
        搜索
      </AppButton>
      <AppButton @click="openCustomModal">
        <Rss aria-hidden="true" />
        添加 RSS
      </AppButton>
    </div>

    <div class="inspiration-discovery-controls">
      <div>
        <AppButton
          v-if="discoveryMode === 'platform'"
          type="text"
          @click="backToPlatforms"
        >
          <ArrowLeft aria-hidden="true" />
          返回平台
        </AppButton>
        <AppSegmented
          v-else
          class="inspiration-discovery-mode-tabs"
          aria-label="订阅目录模式"
          :options="DISCOVERY_MODE_OPTIONS"
          :value="discoveryMode === 'search' ? 'popular' : discoveryMode"
          @update:value="switchDiscoveryMode"
        />
      </div>
      <div class="inspiration-discovery-heading">
        <strong>{{ pageHeading }}</strong>
        <span v-if="discoveryMode === 'platform' || discoveryMode === 'popular'">
          {{ inspirationStore.discoveryChannelsTotal }} 个 RSS 频道
        </span>
      </div>
    </div>

    <AppSegmented
      v-if="discoveryMode === 'popular'"
      class="inspiration-discovery-type-tabs"
      aria-label="高热 RSS 灵感类型"
      :options="TYPE_OPTIONS"
      :value="activeDiscoveryType"
      @update:value="switchPopularType"
    />

    <AppAlert
      v-if="inspirationStore.discoveryError"
      type="error"
      show-icon
      :message="inspirationStore.discoveryError"
    />
    <div
      v-if="showCategoryDirectory && inspirationStore.discoveryCategories.length"
      class="inspiration-category-directory"
      :aria-busy="inspirationStore.discoveryLoading"
    >
      <button
        v-for="category in inspirationStore.discoveryCategories"
        :key="category.key"
        type="button"
        class="inspiration-category-card"
        @click="selectCategory(category.key)"
      >
        <span>
          <strong>{{ category.label }}</strong>
          <small>{{ category.platformCount }} 个平台</small>
        </span>
        <ChevronRight aria-hidden="true" />
      </button>
    </div>

    <template v-else-if="showPlatforms">
      <div
        v-if="inspirationStore.discoveryPlatforms.length"
        class="inspiration-platform-directory"
      >
        <button
          v-for="platform in inspirationStore.discoveryPlatforms"
          :key="platform.platformId"
          type="button"
          class="inspiration-platform-card"
          @click="openPlatform(platform)"
        >
          <PlatformAvatar
            :name="platform.platformName"
            :src="platform.logoSourceUrl"
            size="large"
          />
          <span class="inspiration-platform-copy">
            <strong>{{ platform.platformName }}</strong>
            <small>{{ platform.channelCount }} 个频道 · {{ platform.subscriberCount }} 个工作区订阅</small>
            <span>
              {{
                platform.subscriptionTypeKeys
                  .map(
                    (key) =>
                      inspirationStore.discoveryCategories.find((item) => item.key === key)
                        ?.label || key
                  )
                  .join(" / ")
              }}
            </span>
          </span>
          <ChevronRight aria-hidden="true" />
        </button>
      </div>
      <AppEmpty
        v-else-if="!inspirationStore.discoveryLoading"
        description="没有找到匹配的 RSS 平台，可以调整筛选或添加公开 RSS。"
      />
    </template>

    <template v-else>
      <div
        v-if="inspirationStore.discoveryChannels.length"
        class="inspiration-discovery-list"
      >
        <article
          v-for="item in inspirationStore.discoveryChannels"
          :key="item.channelId"
          class="inspiration-discovery-item"
        >
          <PlatformAvatar
            :name="item.platformName || item.channelName"
            :src="item.iconSourceUrl || item.logoSourceUrl"
            size="large"
          />
          <div class="inspiration-discovery-copy">
            <div>
              <h2>{{ item.channelName }}</h2>
              <span>{{ typeLabel(item.recommendedType) }}</span>
            </div>
            <p>{{ subscriptionChannelDescription(item) }}</p>
            <small v-if="templateParameters(item).length">
              需要参数：{{ templateParameters(item).join("、") }}
            </small>
            <small v-else>
              {{ item.platformName || "自定义 RSS" }} · {{ item.subscriberCount }} 个工作区订阅
            </small>
          </div>
          <div class="inspiration-discovery-actions">
            <AppButton
              v-if="item.followable && item.subscriptionAvailable"
              type="text"
              @click="openSubscribePreview(item)"
            >
              <Eye aria-hidden="true" />
              预览
            </AppButton>
            <AppButton
              :type="
                !item.subscriptionAvailable
                  ? 'default'
                  : item.followed
                  ? 'default'
                  : item.followable || templateFields(item).length === 0
                    ? 'primary'
                    : 'default'
              "
              :disabled="!item.subscriptionAvailable"
              :loading="followOperatingChannelId === String(item.channelId)"
              @click="requestSubscribe(item)"
            >
              <Wrench v-if="!item.subscriptionAvailable" aria-hidden="true" />
              <Check v-else-if="item.followed" aria-hidden="true" />
              <CirclePlus
                v-else-if="item.followable || templateFields(item).length === 0"
                aria-hidden="true"
              />
              <Settings2 v-else aria-hidden="true" />
              {{
                !item.subscriptionAvailable
                  ? "维护中"
                  : item.followed
                  ? "已订阅"
                  : item.followable || templateFields(item).length === 0
                    ? "订阅"
                    : "填写参数"
              }}
            </AppButton>
          </div>
        </article>
      </div>
      <AppEmpty
        v-else-if="!inspirationStore.discoveryLoading"
        :description="
          discoveryMode === 'popular'
            ? '暂时没有可展示的高热 RSS 频道。'
            : '该平台暂时没有可展示的 RSS 频道。'
        "
      />
    </template>

    <div
      v-if="!showCategoryDirectory && discoveryHasItems && discoveryHasMore"
      ref="discoveryLoaderRef"
      class="inspiration-infinite-sentinel"
      aria-live="polite"
    >
      <span v-if="inspirationStore.discoveryLoading">正在加载更多订阅</span>
    </div>

    <AppModal
      :open="subscribeModalOpen"
      title="预览并订阅"
      description="系统会推荐展示类型，你可以根据实际内容调整。RSS 频道本身不会重复创建。"
      size="lg"
      body-class="inspiration-subscribe-preview-modal"
      :confirm-loading="Boolean(followOperatingChannelId)"
      ok-text="确认订阅"
      @ok="confirmSubscribe"
      @update:open="subscribeModalOpen = $event"
    >
      <div class="inspiration-subscribe-preview">
        <header class="inspiration-subscribe-channel-head">
          <PlatformAvatar
            :name="subscribeChannel?.platformName || subscribeChannel?.channelName || 'RSS'"
            :src="subscribeChannel?.iconSourceUrl || subscribeChannel?.logoSourceUrl"
            size="large"
          />
          <div>
            <strong>{{ subscribeChannel?.channelName }}</strong>
            <span>
              {{ subscribeChannel?.platformName || "RSS 频道" }} ·
              {{ subscribeChannel?.subscriberCount || 0 }} 个工作区订阅
            </span>
          </div>
          <em>
            推荐 {{ typeLabel(subscribeChannel?.recommendedType) }}
          </em>
        </header>

        <section class="inspiration-subscribe-type-section">
          <div>
            <strong>展示为</strong>
            <span>{{ subscribeChannel?.recommendationReason }}</span>
          </div>
          <div class="inspiration-subscribe-type-grid">
            <button
              v-for="item in TYPE_OPTIONS"
              :key="item.value"
              type="button"
              :class="{ active: subscribeType === item.value }"
              @click="subscribeType = contentType(item.value)"
            >
              <component :is="item.icon" aria-hidden="true" />
              <span>{{ item.label }}</span>
            </button>
          </div>
        </section>

        <section class="inspiration-channel-preview-section">
          <header>
            <div>
              <strong>{{ subscribeTypeMeta?.label }}预览</strong>
              <span>最近内容将按这种方式出现在订阅页</span>
            </div>
            <Users aria-hidden="true" />
          </header>

          <div v-if="subscribePreviewLoading" class="inspiration-channel-preview-state">
            <LoaderCircle class="animate-spin" aria-hidden="true" />
            <span>正在加载频道样本</span>
          </div>
          <AppAlert
            v-else-if="subscribePreviewError"
            type="warning"
            show-icon
            :message="subscribePreviewError"
          />
          <div
            v-else-if="!subscribePreviewItems.length"
            class="inspiration-channel-preview-state"
          >
            <Rss aria-hidden="true" />
            <span>暂时没有已采集样本，订阅后会立即执行首次采集。</span>
          </div>

          <div
            v-else-if="subscribeType === 'social'"
            class="inspiration-preview-social-list"
          >
            <article v-for="item in subscribePreviewItems" :key="item.itemId">
              <PlatformAvatar
                :name="item.author || item.platformName || item.channelName"
                :src="item.platformLogoSourceUrl"
              />
              <div>
                <header>
                  <strong>{{ item.author || item.platformName || item.channelName }}</strong>
                  <span>{{ previewTime(item) }}</span>
                </header>
                <p>{{ item.summary || item.title }}</p>
                <img v-if="previewCoverUrl(item)" :src="previewCoverUrl(item)" :alt="item.title" />
              </div>
            </article>
          </div>

          <div
            v-else-if="subscribeType === 'image' || subscribeType === 'video'"
            class="inspiration-preview-media-grid"
            :class="`is-${subscribeType}`"
          >
            <article v-for="item in subscribePreviewItems" :key="item.itemId">
              <div>
                <img v-if="previewCoverUrl(item)" :src="previewCoverUrl(item)" :alt="item.title" />
                <component :is="subscribeType === 'video' ? Video : ImageIcon" v-else aria-hidden="true" />
                <span v-if="subscribeType === 'video'"><Video aria-hidden="true" /></span>
              </div>
              <strong>{{ item.title }}</strong>
              <small>{{ item.channelName }} · {{ previewTime(item) }}</small>
            </article>
          </div>

          <div
            v-else-if="subscribeType === 'audio'"
            class="inspiration-preview-audio-list"
          >
            <article v-for="item in subscribePreviewItems" :key="item.itemId">
              <div class="inspiration-preview-audio-cover">
                <img v-if="previewCoverUrl(item)" :src="previewCoverUrl(item)" :alt="item.title" />
                <Music2 v-else aria-hidden="true" />
              </div>
              <div>
                <strong>{{ item.title }}</strong>
                <span>{{ item.author || item.channelName }} · {{ previewTime(item) }}</span>
              </div>
              <Music2 aria-hidden="true" />
            </article>
          </div>

          <div v-else class="inspiration-preview-article-list">
            <article v-for="item in subscribePreviewItems" :key="item.itemId">
              <img v-if="previewCoverUrl(item)" :src="previewCoverUrl(item)" :alt="item.title" />
              <div>
                <strong>{{ item.title }}</strong>
                <p>{{ item.summary || "暂无摘要" }}</p>
                <span>{{ item.channelName }} · {{ previewTime(item) }}</span>
              </div>
            </article>
          </div>
        </section>
      </div>
    </AppModal>

    <AppModal
      :open="addRssModalOpen"
      title="添加 RSS"
      description="粘贴 RSS 或网站地址，也可以导入 OPML、把列表网页转换为订阅。"
      size="lg"
      body-class="inspiration-add-rss-modal-body"
      @cancel="resetAddRss"
      @update:open="addRssModalOpen = $event"
    >
      <div class="inspiration-add-rss">
        <button
          v-if="addRssStep !== 'source' && addRssStep !== 'complete'"
          type="button"
          class="inspiration-add-rss-back"
          @click="returnToAddRssSource"
        >
          <ArrowLeft aria-hidden="true" />
          返回添加方式
        </button>

        <div v-if="addRssStep === 'source'" class="inspiration-add-rss-source">
          <label>
            <span>RSS 或网站地址</span>
            <div class="inspiration-add-rss-url">
              <AppInput
                v-model:value="addRssUrl"
                type="url"
                placeholder="https://example.com 或 https://example.com/feed.xml"
                @keydown.enter.prevent="recognizeSource"
              />
              <AppButton type="primary" :loading="addRssLoading" @click="recognizeSource">
                识别来源
              </AppButton>
            </div>
          </label>
          <div class="inspiration-add-rss-alternatives">
            <span>其他添加方式</span>
            <div>
              <button type="button" @click="openOpmlStep">
                <FileUp aria-hidden="true" />
                <span>
                  <strong>导入 OPML</strong>
                  <small>从 Folo、Feedly、Inoreader 等阅读器迁移</small>
                </span>
                <ChevronRight aria-hidden="true" />
              </button>
              <button type="button" @click="openHtmlStep">
                <Globe2 aria-hidden="true" />
                <span>
                  <strong>HTML 转 RSS</strong>
                  <small>把没有 Feed 的公开列表页转换为订阅</small>
                </span>
                <ChevronRight aria-hidden="true" />
              </button>
            </div>
          </div>
        </div>

        <div v-else-if="addRssStep === 'feed'" class="inspiration-custom-form">
          <AppAlert
            type="success"
            show-icon
            :message="sourceRecognition?.message || '订阅源识别成功'"
          />
          <label>
            <span>订阅地址</span>
            <AppInput v-model:value="addRssUrl" disabled />
          </label>
          <label>
            <span>频道名称</span>
            <AppInput v-model:value="addRssName" placeholder="留空则使用订阅源标题" />
          </label>
          <label>
            <span>灵感类型</span>
            <AppSelect
              :value="addRssType"
              :options="TYPE_OPTIONS"
              size="large"
              @update:value="addRssType = contentType($event)"
            />
          </label>
          <div
            v-if="sourceRecognition?.samples.length"
            class="inspiration-add-rss-samples"
          >
            <span>内容样例</span>
            <ul>
              <li v-for="sample in sourceRecognition.samples" :key="`${sample.url}-${sample.title}`">
                {{ sample.title }}
              </li>
            </ul>
          </div>
        </div>

        <div
          v-else-if="addRssStep === 'template'"
          class="inspiration-custom-form inspiration-template-form"
        >
          <div class="inspiration-add-rss-step-heading">
            <strong>{{ templateChannel?.channelName }}</strong>
            <span>填写参数后，系统会自动拼接并验证 RSS 地址。</span>
          </div>
          <AppAlert
            v-if="templateServerPrerequisite(templateChannel)"
            type="warning"
            show-icon
            :message="templateServerPrerequisite(templateChannel)"
          />
          <label
            v-for="field in templateFields(templateChannel)"
            :key="field.key"
          >
            <span class="inspiration-template-field-label">
              <span>{{ field.title }}</span>
              <small>{{ field.required ? "必填" : field.anyOfRequired ? "任选一项" : "可选" }}</small>
              <AppTooltip :title="templateFieldHelp(field)" placement="right">
                <button
                  type="button"
                  class="inspiration-template-field-help-trigger"
                  :aria-label="`查看${field.title}填写说明`"
                >
                  <HelpCircle aria-hidden="true" />
                </button>
              </AppTooltip>
            </span>
            <AppSelect
              v-if="field.options.length"
              :id="templateFieldInputId(field.key)"
              :value="templateValues[field.key]"
              :options="field.options"
              size="large"
              :placeholder="field.placeholder"
              @update:value="templateValues[field.key] = String($event || '')"
            />
            <AppInput
              v-else-if="!field.sensitive"
              :id="templateFieldInputId(field.key)"
              v-model:value="templateValues[field.key]"
              :placeholder="field.placeholder"
            />
            <AppInputPassword
              v-else
              :id="templateFieldInputId(field.key)"
              v-model:value="templateValues[field.key]"
              :placeholder="field.placeholder"
            />
          </label>
          <label>
            <span>灵感类型</span>
            <AppSelect
              :value="templateType"
              :options="TYPE_OPTIONS"
              size="large"
              @update:value="templateType = contentType($event)"
            />
          </label>
          <AppAlert v-if="templateError" type="error" show-icon :message="templateError" />
        </div>

        <div v-else-if="addRssStep === 'opml'" class="inspiration-add-rss-opml">
          <div class="inspiration-add-rss-step-heading">
            <strong>导入 OPML</strong>
            <span>支持 .opml 和 .xml。系统会先预览和去重，确认后再分批采集。</span>
          </div>
          <details class="inspiration-opml-export-help">
            <summary>还没有 OPML 文件？</summary>
            <p>
              打开原阅读器的设置，搜索“导出”“Import & Export”或“OPML”，导出订阅后回到这里选择文件。
            </p>
            <ul>
              <li><strong>Folo</strong><span>在设置的导入与导出区域下载 OPML。</span></li>
              <li><strong>Feedly</strong><span>在订阅源管理区域选择导出 OPML。</span></li>
              <li><strong>Inoreader</strong><span>在偏好设置的导入、导出与备份区域导出订阅。</span></li>
            </ul>
          </details>
          <input
            ref="opmlInputRef"
            class="sr-only"
            type="file"
            accept=".opml,.xml,text/xml,application/xml"
            @change="onOpmlFileChange"
          />
          <button type="button" class="inspiration-opml-file" @click="chooseOpmlFile">
            <FileUp aria-hidden="true" />
            <span>
              <strong>{{ opmlFile?.name || "选择 OPML 或 XML 文件" }}</strong>
              <small>文件最大 5 MB，单次最多 5000 个订阅源</small>
            </span>
          </button>
          <div v-if="opmlPreview" class="inspiration-opml-preview">
            <div>
              <strong>{{ opmlPreview.importableCount }} 个可导入</strong>
              <span>
                已存在 {{ opmlPreview.existingCount }} 个，重复 {{ opmlPreview.duplicateCount }} 个
              </span>
            </div>
            <AppInput
              v-if="opmlPreview.items.length > 20"
              v-model:value="opmlKeyword"
              type="search"
              placeholder="搜索频道名称、目录或订阅地址"
              aria-label="搜索 OPML 预览条目"
            />
            <ul>
              <li v-for="item in visibleOpmlItems" :key="`${item.itemKey}-${item.status}`">
                <label>
                  <input
                    type="checkbox"
                    :checked="opmlSelectedKeys.includes(item.itemKey)"
                    :disabled="item.status === 'duplicate'"
                    @change="toggleOpmlItem(item.itemKey)"
                  />
                  <span>
                    <strong>{{ item.title }}</strong>
                    <small>{{ item.folderPath || item.feedUrl }}</small>
                  </span>
                  <em>
                    {{
                      item.status === "existing"
                        ? "已存在"
                        : item.status === "duplicate"
                          ? "重复"
                          : "可导入"
                    }}
                  </em>
                </label>
              </li>
            </ul>
            <button
              v-if="hiddenOpmlItemCount > 0"
              type="button"
              class="inspiration-opml-show-more"
              @click="showMoreOpmlItems"
            >
              再显示 {{ Math.min(200, hiddenOpmlItemCount) }} 条
            </button>
          </div>
          <label class="inspiration-add-rss-type">
            <span>导入到灵感类型</span>
            <AppSelect
              :value="addRssType"
              :options="TYPE_OPTIONS"
              size="large"
              @update:value="addRssType = contentType($event)"
            />
          </label>
        </div>

        <div v-else-if="addRssStep === 'html'" class="inspiration-custom-form">
          <div class="inspiration-add-rss-step-heading">
            <strong>HTML 转 RSS</strong>
            <span>优先自动识别列表结构；识别不准时再展开高级 selector。</span>
          </div>
          <label>
            <span>网页地址</span>
            <AppInput
              v-model:value="addRssUrl"
              type="url"
              placeholder="https://example.com/news"
            />
          </label>
          <label>
            <span>频道名称</span>
            <AppInput v-model:value="addRssName" placeholder="留空则使用网站名称" />
          </label>
          <label>
            <span>灵感类型</span>
            <AppSelect
              :value="addRssType"
              :options="TYPE_OPTIONS"
              size="large"
              @update:value="addRssType = contentType($event)"
            />
          </label>
          <details class="inspiration-html-advanced">
            <summary>高级 selector</summary>
            <div>
              <label>
                <span>条目容器</span>
                <AppInput v-model:value="htmlItemSelector" placeholder="例如 article 或 .post-item" />
              </label>
              <label>
                <span>标题</span>
                <AppInput v-model:value="htmlTitleSelector" placeholder="例如 h2 a" />
              </label>
              <label>
                <span>链接</span>
                <AppInput v-model:value="htmlLinkSelector" placeholder="例如 a" />
              </label>
              <label>
                <span>链接属性</span>
                <AppInput v-model:value="htmlLinkAttribute" placeholder="href" />
              </label>
              <label>
                <span>摘要</span>
                <AppInput v-model:value="htmlSummarySelector" placeholder="例如 p" />
              </label>
              <label>
                <span>发布时间</span>
                <AppInput v-model:value="htmlPublishedTimeSelector" placeholder="例如 time" />
              </label>
              <label>
                <span>时间属性</span>
                <AppInput v-model:value="htmlPublishedTimeAttribute" placeholder="例如 datetime" />
              </label>
              <label>
                <span>图片</span>
                <AppInput v-model:value="htmlImageSelector" placeholder="例如 img" />
              </label>
              <label>
                <span>图片属性</span>
                <AppInput v-model:value="htmlImageAttribute" placeholder="例如 src 或 data-src" />
              </label>
            </div>
          </details>
          <div v-if="htmlPreview?.samples.length" class="inspiration-add-rss-samples">
            <span>预览结果</span>
            <ul>
              <li v-for="sample in htmlPreview.samples" :key="`${sample.url}-${sample.title}`">
                {{ sample.title }}
              </li>
            </ul>
          </div>
        </div>

        <div v-else class="inspiration-add-rss-complete">
          <span>
            <Check v-if="opmlImportStatus === 'completed'" aria-hidden="true" />
            <LoaderCircle
              v-else-if="!['failed', 'canceled'].includes(opmlImportStatus)"
              class="animate-spin"
              aria-hidden="true"
            />
            <Rss v-else aria-hidden="true" />
          </span>
          <strong>
            {{
              opmlImportStatus === "completed"
                ? "OPML 导入完成"
                : opmlImportStatus === "failed"
                  ? "OPML 导入失败"
                  : opmlImportStatus === "canceled"
                    ? "OPML 导入已取消"
                    : "正在导入 OPML"
            }}
          </strong>
          <p>{{ completionMessage }}</p>
        </div>

        <AppAlert v-if="addRssError" type="error" show-icon :message="addRssError" />
      </div>

      <template #footer>
        <AppButton
          v-if="addRssStep === 'source'"
          @click="addRssModalOpen = false"
        >
          取消
        </AppButton>
        <template v-else-if="addRssStep === 'feed'">
          <AppButton @click="returnToAddRssSource">返回</AppButton>
          <AppButton type="primary" :loading="addRssLoading" @click="createCustomFeed">
            添加并订阅
          </AppButton>
        </template>
        <template v-else-if="addRssStep === 'template'">
          <AppButton @click="returnToAddRssSource">返回</AppButton>
          <AppButton type="primary" :loading="templateCreating" @click="createTemplateFeed">
            创建并订阅
          </AppButton>
        </template>
        <template v-else-if="addRssStep === 'opml'">
          <AppButton @click="returnToAddRssSource">返回</AppButton>
          <AppButton
            v-if="!opmlPreview"
            type="primary"
            :loading="addRssLoading"
            @click="previewOpmlFile"
          >
            预览文件
          </AppButton>
          <AppButton
            v-else
            type="primary"
            :loading="addRssLoading"
            @click="submitOpmlImport"
          >
            导入 {{ opmlSelectedKeys.length }} 个订阅
          </AppButton>
        </template>
        <template v-else-if="addRssStep === 'html'">
          <AppButton @click="returnToAddRssSource">返回</AppButton>
          <AppButton :loading="addRssLoading" @click="previewHtmlFeed">
            <WandSparkles aria-hidden="true" />
            预览
          </AppButton>
          <AppButton
            v-if="htmlPreview"
            type="primary"
            :loading="addRssLoading"
            @click="createHtmlFeed"
          >
            添加并订阅
          </AppButton>
        </template>
        <AppButton
          v-else
          type="primary"
          @click="addRssModalOpen = false"
        >
          完成
        </AppButton>
      </template>
    </AppModal>
  </section>
</template>
