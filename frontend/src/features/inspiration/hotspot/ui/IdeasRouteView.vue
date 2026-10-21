<script setup lang="ts">
import { computed, inject, ref, watch, type Ref } from "vue";
import { useRoute, useRouter } from "vue-router";
import { appMessage as message } from "@/shared/lib/notification";
import { adoptCreativeInspiration, recoverCreativeInspirationAdoption } from "@/features/content/creation";
import type { CreativeInspirationAdoptPayload } from "@/features/content/creation";
import { getAccountProfileSnapshot, getPlatformAccountIdentity } from "@/features/account";
import { AppAlert, AppButton } from "@/shared/ui";

import IdeasPageView from "./IdeasPageView.vue";
import type { HotspotAdoptionAction } from "./IdeasPageView.vue";
import { recommendCreationAccounts } from "../../api/creation-subscription.api";
import type { CreationAccountSuggestion } from "../../api/creation-subscription.api";
import { useIdeasPageRuntime } from "../model/runtime/useIdeasPageRuntime";
import { useInspirationFollowStore } from "../../model/inspiration.follow.store";
import { clearPendingAdoption, readPendingAdoption, savePendingAdoption } from "../../model/pendingInspirationAdoption";
import type { PendingInspirationAdoption } from "../../model/pendingInspirationAdoption";
import type { InspirationFollow, InspirationTargetId } from "../../api";

const router = useRouter();
const route = useRoute();
const followStore = useInspirationFollowStore();
const shellSession = inject<Ref<{
  activeWorkspaceId?: string | number | null;
  authenticated?: boolean;
  permissions?: string[];
  user?: { id?: string | number };
} | null> | null>("shellSession", null);
const workspaceId = computed(() => String(shellSession?.value?.activeWorkspaceId ?? ""));
const operatorId = computed(() => String(shellSession?.value?.user?.id ?? ""));
const identity = computed(() => `${workspaceId.value}:${operatorId.value}:${shellSession?.value?.authenticated ?? false}`);
const followLoadingTarget = ref("");
const adoptionBusy = ref(false);
const accountRecommendations = ref<CreationAccountSuggestion[]>([]);
const accountRecommendationBusy = ref(false);
const accountRecommendationError = ref("");
let accountRecommendationRequest = 0;
const pendingAdoption = ref<PendingInspirationAdoption | null>(null);
const {
  activeChannel,
  activeIndustry,
  activePlatform,
  activeSort,
  hasItems,
  heatLabel,
  heatSourceLabel,
  ideaColumns,
  ideaImage,
  ideaTags,
  ideaTime,
  ideaTitle,
  ideaUrl,
  industryOptions,
  loaderRef,
  closeHotspotDetail,
  ensureHotspotSourceContent,
  loadHotspotSource,
  openIdea,
  onHotspotWindowChange,
  openHotspotExpansion,
  openHotspotDetail,
  platformChannelOptions,
  platformOptions,
  previewHotspotArticle,
  publishedEnd,
  publishedStart,
  refreshHotspots,
  searchKeyword,
  selectHotspotExpansionItem,
  sourceLabel,
  state,
  syncRouteFilters,
  switchChannel,
  switchIndustry,
  switchPlatform,
  switchSort,
  submitSearch,
} = useIdeasPageRuntime({
  initialPlatformId: String(route.query["platformId"] || ""),
  initialChannelId: String(route.query["channelId"] || ""),
  initialPlatformKey: String(route.query["platformKey"] || ""),
  initialChannelKey: String(route.query["channelKey"] || "all"),
  router,
  notify: message,
});

const routeFilters = computed(() => ({
  channelId: String(route.query["channelId"] || "") || undefined,
  channelKey: String(route.query["channelKey"] || "") || undefined,
  platformId: String(route.query["platformId"] || "") || undefined,
  platformKey: String(route.query["platformKey"] || "") || undefined,
}));
const focusHotspotId = computed(() => {
  const value = route.query["focusHotspotId"];
  return typeof value === "string" && /^[1-9]\d{0,18}$/.test(value) ? value : "";
});

watch(focusHotspotId, (id) => {
  if (id) void openHotspotDetail({ id });
}, { immediate: true });

watch(
  routeFilters,
  (nextFilters) => {
    void syncRouteFilters(nextFilters);
  },
  { deep: true }
);

const activeChannelOption = computed(() => {
  const routeChannelId = String(route.query["channelId"] || "");
  if (routeChannelId) {
    return platformChannelOptions.value.find(
      (item) => String(item.channelId || "") === routeChannelId
    );
  }
  return platformChannelOptions.value.find((item) => item.key === activeChannel.value);
});
const activePlatformOption = computed(() => {
  const routePlatformId = String(route.query["platformId"] || "");
  if (routePlatformId) {
    return platformOptions.value.find(
      (item) => String(item.platformId || "") === routePlatformId
    );
  }
  if (activeChannelOption.value?.platformId !== undefined) {
    return platformOptions.value.find(
      (item) => String(item.platformId || "") === String(activeChannelOption.value?.platformId)
    );
  }
  return platformOptions.value.find((item) => item.key === activePlatform.value);
});
const activePlatformFollow = computed(() =>
  findFollow("platform", activePlatformOption.value?.platformId)
);

const ideasPageProps = computed(() => ({
  activeChannel: activeChannel.value,
  activeIndustry: activeIndustry.value,
  activePlatform: activePlatform.value,
  activeSort: activeSort.value,
  channelOptions: platformChannelOptions.value,
  hasItems: hasItems.value,
  heatLabel,
  heatSourceLabel,
  ideaColumns: ideaColumns.value,
  ideaImage,
  ideaTags,
  ideaTime,
  ideaTitle,
  ideaUrl,
  industryOptions: industryOptions.value,
  platformFollowAvailable: Boolean(activePlatformOption.value?.platformId),
  platformFollowed: Boolean(activePlatformFollow.value),
  platformFollowLoading: followLoadingTarget.value === "platform",
  platformFollowLabel: activePlatformOption.value?.platformName || "",
  platformOptions: platformOptions.value,
  publishedEnd: publishedEnd.value,
  publishedStart: publishedStart.value,
  searchKeyword: searchKeyword.value,
  sourceLabel,
  state,
  adoptionBusy: adoptionBusy.value,
  accountRecommendations: accountRecommendations.value,
  accountRecommendationBusy: accountRecommendationBusy.value,
  accountRecommendationError: accountRecommendationError.value,
  workspaceId: workspaceId.value,
  identity: identity.value,
  authenticated: Boolean(shellSession?.value?.authenticated),
  writable: Boolean(shellSession?.value?.permissions?.includes("content.write")),
}));

function findFollow(targetType: "platform" | "channel", targetId: InspirationTargetId | undefined) {
  if (targetId === undefined) return undefined;
  return followStore.follows.find(
    (item) =>
      item.followScene === "hotlist" &&
      item.targetType === targetType &&
      String(item.targetId) === String(targetId)
  );
}

async function toggleHotlistFollow() {
  const targetId = activePlatformOption.value?.platformId;
  if (targetId === undefined || followLoadingTarget.value) return;
  followLoadingTarget.value = "platform";
  try {
    const follow: InspirationFollow | undefined = activePlatformFollow.value;
    if (follow) {
      await followStore.cancelFollow(follow.followId);
      message.success("已取消收藏平台");
    } else {
      await followStore.followTarget("platform", targetId, "hotlist", "hotlist");
      message.success("已收藏平台");
    }
  } catch (error) {
    message.error(error instanceof Error ? error.message : "收藏操作失败");
  } finally {
    followLoadingTarget.value = "";
  }
}

function setLoaderElement(element: HTMLElement | null) {
  loaderRef.value = element;
}

function openCreationForHotspot(item: Parameters<typeof openHotspotExpansion>[0]) {
  void openHotspotExpansion(item);
  const hotspotItemId = String(item.id ?? "");
  const workspaceId = String(shellSession?.value?.activeWorkspaceId ?? "");
  const request = ++accountRecommendationRequest;
  accountRecommendations.value = [];
  accountRecommendationError.value = "";
  accountRecommendationBusy.value = false;
  if (!/^[1-9]\d*$/.test(hotspotItemId) || !workspaceId) return;
  accountRecommendationBusy.value = true;
  void recommendCreationAccounts({ workspaceId, hotspotItemId })
    .then((accounts) => {
      if (request === accountRecommendationRequest &&
        String(shellSession?.value?.activeWorkspaceId ?? "") === workspaceId) accountRecommendations.value = accounts;
    })
    .catch((error: unknown) => {
      if (request === accountRecommendationRequest) {
        accountRecommendationError.value = error instanceof Error ? error.message : "账号推荐暂不可用";
      }
    })
    .finally(() => {
      if (request === accountRecommendationRequest) accountRecommendationBusy.value = false;
    });
}

async function finishAdoption(briefId: string, pending: PendingInspirationAdoption) {
  const workspace = pending.payload.workspaceId;
  const currentIdentity = identity.value;
  if (workspaceId.value !== workspace || !shellSession?.value?.authenticated ||
      pendingAdoption.value?.payload.requestId !== pending.payload.requestId) return false;
  const navigationFailure = await router.push({
    path: "/creation",
    query: {
      workspaceId: workspace,
      briefId,
      fromIdeas: "1",
      ideasHotspotId: pending.sourceId,
      ideasPlatformId: routeFilters.value.platformId,
      ideasChannelId: routeFilters.value.channelId,
      ideasPlatformKey: routeFilters.value.platformKey,
      ideasChannelKey: routeFilters.value.channelKey,
    },
  });
  if (navigationFailure || identity.value !== currentIdentity ||
      pendingAdoption.value?.payload.requestId !== pending.payload.requestId) return false;
  clearPendingAdoption("hotspot", workspace, operatorId.value, pending.payload.requestId);
  pendingAdoption.value = null;
  return true;
}

async function recoverPendingAdoption() {
  const pending = pendingAdoption.value;
  if (!pending || !shellSession?.value?.authenticated || adoptionBusy.value) return false;
  const currentIdentity = identity.value;
  adoptionBusy.value = true;
  try {
    const result = await recoverCreativeInspirationAdoption({
      workspaceId: pending.payload.workspaceId, requestId: pending.payload.requestId,
    });
    if (identity.value !== currentIdentity ||
        pendingAdoption.value?.payload.requestId !== pending.payload.requestId) return false;
    if (result.observed && result.briefId) {
      return finishAdoption(result.briefId, pending);
    }
    return false;
  } catch (error) {
    message.error(error instanceof Error ? error.message : "原采用请求暂无法核对");
    return false;
  } finally {
    adoptionBusy.value = false;
    if (identity.value !== currentIdentity && pendingAdoption.value) void recoverPendingAdoption();
  }
}

watch(identity, () => {
  pendingAdoption.value = shellSession?.value?.authenticated
    ? readPendingAdoption("hotspot", workspaceId.value, operatorId.value) : null;
  if (pendingAdoption.value) void recoverPendingAdoption();
}, { immediate: true });

async function retryPendingAdoption() {
  const pending = pendingAdoption.value;
  if (!pending || adoptionBusy.value) return;
  const currentIdentity = identity.value;
  if (await recoverPendingAdoption() || identity.value !== currentIdentity ||
      pendingAdoption.value?.payload.requestId !== pending.payload.requestId ||
      !shellSession?.value?.authenticated) return;
  adoptionBusy.value = true;
  try {
    const brief = await adoptCreativeInspiration(pending.payload);
    if (identity.value === currentIdentity &&
        pendingAdoption.value?.payload.requestId === pending.payload.requestId)
      await finishAdoption(brief.briefId, pending);
  } catch (error) {
    message.error(error instanceof Error ? error.message : "原采用请求结果未知，请继续核对或重试原请求");
  } finally {
    adoptionBusy.value = false;
  }
}

async function adoptHotspot(action: HotspotAdoptionAction) {
  if (adoptionBusy.value) return;
  const workspace = workspaceId.value;
  const currentIdentity = identity.value;
  if (!shellSession?.value?.authenticated || !workspace || !operatorId.value ||
    !shellSession.value.permissions?.includes("content.write")) {
    message.error("当前工作空间没有创作权限");
    return;
  }
  const key = JSON.stringify({ workspaceId: workspace, action });
  if (pendingAdoption.value) {
    if (pendingAdoption.value.key !== key) {
      message.error("原采用请求仍待核对，请先恢复原结果，避免重复创建");
      return;
    }
    await retryPendingAdoption();
    return;
  }
  adoptionBusy.value = true;
  try {
    let accountVersions: Pick<CreativeInspirationAdoptPayload,
      "accountId" | "expectedIdentityVersion" | "expectedProfileVersion"> = {};
    if (action.creationMode === "social" && action.accountId) {
      const account = await getPlatformAccountIdentity({ workspaceId: workspace, accountId: action.accountId });
      const profile = await getAccountProfileSnapshot({ workspaceId: workspace, accountId: action.accountId });
      if (account.identityVersion !== profile.identityVersion) throw new Error("账号画像已变化，请重新选择");
      if (identity.value !== currentIdentity) return;
      accountVersions = {
        accountId: action.accountId,
        expectedIdentityVersion: account.identityVersion,
        expectedProfileVersion: profile.profileVersion,
      };
    }
    const pending: PendingInspirationAdoption = {
      key, sourceId: action.hotspotItemId,
      payload: {
        workspaceId: workspace,
        requestId: crypto.randomUUID(),
        creationMode: action.creationMode,
        contentType: action.contentType,
        userAngle: action.userAngle,
        ...(action.requirements ? { requirements: action.requirements } : {}),
        ...accountVersions,
        ...(action.sessionId && action.candidateId
          ? { sessionId: action.sessionId, candidateId: action.candidateId }
          : { hotspotItemId: action.hotspotItemId }),
      },
    };
    if (identity.value !== currentIdentity || !shellSession?.value?.authenticated) return;
    savePendingAdoption("hotspot", workspace, operatorId.value, pending);
    pendingAdoption.value = pending;
    const brief = await adoptCreativeInspiration(pending.payload);
    if (identity.value === currentIdentity &&
        pendingAdoption.value?.payload.requestId === pending.payload.requestId)
      await finishAdoption(brief.briefId, pending);
  } catch (error) {
    message.error(error instanceof Error ? error.message : "灵感采用未完成，可重试原操作");
  } finally {
    adoptionBusy.value = false;
  }
}

function closeDetail() {
  closeHotspotDetail();
  if (route.query["focusHotspotId"]) {
    const { focusHotspotId: _focus, ...query } = route.query;
    void router.replace({ path: route.path, query });
  }
}

</script>

<template>
  <AppAlert v-if="pendingAdoption" type="warning" show-icon
    message="原灵感采用请求待核对，请恢复或重试原请求，不要重新选择其他方向。" />
  <AppButton v-if="pendingAdoption" :disabled="adoptionBusy" :loading="adoptionBusy"
    @click="retryPendingAdoption">核对并重试原请求</AppButton>
  <IdeasPageView
    v-bind="ideasPageProps"
    @close-hotspot-detail="closeDetail"
    @open-idea="openIdea"
    @open-hotspot-expansion="openCreationForHotspot"
    @open-hotspot-detail="openHotspotDetail"
    @preview-hotspot-article="previewHotspotArticle"
    @select-hotspot-source="loadHotspotSource"
    @fetch-hotspot-source-content="ensureHotspotSourceContent"
    @refresh-hotspots="refreshHotspots"
    @select-hotspot-expansion-item="selectHotspotExpansionItem"
    @adopt-hotspot="adoptHotspot"
    @set-loader-element="setLoaderElement"
    @window-change="onHotspotWindowChange"
    @switch-channel="switchChannel"
    @switch-industry="switchIndustry"
    @switch-platform="switchPlatform"
    @switch-sort="switchSort"
    @toggle-platform-follow="toggleHotlistFollow"
    @submit-search="submitSearch"
  />
</template>
