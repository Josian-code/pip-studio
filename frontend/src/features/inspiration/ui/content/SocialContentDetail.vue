<script setup lang="ts">
import { BadgeCheck } from "lucide-vue-next";

import { PlatformAvatar } from "@/entities/platform";
import type { InspirationSubscriptionDetail } from "../../api";
import SocialMediaGallery from "./SocialMediaGallery.vue";

defineProps<{ detail: InspirationSubscriptionDetail }>();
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
    <p>{{ detail.contentBody || detail.summary || detail.title }}</p>
    <SocialMediaGallery :media="detail.media" />
    <blockquote v-if="detail.socialContext?.quotedPost">
      <strong>{{ detail.socialContext.quotedPost.author?.name || "引用内容" }}</strong>
      <p>{{ detail.socialContext.quotedPost.body }}</p>
      <SocialMediaGallery :media="detail.socialContext.quotedPost.media" />
    </blockquote>
  </article>
</template>
