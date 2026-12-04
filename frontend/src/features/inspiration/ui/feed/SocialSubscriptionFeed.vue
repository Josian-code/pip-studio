<script setup lang="ts">
import { ExternalLink, Sparkles } from "lucide-vue-next";

import SocialAccountAvatar from "../content/SocialAccountAvatar.vue";
import { AppButton } from "@/shared/ui";
import type { InspirationSubscriptionItem } from "../../api";
import {
  formatInspirationFeedTime,
  inspirationMetricDisplays,
  socialFeedKey,
} from "../../model/feed-presentation";
import { useDelayedSubscriptionRead } from "../../model/useDelayedSubscriptionRead";
import SocialMediaGallery from "../content/SocialMediaGallery.vue";
import { socialAuthor } from "../../lib/social-post";
import SocialPostText from "../content/SocialPostText.vue";
import BoundedVirtualFeed from "./BoundedVirtualFeed.vue";

defineProps<{ items: InspirationSubscriptionItem[] }>();
const emit = defineEmits<{
  windowChange: [keys: Array<string | number>];
  create: [item: InspirationSubscriptionItem];
  read: [item: InspirationSubscriptionItem];
  open: [item: InspirationSubscriptionItem];
  original: [item: InspirationSubscriptionItem];
}>();
const { cancelRead, scheduleRead } = useDelayedSubscriptionRead<InspirationSubscriptionItem>((item) => emit("read", item));

function markReadNow(item: InspirationSubscriptionItem) {
  cancelRead();
  if (item.unread) emit("read", item);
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
    :item-key="socialFeedKey"
    :overscan="6"
  >
    <template #default="{ item }">
    <article
      :class="{ unread: item.unread }"
      @mouseenter="scheduleRead(item)"
      @mouseleave="cancelRead"
      @click.capture="markReadNow(item)"
      @click="emit('open', item)"
    >
      <i v-if="item.unread" aria-label="未读"></i>
      <SocialAccountAvatar
        :name="socialAuthor(item)"
        :source="item.sourceUrl || item.canonicalUrl"
        :platform="item.platformLogoSourceUrl"
        size="large"
      />
      <div class="inspiration-social-content">
        <header>
          <div>
            <strong>{{ socialAuthor(item) }}</strong>
          </div>
          <button type="button" aria-label="查看帖子详情" title="查看帖子详情" @click.stop="emit('open', item)">
            <time>{{ formatInspirationFeedTime(item.publishedTime || item.feedTime) }}</time>
          </button>
        </header>
        <SocialPostText class="inspiration-social-post" :item="item">
          <SocialMediaGallery :item-id="item.itemId" :media="item.mediaPreview" :has-more-media="item.hasMoreMedia" />
        </SocialPostText>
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
