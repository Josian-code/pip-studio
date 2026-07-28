<script setup lang="ts">
import { computed } from "vue";

import { AppEmpty } from "@/shared/ui";
import type { InspirationSubscriptionDetail } from "../../api";
import { sanitizeSubscriptionContent } from "../../lib/subscription-content-sanitizer";

const props = defineProps<{ detail: InspirationSubscriptionDetail }>();
const isHtml = computed(() => props.detail.contentFormat === "html");
const safeHtml = computed(() => isHtml.value
  ? sanitizeSubscriptionContent(props.detail.contentBody)
  : "");
</script>

<template>
  <article class="inspiration-detail-article">
    <img
      v-if="detail.coverSourceUrl"
      class="inspiration-detail-cover"
      :src="detail.coverSourceUrl"
      :alt="detail.title"
      referrerpolicy="no-referrer"
    />
    <div
      v-if="detail.contentBody && isHtml"
      class="inspiration-detail-body inspiration-reader-html"
      v-html="safeHtml"
    ></div>
    <div v-else-if="detail.contentBody" class="inspiration-detail-body inspiration-reader-text">
      {{ detail.contentBody }}
    </div>
    <p v-else-if="detail.summary" class="inspiration-detail-summary">{{ detail.summary }}</p>
    <AppEmpty v-else description="该来源暂未提供可阅读正文" />
  </article>
</template>
