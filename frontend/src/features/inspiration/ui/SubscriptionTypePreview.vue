<script setup lang="ts">
import { computed } from "vue";
import { LoaderCircle, Music2, Rss } from "lucide-vue-next";

import { PlatformAvatar } from "@/entities/platform";
import { AppAlert } from "@/shared/ui";
import { formatInspirationFeedTime, inspirationMediaPosterUrl, inspirationMediaUrl } from "../model/feed-presentation";
import type { InspirationContentType, InspirationSubscriptionItem } from "../api";
import {
  SUBSCRIPTION_TYPE_OPTIONS,
  normalizeSubscriptionType,
  subscriptionTypeLabel,
} from "./subscription-type-options";
import HotspotCover from "../hotspot/ui/HotspotCover.vue";
import SubscriptionVideoPoster from "./feed/SubscriptionVideoPoster.vue";
import { socialAuthor } from "../lib/social-post";
import SocialPostText from "./content/SocialPostText.vue";
import SocialAccountAvatar from "./content/SocialAccountAvatar.vue";

const props = withDefaults(
  defineProps<{
    channelMeta?: string | undefined;
    channelName?: string | undefined;
    confirmLoading?: boolean | undefined;
    description?: string | undefined;
    emptyText?: string | undefined;
    iconSourceUrl?: string | undefined;
    platformLogoUrl?: string | undefined;
    okText?: string | undefined;
    open?: boolean | undefined;
    platformName?: string | undefined;
    previewError?: string | undefined;
    previewItems?: InspirationSubscriptionItem[] | undefined;
    previewLoading?: boolean | undefined;
    recommendationLabel?: string | undefined;
    recommendationReason?: string | undefined;
    recommendedType?: InspirationContentType | undefined;
    selectedType: InspirationContentType;
    title?: string | undefined;
  }>(),
  {
    channelMeta: "",
    channelName: "",
    confirmLoading: false,
    description: "",
    emptyText: "暂时没有可预览内容。",
    iconSourceUrl: "",
    okText: "确认",
    platformName: "",
    previewError: "",
    previewItems: () => [],
    previewLoading: false,
    recommendationLabel: "推荐",
    recommendationReason: "选择后，频道内容会按对应布局展示。",
    recommendedType: "article",
    title: "订阅分类",
  }
);

const emit = defineEmits<{
  confirm: [];
  "update:open": [open: boolean];
  "update:selectedType": [type: InspirationContentType];
}>();

const visiblePreviewItems = computed(() => props.previewItems.slice(0, 5));
const selectedTypeMeta = computed(
  () => SUBSCRIPTION_TYPE_OPTIONS.find((item) => item.value === props.selectedType) || SUBSCRIPTION_TYPE_OPTIONS[0]
);
const resolvedChannelMeta = computed(() => props.channelMeta || props.platformName || "RSS 频道");

function selectType(value: unknown) {
  emit("update:selectedType", normalizeSubscriptionType(value));
}

function previewContentCoverUrl(item: InspirationSubscriptionItem) {
  return (
    item.coverSourceUrl ||
    (props.selectedType === "video"
      ? inspirationMediaPosterUrl(item, "video") || inspirationMediaUrl(item, "image")
      : inspirationMediaUrl(item, "image")) ||
    ""
  );
}

function previewPlatformLogoUrl(item: InspirationSubscriptionItem) {
  return item.platformLogoSourceUrl || props.platformLogoUrl || props.iconSourceUrl || "";
}

function previewTime(item: InspirationSubscriptionItem) {
  return formatInspirationFeedTime(item.publishedTime || item.feedTime);
}

function previewItemKey(item: InspirationSubscriptionItem, index: number) {
  return `${item.channelId}:${item.canonicalUrl || item.sourceUrl || item.title}:${index}`;
}
</script>

<template>
  <div class="inspiration-subscribe-preview">
    <header class="inspiration-subscribe-channel-head">
      <PlatformAvatar :name="channelName || platformName || 'RSS'" :src="iconSourceUrl" :fallback-src="platformLogoUrl" size="large" />
      <div>
        <strong>{{ channelName }}</strong>
        <span>{{ resolvedChannelMeta }}</span>
      </div>
      <em>{{ recommendationLabel }} {{ subscriptionTypeLabel(recommendedType) }}</em>
    </header>
    <slot name="settings" />

    <section class="inspiration-subscribe-type-section">
      <div>
        <strong>展示为</strong>
        <span v-if="recommendationReason">{{ recommendationReason }}</span>
      </div>
      <div class="inspiration-subscribe-type-grid">
        <button
          v-for="item in SUBSCRIPTION_TYPE_OPTIONS"
          :key="item.value"
          type="button"
          :class="{ active: selectedType === item.value }"
          @click="selectType(item.value)"
        >
          <component :is="item.icon" aria-hidden="true" />
          <span>{{ item.label }}</span>
        </button>
      </div>
    </section>

    <section class="inspiration-channel-preview-section">
      <header>
        <div>
          <strong>{{ selectedTypeMeta?.label }}预览</strong>
        </div>
      </header>

      <AppAlert v-if="!previewLoading && previewError" type="warning" show-icon :message="previewError" />
      <div v-if="previewLoading" class="inspiration-channel-preview-state">
        <LoaderCircle class="animate-spin" aria-hidden="true" />
        <span>正在加载频道样本</span>
      </div>
      <template v-else-if="!previewItems.length">
        <div v-if="!previewError" class="inspiration-channel-preview-state">
          <Rss aria-hidden="true" />
          <span>{{ emptyText }}</span>
        </div>
      </template>

      <div v-else-if="selectedType === 'social'" class="inspiration-preview-social-list">
        <article v-for="(item, index) in visiblePreviewItems" :key="previewItemKey(item, index)">
          <SocialAccountAvatar
            :name="socialAuthor(item)"
            :source="item.sourceUrl || item.canonicalUrl" :platform="item.platformLogoSourceUrl || platformLogoUrl || iconSourceUrl"
          />
          <div>
            <header>
              <strong>{{ socialAuthor(item) }}</strong>
              <span>{{ previewTime(item) }}</span>
            </header>
            <SocialPostText :item="item" />
            <img
              v-if="previewContentCoverUrl(item)"
              :src="previewContentCoverUrl(item)"
              :alt="item.title"
              referrerpolicy="no-referrer"
            />
          </div>
        </article>
      </div>

      <div
        v-else-if="selectedType === 'image' || selectedType === 'video'"
        class="inspiration-preview-media-grid"
        :class="`is-${selectedType}`"
      >
        <article v-for="(item, index) in visiblePreviewItems" :key="previewItemKey(item, index)">
          <SubscriptionVideoPoster v-if="selectedType === 'video'" :item="item" :logo="iconSourceUrl || platformLogoUrl"
            click-to-play />
          <div v-else>
            <HotspotCover
              class="inspiration-preview-cover"
              :cover-url="previewContentCoverUrl(item)"
              :platform-logo-url="previewPlatformLogoUrl(item)"
              :platform-name="item.platformName || item.channelName"
              :title="item.title"
            />
          </div>
          <strong>{{ item.title }}</strong>
          <small>{{ item.channelName }} · {{ previewTime(item) }}</small>
        </article>
      </div>

      <div v-else-if="selectedType === 'audio'" class="inspiration-preview-audio-list">
        <article v-for="(item, index) in visiblePreviewItems" :key="previewItemKey(item, index)">
          <div class="inspiration-preview-audio-cover">
            <HotspotCover
              class="inspiration-preview-cover"
              :cover-url="previewContentCoverUrl(item)"
              :platform-logo-url="previewPlatformLogoUrl(item)"
              :platform-name="item.platformName || item.channelName"
              :title="item.title"
            />
          </div>
          <div>
            <strong>{{ item.title }}</strong>
            <span>{{ item.author || item.channelName }} · {{ previewTime(item) }}</span>
          </div>
          <Music2 aria-hidden="true" />
        </article>
      </div>

      <div v-else class="inspiration-preview-article-list">
        <article v-for="(item, index) in visiblePreviewItems" :key="previewItemKey(item, index)">
          <HotspotCover
            class="inspiration-preview-cover"
            :cover-url="previewContentCoverUrl(item)"
            :platform-logo-url="previewPlatformLogoUrl(item)"
            :platform-name="item.platformName || item.channelName"
            :title="item.title"
          />
          <div>
            <strong>{{ item.title }}</strong>
            <p>{{ item.summary || "暂无摘要" }}</p>
            <span>{{ item.channelName }} · {{ previewTime(item) }}</span>
          </div>
        </article>
      </div>
    </section>
  </div>
</template>
