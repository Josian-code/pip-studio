<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from "vue";
import { useIntersectionObserver } from "@vueuse/core";
import { nodeViewProps, NodeViewWrapper } from "@tiptap/vue-3";
import { RefreshCw } from "lucide-vue-next";
import { AppButton } from "@/shared/ui";
import type { NeutralImageResolver, NeutralImageResource } from "../engine/neutral/neutralImage";

const props = defineProps(nodeViewProps);
const url = ref("");
const error = ref("");
const ratio = ref("4 / 3");
const frame = ref<HTMLElement | null>(null);
const visible = ref(false);
const assetId = computed(() => String(props.node.attrs["assetId"] ?? ""));
const { isSupported } = useIntersectionObserver(
  frame,
  ([entry]) => {
    visible.value = Boolean(entry?.isIntersecting);
  },
  { rootMargin: "240px" }
);
let resource: NeutralImageResource | null = null;
let sequence = 0;

async function load() {
  const ticket = ++sequence;
  resource?.release();
  resource = null;
  url.value = "";
  error.value = "";
  try {
    const options = props.extension.options as { resolveImage?: NeutralImageResolver };
    if (!options.resolveImage) throw new Error("当前无法读取原图片。");
    const image = options.resolveImage(assetId.value);
    ratio.value = `${image.width} / ${image.height}`;
    if (isSupported.value && !visible.value) return;
    resource = image.acquire();
    const result = await resource.url;
    if (ticket === sequence) url.value = result;
  } catch (reason) {
    if (ticket === sequence) error.value = reason instanceof Error ? reason.message : "原图片读取失败。";
  }
}
watch([assetId, visible, isSupported], () => void load(), { immediate: true });
onBeforeUnmount(() => {
  sequence++;
  resource?.release();
});
</script>

<template>
  <NodeViewWrapper as="figure" class="neutral-image-node" contenteditable="false">
    <div ref="frame" class="neutral-image-frame" :style="{ aspectRatio: ratio }">
      <img
        v-if="url && !error"
        :src="url"
        :alt="String(node.attrs['alt'] ?? '')"
        decoding="async"
        @error="error = '图片无法显示。'"
      />
      <div v-else class="neutral-image-state" role="status">
        <span>{{ error || "正在读取图片..." }}</span>
        <AppButton v-if="error" :icon="RefreshCw" size="small" @click="load">重新读取</AppButton>
      </div>
    </div>
    <figcaption v-if="node.attrs['alt']">{{ node.attrs["alt"] }}</figcaption>
  </NodeViewWrapper>
</template>
