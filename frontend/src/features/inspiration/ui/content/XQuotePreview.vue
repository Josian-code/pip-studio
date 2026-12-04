<script setup lang="ts">
import { computed, onBeforeUnmount, ref } from "vue";
import { useIntersectionObserver } from "@vueuse/core";
import { quotedStatusUrl } from "../../lib/social-post";
import { fetchQuotePreview } from "../../lib/x-quote-preview";
import type { InspirationMedia } from "../../api";
import { videoRenditionGroupKey } from "../../lib/x-video-renditions";
import SocialMediaGallery from "./SocialMediaGallery.vue";
import XQuoteVideo from "./XQuoteVideo.vue";
import { BadgeCheck } from "lucide-vue-next";

const props = defineProps<{ href: string; text: string }>();
const post = computed(() => quotedStatusUrl.exec(props.href));
const card = ref<HTMLElement>();
const name = ref("");
const avatar = ref("");
const verified = ref(false);
const date = ref("");
const article = ref<{ title: string; cover: string; preview: string }>();
const excerpt = ref("");
const media = ref<InspirationMedia[]>([]);
const nested = ref<{ id: string; handle: string; name: string; avatar: string; date: string; verified: boolean; text: string; media: InspirationMedia[] }>();
const nestedTail = ref("");
const body = computed(() => {
  const text = (excerpt.value || props.text).trimEnd();
  return nestedTail.value && text.endsWith(nestedTail.value) ? text.slice(0, -nestedTail.value.length).trimEnd() : text;
});
let disposed = false;
onBeforeUnmount(() => { disposed = true; });

function cdn(value: unknown, host: string) {
  return typeof value === "string" && value.startsWith("https://" + host + "/") ? value : "";
}

interface QuoteMedium {
  type?: string;
  url?: string;
  width?: number;
  height?: number;
  thumbnail_url?: string;
  formats?: { url?: string }[];
}

function quoteMedia(entry?: QuoteMedium): InspirationMedia[] {
  if (!entry) return [];
  const video = entry.type === "video" || entry.type === "gif";
  if (!video && entry.type !== "photo") return [];
  const url = cdn(entry.url, video ? "video.twimg.com" : "pbs.twimg.com");
  if (!url) return [];
  const original: InspirationMedia = { mediaKey: url, type: video ? "video" : "image",
    sourceUrl: url, playbackUrl: url, playbackAvailable: true, playbackMode: "direct",
    posterUrl: cdn(entry.thumbnail_url, "pbs.twimg.com"), width: entry.width, height: entry.height };
  const media = [original];
  if (video && Array.isArray(entry.formats)) {
    for (const format of entry.formats) {
      const source = cdn(format?.url, "video.twimg.com");
      if (!source || source === url) continue;
      const variant = { ...original, mediaKey: source, sourceUrl: source, playbackUrl: source };
      if (videoRenditionGroupKey(original) === videoRenditionGroupKey(variant)) media.push(variant);
    }
  }
  return media;
}

const { stop } = useIntersectionObserver(card, async entries => {
  if (!entries.some(e => e.isIntersecting) || !post.value) return;
  stop();
  const [, handle, id] = post.value;
  try {
    const tweet = await fetchQuotePreview(handle!, id!);
    if (!tweet || disposed) return;
    name.value = typeof tweet.author?.name === "string" ? tweet.author.name : "";
    avatar.value = cdn(tweet.author?.avatar_url, "pbs.twimg.com");
    verified.value = tweet.author?.verification?.verified === true;
    if (Number.isFinite(tweet.created_timestamp)) date.value = new Date(tweet.created_timestamp * 1000)
      .toLocaleDateString("zh-CN", { month: "long", day: "numeric" });
    if (typeof tweet.article?.title === "string" && tweet.article.title.trim()) {
      article.value = { title: tweet.article.title, preview: typeof tweet.article.preview_text === "string" ? tweet.article.preview_text : "",
        cover: cdn(tweet.article.cover_media?.media_info?.original_img_url, "pbs.twimg.com") };
      return;
    }
    if ((!props.text || /^https?:\/\/\S+$/.test(props.text)) && typeof tweet.text === "string") {
      const chars = Array.from(tweet.text);
      excerpt.value = chars.length > 280 ? chars.slice(0, 280).join("") + "…" : tweet.text;
    }
    for (const entry of (Array.isArray(tweet.media?.all) ? tweet.media.all.slice(0, 4) : [])) {
      media.value.push(...quoteMedia(entry));
    }
    const tail = /(?:^|\s)(https?:\/\/\S+)$/.exec(body.value)?.[1] || "";
    const target = quotedStatusUrl.exec(tail);
    const q = tweet.quote?.id && tweet.quote.id !== id ? tweet.quote :
      target && target[2] !== id ? await fetchQuotePreview(target[1]!, target[2]!) : undefined;
    if (!q?.author?.screen_name || disposed) return;
    nested.value = { id: q.id, handle: q.author.screen_name, name: q.author.name, avatar: cdn(q.author.avatar_url, "pbs.twimg.com"),
      date: Number.isFinite(q.created_timestamp) ? new Date(q.created_timestamp * 1000).toLocaleDateString("zh-CN", { month: "long", day: "numeric" }) : "",
      verified: q.author.verification?.verified === true, text: String(q.article?.title || q.text || "").split("\n")[0] || "",
      media: quoteMedia(q.media?.all?.[0]) };
    if (target?.[2] === q.id) nestedTail.value = tail;
  } catch { /* Keep the feed excerpt when the public preview is unavailable. */ }
}, { root: computed(() => card.value?.closest<HTMLElement>("[data-feed-scroll]") || card.value?.closest<HTMLElement>(".studio-content")),
  rootMargin: "640px 0px" });
</script>

<template>
  <div v-if="post" ref="card" class="mt-2 w-full max-w-[550px] overflow-hidden rounded-lg border border-studio-line" @click.stop>
    <div class="px-3 py-2 text-studio-text">
      <span class="flex flex-wrap items-center gap-1">
        <img v-if="avatar" :src="avatar" alt="" class="size-5 rounded-full" referrerpolicy="no-referrer" />
        <strong v-if="name">{{ name }}</strong><BadgeCheck v-if="verified" aria-label="已认证" class="size-4 text-sky-500" />
        <span>@{{ post[1] }}</span><span v-if="date">· {{ date }}</span>
      </span>
      <template v-if="article">
        <span v-if="article.cover" class="relative mt-2 block overflow-hidden rounded-lg">
          <img :src="article.cover" alt="" class="block h-auto w-full" loading="lazy" referrerpolicy="no-referrer" />
          <span class="absolute bottom-2 left-2 rounded bg-black/60 px-1.5 text-xs text-white">𝕏 文章</span>
        </span>
        <strong class="mt-2 block">{{ article.title }}</strong>
        <span v-if="article.preview" class="mt-1 line-clamp-3 whitespace-pre-line break-words">{{ article.preview }}</span>
      </template>
      <span v-else class="mt-1 line-clamp-4 whitespace-pre-line break-words">{{ body }}</span>
      <blockquote v-if="nested" class="m-0 mt-1 border-l-2 border-studio-line bg-studio-surface-muted px-2 py-1.5">
        <div class="flex flex-wrap items-center gap-1">
          <img v-if="nested.avatar" :src="nested.avatar" alt="" referrerpolicy="no-referrer" class="size-5 rounded-full" />
          <strong>{{ nested.name }}</strong><BadgeCheck v-if="nested.verified" aria-label="已认证" class="size-4 text-sky-500" />
          <span>@{{ nested.handle }}</span><span v-if="nested.date">· {{ nested.date }}</span>
        </div>
        <div class="nested-quote-summary mt-1 flex items-center gap-2">
          <SocialMediaGallery v-if="nested.media.length" :media="nested.media">
            <template #active-video="{ item, renditions, cancel, onDimensions }"><XQuoteVideo :quote-id="'quote-' + nested.id" :media="item" :renditions="renditions" @dimensions="onDimensions" @cancel="cancel" /></template>
          </SocialMediaGallery>
          <span class="line-clamp-2 break-words">{{ nested.text }}</span>
        </div>
      </blockquote>
    </div>
    <SocialMediaGallery v-if="media.length" :media="media">
      <template #active-video="{ item, renditions, cancel, onDimensions }">
        <XQuoteVideo :quote-id="'quote-' + post[2]" :media="item" :renditions="renditions" @dimensions="onDimensions" @cancel="cancel" />
      </template>
    </SocialMediaGallery>
  </div>
</template>

<style scoped>
.nested-quote-summary :deep(.inspiration-social-gallery) { width: 64px; flex: none; }
.nested-quote-summary:has(iframe) { display: grid; }
.nested-quote-summary:has(iframe) :deep(.inspiration-social-gallery) { width: 100%; }
</style>
