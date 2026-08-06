<script setup lang="ts">
import { computed } from "vue";
import {
  RefreshCw,
  Search,
} from "lucide-vue-next";

import { AppAlert, AppButton, AppInput } from "@/shared/ui";
import { useSubscriptionWorkspaceRuntime } from "../model/runtime/useSubscriptionWorkspaceRuntime";
import ArticleSubscriptionFeed from "./feed/ArticleSubscriptionFeed.vue";
import AudioSubscriptionFeed from "./feed/AudioSubscriptionFeed.vue";
import ImageSubscriptionFeed from "./feed/ImageSubscriptionFeed.vue";
import SocialSubscriptionFeed from "./feed/SocialSubscriptionFeed.vue";
import VideoSubscriptionFeed from "./feed/VideoSubscriptionFeed.vue";
import InspirationContentDetailDrawer from "./content/InspirationContentDetailDrawer.vue";

const {
  keyword,
  workspaceRef,
  subscriptionStore,
  subscriptionType,
  imageWorkspace,
  workspaceItems,
  workspaceLoading,
  workspaceRefreshing,
  workspaceHasMore,
  detailOpen,
  resultLabel,
  loaderRef,
  loadTimeline,
  refreshTimeline,
  openFeedItem,
  openOriginal,
  openTopicExpansion,
} = useSubscriptionWorkspaceRuntime();

const activeFeedComponent = computed(() => ({
  article: ArticleSubscriptionFeed,
  audio: AudioSubscriptionFeed,
  image: ArticleSubscriptionFeed,
  social: SocialSubscriptionFeed,
  video: VideoSubscriptionFeed,
}[subscriptionType.value || "article"]));
</script>

<template>
  <section ref="workspaceRef" class="inspiration-subscription-view">
    <section class="inspiration-filter-panel" aria-label="订阅筛选">
      <div class="inspiration-search-line">
        <span class="inspiration-filter-label">搜索</span>
        <div class="inspiration-search-control studio-workspace-search-group">
          <label class="inspiration-search studio-workspace-search">
            <Search aria-hidden="true" />
            <AppInput
              v-model:value="keyword"
              type="search"
              placeholder="搜索订阅标题、作者或摘要"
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
        <div>
          <span>{{ resultLabel }}</span>
          <strong>
            {{
              workspaceLoading && !workspaceItems.length
                ? " "
                : workspaceItems.length
                  ? `${workspaceItems.length} 条`
                  : "暂无结果"
            }}
          </strong>
        </div>
        <AppButton
          size="small"
          :loading="workspaceLoading || workspaceRefreshing"
          @click="refreshTimeline()"
        >
          <RefreshCw aria-hidden="true" />
          刷新列表
        </AppButton>
      </header>

      <ImageSubscriptionFeed
        v-if="imageWorkspace && subscriptionStore.imageTimeline.length"
        :items="subscriptionStore.imageTimeline"
        @expand="openTopicExpansion"
        @open="openFeedItem"
        @original="openOriginal"
      />

      <component
        :is="activeFeedComponent"
        v-else-if="!imageWorkspace && subscriptionStore.timeline.length"
        :items="subscriptionStore.timeline"
        @expand="openTopicExpansion"
        @open="openFeedItem"
        @original="openOriginal"
      />

      <section
        v-else-if="!workspaceLoading && !workspaceRefreshing && !workspaceHasMore"
        class="inspiration-empty"
      >
        <strong>还没有订阅内容</strong>
        <p>当前频道尚未采集到内容，可以调整搜索词，或从左侧菜单新增订阅。</p>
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
      :detail="subscriptionStore.subscriptionDetail"
      :error="subscriptionStore.subscriptionDetailError"
      :loading="subscriptionStore.subscriptionDetailLoading"
    />
  </section>
</template>
