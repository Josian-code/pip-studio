<script setup lang="ts">
import { computed, ref, watch } from "vue";
import type { PlatformEntry } from "../model/platform.types";
import { platformDefaultLogoUrl, resolvePlatformLogoUrl } from "../config/platformLogoAssets";

const props = withDefaults(
  defineProps<{
    entry: PlatformEntry;
    showBadge?: boolean | undefined;
    size?: "default" | "small" | undefined;
  }>(),
  {
    showBadge: false,
    size: "default",
  }
);

const imageFailed = ref(false);
const defaultLogoFailed = ref(false);
const logoUrl = computed(() => resolvePlatformLogoUrl(props.entry.logoSrc));
const fallbackLogoUrl = computed(() => platformDefaultLogoUrl());
const displayLogoUrl = computed(() => {
  if (defaultLogoFailed.value) return "";
  if (imageFailed.value || !logoUrl.value) return fallbackLogoUrl.value;
  return logoUrl.value;
});

watch(logoUrl, () => {
  imageFailed.value = false;
  defaultLogoFailed.value = false;
});

function handleImageError() {
  if (displayLogoUrl.value === fallbackLogoUrl.value) {
    defaultLogoFailed.value = true;
    return;
  }
  imageFailed.value = true;
}
</script>

<template>
  <span
    class="platform-logo-vue"
    :class="{ small: props.size === 'small', 'has-image': Boolean(displayLogoUrl) }"
    :data-tone="entry.tone"
    aria-hidden="true"
  >
    <img
      v-if="displayLogoUrl"
      :src="displayLogoUrl"
      alt=""
      draggable="false"
      @error="handleImageError"
    />
    <span v-else>{{ entry.mark }}</span>
    <em v-if="showBadge && entry.badge">{{ entry.badge }}</em>
  </span>
</template>

<style scoped>
.platform-logo-vue {
  position: relative;
  display: grid;
  width: 46px;
  height: 46px;
  place-items: center;
  overflow: visible;
  border-radius: 13px;
  color: #fff;
  font-size: 18px;
  font-weight: 700;
  line-height: 1;
  box-shadow:
    inset 0 1px 0 rgb(255 255 255 / 34%),
    0 6px 16px rgb(29 29 31 / 8%);
  transition:
    box-shadow 180ms cubic-bezier(0.2, 0, 0, 1),
    transform 180ms cubic-bezier(0.2, 0, 0, 1);
}

.platform-logo-vue.small {
  width: 24px;
  height: 24px;
  border-radius: 7px;
  font-size: 12px;
}

.platform-logo-vue.has-image {
  background: #fff;
  box-shadow: none;
}

.platform-logo-vue img {
  display: block;
  width: 100%;
  height: 100%;
  border-radius: inherit;
  object-fit: cover;
}

.platform-logo-vue.has-image img {
  background: #fff;
  clip-path: inset(0 round inherit);
}

.platform-logo-vue em {
  position: absolute;
  top: -7px;
  right: -9px;
  border-radius: 999px;
  background: linear-gradient(180deg, #ffe589, #caa14e);
  color: #8a4b00;
  font-size: 9px;
  font-style: normal;
  font-weight: 700;
  line-height: 14px;
  padding: 0 4px;
}

.platform-logo-vue.has-image[data-tone] {
  background: #fff;
}

.platform-logo-vue[data-tone="douyin"],
.platform-logo-vue[data-tone="pipixia"],
.platform-logo-vue[data-tone="dewu"] {
  background: linear-gradient(135deg, #101014, #2a2d35);
}

.platform-logo-vue[data-tone="kuaishou"],
.platform-logo-vue[data-tone="yidian"],
.platform-logo-vue[data-tone="dayu"],
.platform-logo-vue[data-tone="kuaichuan"],
.platform-logo-vue[data-tone="feng"] {
  background: linear-gradient(135deg, #ff7a1a, #ff3f16);
}

.platform-logo-vue[data-tone="shipinhao"],
.platform-logo-vue[data-tone="wechat"],
.platform-logo-vue[data-tone="douban"],
.platform-logo-vue[data-tone="weishi"] {
  background: linear-gradient(135deg, #23d36b, #12a86b);
}

.platform-logo-vue[data-tone="xiaohongshu"],
.platform-logo-vue[data-tone="toutiao"],
.platform-logo-vue[data-tone="netease"],
.platform-logo-vue[data-tone="xiaohongshu-shop"] {
  background: linear-gradient(135deg, #ff355f, #e60023);
}

.platform-logo-vue[data-tone="bilibili"],
.platform-logo-vue[data-tone="zhihu"],
.platform-logo-vue[data-tone="baijia"],
.platform-logo-vue[data-tone="xueqiu"],
.platform-logo-vue[data-tone="facebook"] {
  background: linear-gradient(135deg, #3b9cff, #2563eb);
}

.platform-logo-vue[data-tone="weibo"],
.platform-logo-vue[data-tone="sohu"],
.platform-logo-vue[data-tone="sohu-video"],
.platform-logo-vue[data-tone="meiyou"],
.platform-logo-vue[data-tone="jianshu"] {
  background: linear-gradient(135deg, #ffca55, #ff7a00);
}

.platform-logo-vue[data-tone="iqiyi"],
.platform-logo-vue[data-tone="qq-video"],
.platform-logo-vue[data-tone="meipai"] {
  background: linear-gradient(135deg, #8eea3e, #18b76a);
}

.platform-logo-vue[data-tone="duoduo"],
.platform-logo-vue[data-tone="acfun"],
.platform-logo-vue[data-tone="csdn"],
.platform-logo-vue[data-tone="chejia"],
.platform-logo-vue[data-tone="yiche"] {
  background: linear-gradient(135deg, #ff6b8a, #a855f7);
}

.platform-logo-vue[data-tone="tiktok"],
.platform-logo-vue[data-tone="youtube"] {
  background: linear-gradient(135deg, #ff3152, #111);
}

.platform-logo-vue[data-tone="instagram"],
.platform-logo-vue[data-tone="other"] {
  background: linear-gradient(135deg, #7c3aed, #38bdf8);
}
</style>
