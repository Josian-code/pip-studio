<script setup lang="ts">
import { computed, inject, onBeforeUnmount, onMounted, ref, watch, type Ref } from "vue";
import { useRoute, useRouter } from "vue-router";
import {
  RefreshCw,
  Search,
} from "lucide-vue-next";

import { getAccountProfileSnapshot, getPlatformAccountIdentity } from "@/features/account";
import { adoptCreativeInspiration, recoverCreativeInspirationAdoption } from "@/features/content/creation";
import type { CreationContentType, CreationMode, CreativeInspirationAdoptPayload } from "@/features/content/creation";
import { appMessage as message } from "@/shared/lib/notification";
import { AppAlert, AppButton, AppInput, AppModal, AppSegmented, AppSelect, AppTextarea } from "@/shared/ui";
import { recommendCreationAccounts } from "../api/creation-subscription.api";
import type { CreationAccountSuggestion } from "../api/creation-subscription.api";
import type { InspirationImageMediaItem, InspirationSubscriptionItem } from "../api";
import { useSubscriptionWorkspaceRuntime } from "../model/runtime/useSubscriptionWorkspaceRuntime";
import { pruneSubscriptionVideoProgress } from "../model/subscriptionVideoProgress";
import { socialQuote } from "../lib/social-post";
import { useSubscriptionExpansionRuntime } from "../model/runtime/useSubscriptionExpansionRuntime";
import { clearPendingAdoption, readPendingAdoption, savePendingAdoption } from "../model/pendingInspirationAdoption";
import type { PendingInspirationAdoption } from "../model/pendingInspirationAdoption";
import SubscriptionExpansionPanel from "./SubscriptionExpansionPanel.vue";
import ArticleSubscriptionFeed from "./feed/ArticleSubscriptionFeed.vue";
import ImageSubscriptionFeed from "./feed/ImageSubscriptionFeed.vue";
import SocialSubscriptionFeed from "./feed/SocialSubscriptionFeed.vue";
import VideoSubscriptionFeed from "./feed/VideoSubscriptionFeed.vue";
import InspirationContentDetailDrawer from "./content/InspirationContentDetailDrawer.vue";

const {
  keyword,
  unreadOnly,
  unreadIds,
  savedView,
  markResultsRead,
  feedItems,
  imageItems,
  workspaceRef,
  subscriptionStore,
  subscriptionType,
  imageWorkspace,
  workspaceLoading,
  workspaceRefreshing,
  workspaceHasMore,
  detailOpen,
  loaderRef,
  loadTimeline,
  refreshTimeline,
  onFeedWindowChange,
  openFeedItem,
  openOriginal,
} = useSubscriptionWorkspaceRuntime();
const marking = ref(false);
async function markCurrentResults() {
  if (marking.value || !unreadIds.value.length) return;
  marking.value = true;
  try {
    await markResultsRead();
    message.success("当前列表已标为已读");
  } catch (error) {
    message.error(error instanceof Error ? error.message : "标记已读失败");
  } finally {
    marking.value = false;
  }
}

let progressCleanup: number;
onMounted(() => {
  pruneSubscriptionVideoProgress();
  progressCleanup = window.setInterval(pruneSubscriptionVideoProgress, 60_000);
});
onBeforeUnmount(() => window.clearInterval(progressCleanup));

const visibleCount = computed(() => imageWorkspace.value ? imageItems.value.length : feedItems.value.length);
const readerDetail = computed(() => {
  const detail = subscriptionStore.subscriptionDetail;
  if (!detail || detail.inspirationType !== "social" || socialQuote(detail)) return detail;
  const row = feedItems.value.find(item => String(item.itemId) === String(detail.itemId) && String(item.channelId) === String(detail.channelId));
  const quote = row && socialQuote(row);
  return quote ? { ...detail, postLinks: [...(detail.postLinks || []), quote] } : detail;
});

const activeFeedComponent = computed(() => ({
  article: ArticleSubscriptionFeed,
  audio: ArticleSubscriptionFeed,
  image: ArticleSubscriptionFeed,
  social: SocialSubscriptionFeed,
  video: VideoSubscriptionFeed,
}[subscriptionType.value || "article"]));

const route = useRoute();
const router = useRouter();
const shellSession = inject<Ref<{
  activeWorkspaceId?: string | number | null;
  authenticated?: boolean;
  permissions?: string[];
  user?: { id?: string | number };
} | null> | null>("shellSession", null);
const workspaceId = computed(() => String(shellSession?.value?.activeWorkspaceId ?? ""));
const operatorId = computed(() => String(shellSession?.value?.user?.id ?? ""));
const identity = computed(() => `${workspaceId.value}:${shellSession?.value?.user?.id ?? ""}:${
  shellSession?.value?.authenticated ?? false}`);
const creationOpen = ref(false);
const creationSource = ref<{ itemId: string; title: string } | null>(null);
const creationMode = ref<CreationMode>("general");
const contentType = ref<CreationContentType>("article");
const selectedAccountId = ref("");
const userAngle = ref("");
const accountSuggestions = ref<CreationAccountSuggestion[]>([]);
const accountLoading = ref(false);
const accountError = ref("");
const adoptionBusy = ref(false);
const directionRequirements = ref("");
const expansion = useSubscriptionExpansionRuntime({
  workspaceId,
  identity,
  authenticated: computed(() => Boolean(shellSession?.value?.authenticated)),
  writable: computed(() => Boolean(shellSession?.value?.permissions?.includes("content.write"))),
  sourceId: computed(() => creationSource.value?.itemId ?? ""),
  creationMode, accountId: selectedAccountId, contentType, userRequirements: directionRequirements,
  onRestoreSource: (itemId, title) => {
    if (creationSource.value?.itemId === itemId) creationSource.value = { itemId, title };
  },
});
const {
  snapshot: expansionSnapshot, candidate: selectedCandidate,
} = expansion;
const expansionContextChanged = computed(() => Boolean(expansionSnapshot.value &&
  (expansionSnapshot.value.creationMode !== creationMode.value ||
    (expansionSnapshot.value.accountId || "") !== (creationMode.value === "social" ? selectedAccountId.value : "") ||
    expansionSnapshot.value.contentType !== contentType.value)));
let accountRequest = 0;
const pendingAdoption = ref<PendingInspirationAdoption | null>(null);
/** 详情入口只决定用途；来源采用方式固定为 inspiration。 */
const modeOptions = [
  { label: "通用创作", value: "general" },
  { label: "社交媒体", value: "social" },
];
/** 本版仅图文和图片具备真实工作区。 */
const formOptions = [
  { label: "图文", value: "article" },
  { label: "图片", value: "image" },
];
const eligibleAccounts = computed(() => accountSuggestions.value.filter(
  (account) => account.contentTypes.includes(contentType.value)
));
const accountOptions = computed(() => [
  { label: "稍后选择账号", value: "" },
  ...eligibleAccounts.value.map((account) => ({
    label: `${account.accountName || "未命名账号"} · ${account.platformName}`,
    value: account.accountId,
  })),
]);

watch(identity, () => {
  accountRequest++;
  accountSuggestions.value = [];
  selectedAccountId.value = "";
  creationSource.value = null;
  creationOpen.value = false;
  pendingAdoption.value = shellSession?.value?.authenticated
    ? readPendingAdoption("subscription", workspaceId.value, operatorId.value) : null;
  if (pendingAdoption.value) {
    creationSource.value = { itemId: pendingAdoption.value.sourceId, title: "恢复原订阅灵感" };
    creationOpen.value = true;
    void recoverPendingAdoption();
  }
}, { flush: "sync", immediate: true });
watch(contentType, () => { selectedAccountId.value = ""; });
watch(selectedCandidate, (candidate) => {
  if (candidate) userAngle.value = candidate.coreViewpoint;
});
watch(identity, () => {
  const itemId = String(route.query["subscriptionExpansionItemId"] ?? "");
  if (!creationSource.value && shellSession?.value?.authenticated &&
      String(route.query["subscriptionExpansionWorkspaceId"] ?? "") === workspaceId.value &&
      /^[1-9]\d*$/.test(itemId) && route.query["subscriptionExpansionRequestId"]) {
    creationSource.value = { itemId, title: "恢复原订阅灵感" };
    creationOpen.value = true;
  }
}, { immediate: true });

async function openCreation(item?: InspirationSubscriptionItem | InspirationImageMediaItem) {
  if (String(item?.itemId || "").startsWith("preview-")) {
    message.info("这条内容正在同步，完成后即可创作");
    return;
  }
  if (pendingAdoption.value) {
    message.error("原采用请求仍待核对，请先恢复原结果");
    return;
  }
  const source = item || subscriptionStore.subscriptionDetail;
  if (!source || !workspaceId.value) {
    message.error("请先选择工作空间");
    return;
  }
  creationSource.value = { itemId: String(source.itemId), title: source.title };
  creationMode.value = "general";
  contentType.value = "article";
  selectedAccountId.value = "";
  userAngle.value = "";
  directionRequirements.value = "";
  creationOpen.value = true;
  const currentWorkspace = workspaceId.value;
  const currentIdentity = identity.value;
  const request = ++accountRequest;
  accountSuggestions.value = [];
  accountError.value = "";
  accountLoading.value = true;
  try {
    const suggestions = await recommendCreationAccounts({
      workspaceId: currentWorkspace, channelItemId: String(source.itemId),
    });
    if (request === accountRequest && workspaceId.value === currentWorkspace && identity.value === currentIdentity) {
      accountSuggestions.value = suggestions;
    }
  } catch (error) {
    if (request === accountRequest) {
      accountError.value = error instanceof Error ? error.message : "账号推荐暂不可用";
    }
  } finally {
    if (request === accountRequest) accountLoading.value = false;
  }
}

async function finishAdoption(briefId: string, pending: PendingInspirationAdoption) {
  const currentIdentity = identity.value;
  if (!shellSession?.value?.authenticated || workspaceId.value !== pending.payload.workspaceId ||
      pendingAdoption.value?.payload.requestId !== pending.payload.requestId) return false;
  const navigationFailure = await router.push({
    path: "/creation",
    query: {
      workspaceId: pending.payload.workspaceId, briefId, fromIdeas: "1",
      ideasSubscriptionItemId: pending.sourceId,
      ideasType: String(route.query["type"] || "article"),
      ideasSubscriptionType: String(route.query["subscriptionType"] || ""),
      ideasChannelId: String(route.query["channelId"] || ""),
      ideasPlatformId: String(route.query["platformId"] || ""),
    },
  });
  if (navigationFailure || identity.value !== currentIdentity ||
      pendingAdoption.value?.payload.requestId !== pending.payload.requestId) return false;
  clearPendingAdoption("subscription", pending.payload.workspaceId, operatorId.value, pending.payload.requestId);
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
    return Boolean(result.observed && result.briefId && await finishAdoption(result.briefId, pending));
  } catch (error) {
    message.error(error instanceof Error ? error.message : "原采用请求暂无法核对");
    return false;
  } finally {
    adoptionBusy.value = false;
    if (identity.value !== currentIdentity && pendingAdoption.value) void recoverPendingAdoption();
  }
}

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

async function adoptSubscription() {
  if (adoptionBusy.value) return;
  const itemId = creationSource.value?.itemId || "";
  const currentWorkspace = workspaceId.value;
  const currentIdentity = identity.value;
  if (!/^[1-9]\d*$/.test(itemId) || !shellSession?.value?.authenticated ||
      !shellSession.value.permissions?.includes("content.write") || !currentWorkspace) {
    message.error("当前工作空间没有创作权限");
    return;
  }
  const accountId = creationMode.value === "social" ? selectedAccountId.value : "";
  const mode = creationMode.value;
  const form = contentType.value;
  const angle = userAngle.value.trim();
  const requirements = directionRequirements.value.trim();
  const selection = selectedCandidate.value && expansionSnapshot.value?.status === "completed"
    ? { sessionId: expansionSnapshot.value.sessionId, sessionKind: "subscription" as const,
        candidateId: String(selectedCandidate.value.candidateId) }
    : { channelItemId: itemId };
  const key = JSON.stringify({
    currentWorkspace, itemId, creationMode: mode, contentType: form,
    accountId, userAngle: angle, requirements, selection,
  });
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
    if (accountId) {
      const query = { workspaceId: currentWorkspace, accountId };
      const [account, profile] = await Promise.all([
        getPlatformAccountIdentity(query), getAccountProfileSnapshot(query),
      ]);
      if (account.identityVersion !== profile.identityVersion) {
        throw new Error("账号画像已变化，请重新选择");
      }
      if (identity.value !== currentIdentity || workspaceId.value !== currentWorkspace || creationSource.value?.itemId !== itemId ||
          creationMode.value !== mode || contentType.value !== form ||
          selectedAccountId.value !== accountId || userAngle.value.trim() !== angle ||
          directionRequirements.value.trim() !== requirements) return;
      accountVersions = {
        accountId, expectedIdentityVersion: account.identityVersion,
        expectedProfileVersion: profile.profileVersion,
      };
    }
    if (identity.value !== currentIdentity || creationSource.value?.itemId !== itemId ||
        creationMode.value !== mode || contentType.value !== form || userAngle.value.trim() !== angle ||
        directionRequirements.value.trim() !== requirements) return;
    const pending: PendingInspirationAdoption = {
      key, sourceId: itemId,
      payload: {
        workspaceId: currentWorkspace, requestId: crypto.randomUUID(), ...selection,
        creationMode: mode, contentType: form, userAngle: angle,
        ...(requirements ? { requirements: { notes: requirements } } : {}), ...accountVersions,
      },
    };
    savePendingAdoption("subscription", currentWorkspace, operatorId.value, pending);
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
</script>

<template>
  <section ref="workspaceRef" class="inspiration-subscription-view">
    <div v-if="pendingAdoption" class="inspiration-adoption-recovery">
      <AppAlert type="warning" show-icon
        message="原灵感采用请求待核对，请恢复或重试原请求，不要重新选择其他方向。" />
      <AppButton :disabled="adoptionBusy" :loading="adoptionBusy"
        @click="retryPendingAdoption">核对并重试原请求</AppButton>
    </div>
    <section class="inspiration-filter-panel" aria-label="订阅筛选">
      <div class="inspiration-search-line">
        <span class="inspiration-filter-label">搜索</span>
        <div class="inspiration-search-control studio-workspace-search-group">
          <label class="inspiration-search studio-workspace-search">
            <Search aria-hidden="true" />
            <AppInput
              v-model:value="keyword"
              type="search"
              :placeholder="savedView ? '搜索标题、频道或笔记' : '搜索订阅标题、作者或摘要'"
              aria-label="搜索订阅内容"
              @keydown.enter.prevent="loadTimeline"
            />
          </label>
          <AppButton
            type="primary"
            class="inspiration-search-action studio-workspace-button-4char"
            @click="loadTimeline"
          >
            搜索
          </AppButton>
        </div>
      </div>
    </section>

    <AppAlert
      v-if="subscriptionStore.timelineError"
      type="error"
      show-icon
      :message="subscriptionStore.timelineError"
    />
    <section
      class="inspiration-result-section"
      aria-label="订阅结果"
      :aria-busy="workspaceLoading || workspaceRefreshing"
    >
      <header class="inspiration-result-head">
        <strong>
          {{ visibleCount ? `${visibleCount} 条` : workspaceLoading ? "" : "暂无结果" }}
        </strong>
        <div class="flex-wrap">
          <AppButton size="small" :type="unreadOnly ? 'primary' : 'default'" :aria-pressed="unreadOnly"
            @click="unreadOnly = !unreadOnly">只看未读</AppButton>
          <AppButton v-if="!savedView" size="small" :loading="marking"
            :disabled="workspaceLoading || workspaceRefreshing || !unreadIds.length" @click="markCurrentResults">
            全部已读
          </AppButton>
          <AppButton size="small" :loading="workspaceLoading || workspaceRefreshing" @click="refreshTimeline()">
            <RefreshCw aria-hidden="true" />刷新列表
          </AppButton>
        </div>
      </header>

      <div v-if="savedView && feedItems.length" class="grid gap-3">
        <article v-for="item in feedItems" :key="item.itemId" class="studio-card-base flex flex-wrap items-center gap-3 p-4">
          <div class="min-w-0 flex-1">
            <button type="button" :disabled="item.archived" class="text-left font-medium"
              @click="openFeedItem(item)">{{ item.title }}</button>
            <p class="text-xs opacity-70">
              {{ item.channelName }} · {{ item.feedTime?.replace("T", " ").slice(0, 16) }}
              <span v-if="item.archived"> · 仅保留来源</span>
              <span v-else-if="item.unread"> · 未读</span>
            </p>
            <p v-if="item.note" class="mt-2 whitespace-pre-wrap break-words">{{ item.note }}</p>
          </div>
          <AppButton v-if="item.sourceUrl" size="small" @click="openOriginal(item)">查看原文</AppButton>
        </article>
      </div>
      <ImageSubscriptionFeed
        v-else-if="imageWorkspace && imageItems.length"
        :items="imageItems"
        @create="openCreation"
        @window-change="onFeedWindowChange"
        @open="openFeedItem"
        @original="openOriginal"
      />

      <component
        :is="activeFeedComponent"
        :key="subscriptionType || 'article'"
        v-bind="subscriptionType === 'audio' ? { audio: true } : {}"
        v-else-if="!imageWorkspace && feedItems.length"
        :items="feedItems"
        @create="openCreation"
        @window-change="onFeedWindowChange"
        @open="openFeedItem"
        @original="openOriginal"
      />

      <section
        v-else-if="!workspaceLoading && !workspaceRefreshing && !workspaceHasMore"
        class="inspiration-empty"
      >
        <strong>{{ unreadOnly ? "没有未读内容" : savedView ? "暂无匹配的资料" : "还没有订阅内容" }}</strong>
        <p v-if="!savedView && !unreadOnly">当前频道尚未采集到内容，可以调整搜索词，或从左侧菜单新增订阅。</p>
      </section>

      <div
        v-if="workspaceHasMore"
        ref="loaderRef"
        class="inspiration-infinite-sentinel"
        aria-live="polite"
      >
        <span v-if="workspaceLoading">正在加载更多订阅</span>
      </div>
    </section>

    <InspirationContentDetailDrawer
      v-model:open="detailOpen"
      :detail="readerDetail"
      :error="subscriptionStore.subscriptionDetailError"
      :loading="subscriptionStore.subscriptionDetailLoading"
      :show-create="true"
      :creating="adoptionBusy"
      @create="openCreation()"
    >
      <template v-if="readerDetail?.note" #after-heading>
        <p class="whitespace-pre-wrap break-words">{{ readerDetail.note }}</p>
      </template>
    </InspirationContentDetailDrawer>
    <AppModal
      v-model:open="creationOpen"
      title="根据这条灵感创作"
      ok-text="进入创作"
      :confirm-loading="adoptionBusy"
      @ok="adoptSubscription"
    >
      <div class="inspiration-creation-fields">
        <strong>{{ creationSource?.title }}</strong>
        <label>
          <span>创作模式</span>
          <AppSegmented
            aria-label="创作模式"
            :options="modeOptions"
            :value="creationMode"
            @update:value="creationMode = $event as CreationMode"
          />
        </label>
        <label>
          <span>内容形式</span>
          <AppSegmented
            aria-label="内容形式"
            :options="formOptions"
            :value="contentType"
            @update:value="contentType = $event as CreationContentType"
          />
        </label>
        <label v-if="creationMode === 'social'">
          <span>目标账号</span>
          <AppSelect
            :value="selectedAccountId"
            :options="accountOptions"
            placeholder="稍后选择账号"
            @update:value="selectedAccountId = String($event || '')"
          />
          <small v-if="accountLoading">正在查找匹配账号</small>
          <small v-else-if="accountError">{{ accountError }}，可稍后选择账号</small>
          <small v-else-if="!eligibleAccounts.length">暂无匹配账号，可进入工作区后选择</small>
          <small v-else-if="selectedAccountId">
            {{ eligibleAccounts.find((account) => account.accountId === selectedAccountId)?.reasons.join("；") }}
          </small>
        </label>
        <label>
          <span>方向要求（可选）</span>
          <AppTextarea v-model:value="directionRequirements" :maxlength="2000" :rows="2" />
        </label>
        <p v-if="expansionContextChanged" role="status">
          本轮方向来自切换前的账号或内容形式；可继续采用，创作条件会按当前选择重新核对。
        </p>
        <SubscriptionExpansionPanel :runtime="expansion" :locked="adoptionBusy || !!pendingAdoption" />
        <label>
          <span>我的角度（可选）</span>
          <AppTextarea v-model:value="userAngle" :maxlength="4000" :rows="2" />
        </label>
      </div>
    </AppModal>
  </section>
</template>
