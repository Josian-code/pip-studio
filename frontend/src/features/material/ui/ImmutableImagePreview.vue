<script setup lang="ts">
import { onBeforeUnmount, ref, watch } from "vue";
import { RefreshCw } from "lucide-vue-next";
import { AppButton } from "@/shared/ui";
import type { ImmutableImageReference } from "../api/immutable-image.api";
import { useImmutableImageUrls } from "../model/useImmutableImageUrls";

const props = defineProps<{ image: ImmutableImageReference; alt?: string }>();
const emit = defineEmits<{ ready: [value: boolean] }>();
const resources = useImmutableImageUrls();
const url = ref("");
const error = ref("");
let lease: ReturnType<typeof resources.acquire> | null = null;
let sequence = 0;

async function load() {
  const ticket = ++sequence;
  lease?.release();
  lease = null;
  url.value = "";
  error.value = "";
  emit("ready", false);
  try {
    lease = resources.acquire(props.image);
    const result = await lease.url;
    if (ticket === sequence) url.value = result;
  } catch (reason) {
    if (ticket === sequence) error.value = reason instanceof Error ? reason.message : "原图片读取失败。";
  }
}
function failed() {
  error.value = "图片无法显示，请重新读取。";
  emit("ready", false);
}
watch(
  () => JSON.stringify(props.image),
  () => void load(),
  { immediate: true }
);
onBeforeUnmount(() => {
  sequence++;
  lease?.release();
});
</script>

<template>
  <div class="immutable-image-preview" :style="{ aspectRatio: `${image.width} / ${image.height}` }">
    <img v-if="url && !error" :key="url" :src="url" :alt="alt ?? ''" @load="emit('ready', true)" @error="failed" />
    <div v-else class="immutable-image-status" role="status">
      <span>{{ error || "正在读取图片..." }}</span>
      <AppButton v-if="error" :icon="RefreshCw" size="small" @click="load">重新读取</AppButton>
    </div>
  </div>
</template>

<style src="../styles/ImmutableImage.css"></style>
