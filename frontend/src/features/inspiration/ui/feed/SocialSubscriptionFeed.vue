<script setup lang="ts">
import { ExternalLink, Sparkles } from "lucide-vue-next";

import { PlatformAvatar } from "@/entities/platform";
import { AppButton } from "@/shared/ui";
import type { InspirationSubscriptionItem } from "../../api";
import {
  formatInspirationFeedTime,
  inspirationMetricDisplays,
} from "../../model/feed-presentation";
import SocialMediaGallery from "../content/SocialMediaGallery.vue";
import BoundedVirtualFeed from "./BoundedVirtualFeed.vue";

defineProps<{ items: InspirationSubscriptionItem[] }>();
const emit = defineEmits<{
  windowChange: [keys: Array<string | number>];
  create: [item: InspirationSubscriptionItem];
  open: [item: InspirationSubscriptionItem];
  original: [item: InspirationSubscriptionItem];
}>();

function socialPostText(item: InspirationSubscriptionItem): string {
  const title = plainText(item.title);
  const summary = plainText(item.summary);
  return summary.length > title.length ? summary : title || summary;
}

function plainText(value: string | undefined): string {
  const source = String(value || "").trim();
  if (!source) return "";
  const parsed = new DOMParser().parseFromString(source, "text/html");
  return String(parsed.body.textContent || "").replace(/\s+/g, " ").trim();
}
</script>

<template>
  <BoundedVirtualFeed
    preserve-anchor
    @window-change="emit('windowChange', $event)"
    :items="items"
    class-name="inspiration-social-feed"
    :estimate-size="360"
    :gap="0"
    :item-key="(item) => item.itemId"
    :overscan="6"
  >
    <template #default="{ item }">
    <article
      :class="{ unread: item.unread }"
      role="button"
      tabindex="0"
      @click="emit('open', item)"
      @keydown.enter.prevent="emit('open', item)"
    >
      <i v-if="item.unread" aria-label="未读"></i>
      <PlatformAvatar
        :name="item.author || item.platformName || item.channelName"
        :src="item.platformLogoSourceUrl"
        size="large"
      />
      <div class="inspiration-social-content">
        <header>
          <div>
            <strong>{{ item.author || item.platformName || item.channelName }}</strong>
            <span>{{ item.platformName || item.channelName }}</span>
          </div>
          <time>{{ formatInspirationFeedTime(item.publishedTime || item.feedTime) }}</time>
        </header>
        <p class="inspiration-social-post">{{ socialPostText(item) }}</p>
        <SocialMediaGallery :item-id="item.itemId" :media="item.mediaPreview" @select="emit('open', item)" />
        <footer @click.stop>
          <div>
            <span v-for="metric in inspirationMetricDisplays(item).slice(0, 3)" :key="metric.key">
              {{ metric.label }} {{ metric.value }}
            </span>
          </div>
          <div>
            <AppButton type="text" size="small" @click="emit('original', item)">
              <ExternalLink aria-hidden="true" />查看原文
            </AppButton>
            <AppButton type="text" size="small" @click="emit('create', item)">
              <Sparkles aria-hidden="true" />去创作
            </AppButton>
          </div>
        </footer>
      </div>
    </article>
    </template>
  </BoundedVirtualFeed>
</template>
