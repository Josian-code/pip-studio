<script setup lang="ts">
import { computed } from "vue";
import { BadgeCheck } from "lucide-vue-next";

import { PlatformAvatar } from "@/entities/platform";
import type { InspirationSubscriptionDetail } from "../../api";
import { subscriptionContentMediaUrls } from "../../lib/subscription-content-sanitizer";
import SocialMediaGallery from "./SocialMediaGallery.vue";
import SubscriptionContentBody from "./SubscriptionContentBody.vue";

const props = defineProps<{ detail: InspirationSubscriptionDetail }>();
const bodyContent = computed(() => {
  const body = String(props.detail.contentBody || "").trim();
  if (body) return body;
  const summary = String(props.detail.summary || "").trim();
  return summary && summary !== String(props.detail.title || "").trim() ? summary : "";
});
const bodyFormat = computed(() => (props.detail.contentBody ? props.detail.contentFormat : "text"));
const authorName = computed(() => visibleIdentity(
  props.detail.socialContext?.author?.name || props.detail.author
));
const authorHandle = computed(() => visibleIdentity(props.detail.socialContext?.author?.handle));
const showAuthor = computed(() => Boolean(authorName.value || authorHandle.value));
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

function visibleIdentity(value: string | undefined): string {
  const text = String(value || "").trim();
  return ["unknown", "unavailable", "未知", "未记录"].includes(text.toLowerCase()) ? "" : text;
}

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
    <header v-if="showAuthor">
      <PlatformAvatar
        :name="authorName || authorHandle"
        :src="detail.socialContext?.author?.avatarUrl"
        size="large"
      />
      <div>
        <strong>
          {{ authorName || authorHandle }}
          <BadgeCheck v-if="detail.socialContext?.author?.verified" aria-label="已认证" />
        </strong>
        <span v-if="authorHandle && authorHandle !== authorName">{{ authorHandle }}</span>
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
