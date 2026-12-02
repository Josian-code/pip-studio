<script setup lang="ts">
import { nextTick, ref } from "vue";
import { useScroll, useResizeObserver } from "@vueuse/core";
import { ArrowLeft, ArrowRight } from "lucide-vue-next";

const props = defineProps<{ images: string[]; more: boolean; load: () => Promise<void> }>();
const emit = defineEmits<{ open: [url: string] }>();
const track = ref<HTMLElement>();
const { arrivedState, measure } = useScroll(track);
useResizeObserver(track, measure);
async function step(direction: number) {
  const el = track.value;
  if (!el) return;
  if (direction > 0 && props.more) { await props.load(); await nextTick(); }
  const slide = el.firstElementChild as HTMLElement | null;
  if (!slide) return;
  el.scrollBy({ left: direction * (slide.offsetWidth + 4), behavior: "smooth" });
}
</script>
<template>
  <div class="relative min-w-0 w-full overflow-hidden rounded-lg" role="region" aria-label="帖子图片">
    <div ref="track" class="image-track" tabindex="0" @keydown.left.prevent="step(-1)" @keydown.right.prevent="step(1)">
      <button v-for="(url, i) in images" :key="url" type="button" :aria-label="`放大第${i + 1}张图片`" @click.stop="emit('open', url)">
        <img :src="url" alt="" loading="lazy" referrerpolicy="no-referrer" />
      </button>
    </div>
    <button v-if="!arrivedState.left" class="strip-arrow left-2" type="button" aria-label="上一张图片" @click.stop="step(-1)"><ArrowLeft /></button>
    <button v-if="more || !arrivedState.right" class="strip-arrow right-2" type="button" aria-label="下一张图片" @click.stop="step(1)"><ArrowRight /></button>
  </div>
</template>
<style scoped>
.image-track { display: flex; gap: 4px; overflow-x: auto; scroll-snap-type: x mandatory; scrollbar-width: none; overscroll-behavior-x: contain; }
.image-track > button { flex: 0 0 100%; container-type: inline-size; min-width: 0; display: grid; place-items: center; border: 0; padding: 0; background: transparent; scroll-snap-align: start; }
.image-track img { display: block; width: auto; height: auto; max-width: 100%; max-height: 100cqi; object-fit: contain; }
.strip-arrow { position: absolute; top: 50%; transform: translateY(-50%); display: grid; place-items: center; width: 36px; height: 36px; border-radius: 50%; background: rgb(0 0 0 / 60%); color: white; }
.strip-arrow svg { width: 20px; }
</style>
