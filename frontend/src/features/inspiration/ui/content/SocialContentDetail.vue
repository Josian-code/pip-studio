<script setup lang="ts">
import { computed } from "vue";
import { BadgeCheck } from "lucide-vue-next";

import SocialAccountAvatar from "./SocialAccountAvatar.vue";
import type { InspirationSubscriptionDetail } from "../../api";
import { resolveSubscriptionContentFormat, subscriptionContentMediaUrls } from "../../lib/subscription-content-sanitizer";
import SocialMediaGallery from "./SocialMediaGallery.vue";
import SubscriptionContentBody from "./SubscriptionContentBody.vue";
import { detailQuote, displayMetadata, quotedStatusUrl, socialAuthor, socialQuote } from "../../lib/social-post";
import SocialPostText from "./SocialPostText.vue";
import XQuotePreview from "./XQuotePreview.vue";
import { formatInspirationFeedTime } from "../../model/feed-presentation";

const props = defineProps<{ detail: InspirationSubscriptionDetail }>();
const post = computed(() => ({
  ...props.detail,
  mediaPreview: props.detail.media,
  // A text-only detail can contain a longer version than the timeline summary.
  summary: props.detail.contentFormat === "text" && props.detail.contentBody.length > (props.detail.summary || "").length
    ? props.detail.contentBody : props.detail.summary,
}));
const bodyFormat = computed(() => resolveSubscriptionContentFormat(props.detail.contentBody, props.detail.contentFormat));
const htmlBody = computed(() => bodyFormat.value === "html"
  ? new DOMParser().parseFromString(props.detail.contentBody, "text/html").body : undefined);
const quote = computed(() => socialQuote(post.value) || detailQuote(props.detail, htmlBody.value));
const bodyContent = computed(() => {
  const body = (props.detail.contentBody || "").trim();
  if (!quote.value || !htmlBody.value) return body;
  const fragment = htmlBody.value.cloneNode(true) as HTMLElement;
  const id = quotedStatusUrl.exec(quote.value.href)?.[2];
  const link = [...fragment.querySelectorAll("a[href]")].reverse().find(a => quotedStatusUrl.exec(a.getAttribute("href") || "")?.[2] === id);
  if (!link) return body;
  const block = link.closest("blockquote") || link.closest("p");
  if (block && block.textContent?.trim() === link.textContent?.trim() && !block.querySelector("img,video,audio")) block.remove();
  else link.remove();
  return fragment.innerHTML;
});
const usePostText = computed(() => !htmlBody.value && (!bodyContent.value || bodyFormat.value === "text"));
const authorName = computed(() => displayMetadata(props.detail.socialContext?.author?.name) || socialAuthor(props.detail));
const authorHandle = computed(() => displayMetadata(props.detail.socialContext?.author?.handle));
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
    <header v-if="showAuthor || detail.publishedTime || detail.feedTime">
      <SocialAccountAvatar
        :name="authorName || authorHandle"
        :source="detail.sourceUrl || detail.canonicalUrl" :platform="detail.platformLogoSourceUrl"
        :original="detail.socialContext?.author?.avatarUrl"
        size="large"
      />
      <div>
        <strong>
          {{ authorName || authorHandle }}
          <BadgeCheck v-if="detail.socialContext?.author?.verified" aria-label="已认证" />
        </strong>
        <span v-if="authorHandle && authorHandle !== authorName">{{ authorHandle }}</span>
        <time v-if="detail.publishedTime || detail.feedTime">{{ formatInspirationFeedTime(detail.publishedTime || detail.feedTime) }}</time>
      </div>
    </header>
    <SocialPostText v-if="usePostText" :item="post" text-only class="inspiration-social-post" />
    <SubscriptionContentBody
      v-else
      :content="bodyContent"
      :format="bodyFormat"
      :hide-inline-video="bodyHasPlayableVideo"
    />
    <SocialMediaGallery :item-id="detail.itemId" :excluded-urls="bodyMediaUrls" :limit="0" :media="detail.media" mode="detail" />
    <XQuotePreview v-if="quote" :key="quote.href" :href="quote.href" :text="quote.text" />
    <blockquote v-if="!quote && detail.socialContext?.quotedPost">
      <strong v-if="displayMetadata(detail.socialContext.quotedPost.author?.name)">{{ detail.socialContext.quotedPost.author?.name }}</strong>
      <SubscriptionContentBody
        :content="quotedBody"
        format="html"
        :hide-inline-video="quotedHasPlayableVideo"
      />
      <SocialMediaGallery
        :item-id="detail.itemId"
        :excluded-urls="quotedMediaUrls"
        :limit="0"
        :media="detail.socialContext.quotedPost.media"
        mode="detail"
      />
    </blockquote>
  </article>
</template>
