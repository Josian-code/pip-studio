<script setup lang="ts">
import { computed } from "vue";
import { Clock3, ExternalLink, Sparkles } from "lucide-vue-next";

import { PlatformAvatar } from "@/entities/platform";
import { AppAlert, AppButton, AppDrawer, AppEmpty, AppSkeleton } from "@/shared/ui";
import { appMessage as message } from "@/shared/lib/notification";
import type { InspirationSubscriptionDetail } from "../../api";
import { formatInspirationFeedTime } from "../../model/feed-presentation";
import InspirationContentRenderer from "./InspirationContentRenderer.vue";

const props = withDefaults(defineProps<{
  detail: InspirationSubscriptionDetail | null;
  error?: string | undefined;
  loading?: boolean | undefined;
  open: boolean;
  creating?: boolean | undefined;
}>(), {
  error: "",
  loading: false,
  creating: false,
});

const emit = defineEmits<{
  "update:open": [open: boolean];
  create: [];
}>();

const drawerOpen = computed({
  get: () => props.open,
  set: (open: boolean) => emit("update:open", open),
});
const originalUrl = computed(() => String(
  props.detail?.canonicalUrl || props.detail?.sourceUrl || ""
).trim());

function openOriginal() {
  if (!originalUrl.value) {
    message.info("这条内容暂时没有原文链接");
    return;
  }
  window.open(originalUrl.value, "_blank", "noopener,noreferrer");
}
</script>

<template>
  <AppDrawer
    v-model:open="drawerOpen"
    placement="right"
    title="内容详情"
    width="min(960px, 100vw)"
    class="inspiration-content-detail-drawer"
  >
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
            <span v-if="detail.author">{{ detail.author }}</span>
            <span><Clock3 aria-hidden="true" />{{ formatInspirationFeedTime(detail.publishedTime || detail.feedTime) }}</span>
          </p>
        </div>
      </header>

      <InspirationContentRenderer :detail="detail" />
    </section>
    <AppEmpty v-else description="暂无内容详情" />

    <template v-if="detail" #footer>
      <div class="inspiration-reader-actions">
        <span>{{ detail.contentLanguage || "语言未知" }}</span>
        <div class="inspiration-reader-commands">
          <AppButton :disabled="!originalUrl" @click="openOriginal">
            <ExternalLink aria-hidden="true" />
            {{ detail.inspirationType === 'social' ? '查看原帖' : '查看原文' }}
          </AppButton>
          <AppButton type="primary" :disabled="creating" @click="emit('create')">
            <Sparkles aria-hidden="true" />
            去创作
          </AppButton>
        </div>
      </div>
    </template>
  </AppDrawer>
</template>
