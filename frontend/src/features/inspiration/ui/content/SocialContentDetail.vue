<script setup lang="ts">
import { computed } from "vue";
import { BadgeCheck } from "lucide-vue-next";

import { PlatformAvatar } from "@/entities/platform";
import type { InspirationSubscriptionDetail } from "../../api";
import { subscriptionContentMediaUrls } from "../../lib/subscription-content-sanitizer";
import SocialMediaGallery from "./SocialMediaGallery.vue";
import SubscriptionContentBody from "./SubscriptionContentBody.vue";

const props = defineProps<{ detail: InspirationSubscriptionDetail }>();
const bodyContent = computed(() => props.detail.contentBody || props.detail.summary || props.detail.title);
const bodyFormat = computed(() => (props.detail.contentBody ? props.detail.contentFormat : "text"));
const bodyMediaUrls = computed(() => mediaExclusions(
  bodyContent.value,
  bodyFormat.value,
  props.detail.media
));
const bodyHasPlayableVideo = computed(() => hasPlayableVideo(props.detail.media));
const quotedBody = computed(() => props.detail.socialContext?.quotedPost?.body || "");
const quotedMedia = computed(() => props.detail.socialContext?.quotedPost?.media || []);
const quotedMediaUrls = computed(() => mediaExclusions(quotedBody.value, "html", quotedMedia.value));
const quotedHasPlayableVideo = computed(() => hasPlayableVideo(quotedMedia.value));

function hasPlayableVideo(media: InspirationSubscriptionDetail["media"]): boolean {
  return media.some((item) => item.type === "video" && item.playbackAvailable);
}

function mediaExclusions(
  content: string,
  format: InspirationSubscriptionDetail["contentFormat"],
  media: InspirationSubscriptionDetail["media"]
): string[] {
  const urls = new Set(subscriptionContentMediaUrls(content, format));
  media
    .filter((item) => item.type === "video" && item.playbackAvailable)
    .forEach((item) => {
      urls.delete(String(item.sourceUrl || "").trim());
      urls.delete(String(item.playbackUrl || "").trim());
    });
  return [...urls];
}
</script>

<template>
  <article class="inspiration-detail-social">
    <header>
      <PlatformAvatar
        :name="detail.socialContext?.author?.name || detail.author || detail.channelName"
        :src="detail.socialContext?.author?.avatarUrl || detail.platformLogoSourceUrl"
        size="large"
      />
      <div>
        <strong>
          {{ detail.socialContext?.author?.name || detail.author || detail.channelName }}
          <BadgeCheck v-if="detail.socialContext?.author?.verified" aria-label="已认证" />
        </strong>
        <span>{{ detail.socialContext?.author?.handle || detail.platformName || detail.channelName }}</span>
      </div>
    </header>
    <SubscriptionContentBody
      :content="bodyContent"
      :format="bodyFormat"
      :hide-inline-video="bodyHasPlayableVideo"
    />
    <SocialMediaGallery :excluded-urls="bodyMediaUrls" :limit="0" :media="detail.media" mode="detail" />
    <blockquote v-if="detail.socialContext?.quotedPost">
      <strong>{{ detail.socialContext.quotedPost.author?.name || "引用内容" }}</strong>
      <SubscriptionContentBody
        :content="quotedBody"
        format="html"
        :hide-inline-video="quotedHasPlayableVideo"
      />
      <SocialMediaGallery
        :excluded-urls="quotedMediaUrls"
        :limit="0"
        :media="detail.socialContext.quotedPost.media"
        mode="detail"
      />
    </blockquote>
  </article>
</template>
