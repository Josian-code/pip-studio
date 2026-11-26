<script setup lang="ts">
import { computed, ref, watch } from "vue";
import { Rss } from "lucide-vue-next";
import { resolveAvatarLogoUrl } from "../config/platformLogoAssets";

const props = withDefaults(
  defineProps<{
    name?: string | undefined;
    size?: "tiny" | "small" | "default" | "large" | undefined;
    src?: string | undefined;
    fallbackSrc?: string | undefined;
  }>(),
  {
    name: "",
    size: "default",
    src: "",
  }
);

const candidates = computed(() => [...new Set(
  [props.src, props.fallbackSrc].map(resolveAvatarLogoUrl).filter(Boolean)
)]);
const imageIndex = ref(0);
const displayLogoUrl = computed(() => candidates.value[imageIndex.value]);
watch(candidates, () => { imageIndex.value = 0; });

</script>

<template>
  <span
    class="platform-avatar"
    :class="[`is-${props.size}`, { 'has-image': Boolean(displayLogoUrl) }]"
    :title="props.name || undefined"
    aria-hidden="true"
  >
    <img
      v-if="displayLogoUrl"
      :key="displayLogoUrl"
      :src="displayLogoUrl"
      alt=""
      draggable="false"
      referrerpolicy="no-referrer"
      @error="imageIndex++"
    />
    <Rss v-else class="subscription-icon" />
  </span>
</template>

<style scoped>
.platform-avatar {
  width: 32px;
  height: 32px;
  flex: 0 0 auto;
  border: 1px solid rgb(29 29 31 / 8%);
  border-radius: 8px;
  display: inline-grid;
  place-items: center;
  overflow: hidden;
  color: rgb(29 29 31 / 72%);
  background: color-mix(in srgb, currentColor 12%, white);
  font-size: 13px;
  font-weight: 700;
  line-height: 1;
}

.platform-avatar.is-tiny {
  width: 18px;
  height: 18px;
  border-radius: 5px;
  font-size: 10px;
}

.platform-avatar.is-small {
  width: 24px;
  height: 24px;
  border-radius: 6px;
  font-size: 11px;
}

.platform-avatar.is-large {
  width: 40px;
  height: 40px;
  border-radius: 10px;
  font-size: 16px;
}

.platform-avatar.has-image {
  border-color: rgb(29 29 31 / 7%);
  background: #fff;
}

.subscription-icon {
  width: 55%;
  height: 55%;
}

.platform-avatar img {
  width: 100%;
  height: 100%;
  display: block;
  object-fit: contain;
  background: #fff;
}
</style>
