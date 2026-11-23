<script setup lang="ts">
import { Clock3 } from "lucide-vue-next";
import { PlatformAvatar } from "@/entities/platform";
import { AppAlert, AppEmpty, AppSkeleton } from "@/shared/ui";
import type { InspirationSubscriptionDetail } from "../../api";
import { formatInspirationFeedTime } from "../../model/feed-presentation";
import InspirationContentRenderer from "./InspirationContentRenderer.vue";
import { socialAuthor } from "../../lib/social-post";
defineProps<{
  detail: InspirationSubscriptionDetail | null;
  loading?: boolean | undefined;
  error?: string | undefined;
}>();
</script>

<template>
    <slot name="before-content" />
    <AppAlert v-if="error" type="error" show-icon :message="error" />
    <AppSkeleton v-else-if="loading" active :paragraph="{ rows: 12 }" />
    <section v-else-if="detail" class="inspiration-content-detail">
      <header v-if="detail.inspirationType !== 'social'" class="inspiration-content-detail-title">
        <h1>{{ detail.title }}</h1>
        <div>
          <PlatformAvatar
            :name="detail.platformName || detail.channelName"
            :src="detail.platformLogoSourceUrl"
            size="large"
          />
          <p>
            <strong>{{ detail.platformName || detail.channelName }} · {{ detail.channelName }}</strong>
            <span v-if="socialAuthor(detail)">{{ socialAuthor(detail) }}</span>
            <span><Clock3 aria-hidden="true" />{{ formatInspirationFeedTime(detail.publishedTime || detail.feedTime) }}</span>
          </p>
        </div>
      </header>

      <slot name="after-heading" />
      <InspirationContentRenderer :detail="detail" />
    </section>
    <slot v-else name="empty"><AppEmpty description="暂无内容详情" /></slot>
</template>
