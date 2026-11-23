<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, ref, watch } from "vue";
import { useSwipe, useWindowSize } from "@vueuse/core";
import { ChevronLeft, ChevronRight } from "lucide-vue-next";

import { AppModal } from "../modal";

interface AppImagePreviewModalProps {
  fitImage?: boolean;
  images?: string[];
  alt?: string | undefined;
  maxZoom?: number | undefined;
  minZoom?: number | undefined;
  open?: boolean | undefined;
  src?: string | undefined;
  title?: string | undefined;
  width?: string | undefined;
  zoomStep?: number | undefined;
}

type ImagePreviewOffset = {
  x: number;
  y: number;
};

type ImagePreviewSize = {
  height: number;
  width: number;
};

type ImagePreviewDragState = {
  offsetX: number;
  offsetY: number;
  pointerId: number;
  startX: number;
  startY: number;
};

type ImagePreviewMinimapDragState = {
  pointerId: number;
  target: HTMLElement | null;
};

const props = withDefaults(defineProps<AppImagePreviewModalProps>(), {
  alt: "图片预览",
  maxZoom: 4,
  minZoom: 0.5,
  open: false,
  src: "",
  title: "图片预览",
  width: "min(94vw, 980px)",
  zoomStep: 0.25,
});

const emit = defineEmits<{
  "update:open": [open: boolean];
  "update:src": [src: string];
}>();

const modalOpen = computed({
  get: () => props.open,
  set: (value) => emit("update:open", value),
});

const stageRef = ref<HTMLDivElement | null>(null);
const imageRef = ref<HTMLImageElement | null>(null);
const zoom = ref(1);
const offset = ref<ImagePreviewOffset>({ x: 0, y: 0 });
const naturalSize = ref<ImagePreviewSize>({ width: 0, height: 0 });
const viewport = useWindowSize();
const wholeImage = computed(() => {
  const { width, height } = naturalSize.value;
  if (!width || !height) return { width: 0, maxZoom: 1 };
  const availableW = Math.max(1, viewport.width.value - 32);
  const availableH = Math.max(1, viewport.height.value - 32);
  const fit = Math.min(availableW / width, availableH / height);
  const initial = Math.min(1, fit);
  return { width: width * initial, maxZoom: fit / initial };
});
const imageIndex = computed(() => props.images?.indexOf(props.src) ?? -1);
function step(delta: number) {
  if (!props.open || imageIndex.value < 0) return;
  const next = props.images?.[imageIndex.value + delta];
  if (next) emit("update:src", next);
}
useSwipe(stageRef, {
  onSwipeEnd(_, direction) {
    if (!props.fitImage && zoom.value !== 1) return;
    if (direction === "left") step(1);
    if (direction === "right") step(-1);
  },
});
const stageSize = ref<ImagePreviewSize>({ width: 0, height: 0 });
const dragging = ref(false);
const minimapDragging = ref(false);
let resizeObserver: ResizeObserver | null = null;
let dragState: ImagePreviewDragState | null = null;
let minimapDragState: ImagePreviewMinimapDragState | null = null;
const wheelPixelsPerZoomStep = 100;

const clampedMinZoom = computed(() => Math.max(0.1, Number(props.minZoom) || 0.5));
const clampedMaxZoom = computed(() => Math.max(clampedMinZoom.value, Number(props.maxZoom) || 4));

const baseImageSize = computed(() => {
  const naturalWidth = naturalSize.value.width;
  const naturalHeight = naturalSize.value.height;
  const stageWidth = stageSize.value.width;
  const stageHeight = stageSize.value.height;
  if (!naturalWidth || !naturalHeight || !stageWidth || !stageHeight) {
    return { width: 0, height: 0 };
  }
  const scale = Math.min(stageWidth / naturalWidth, stageHeight / naturalHeight);
  return {
    width: naturalWidth * scale,
    height: naturalHeight * scale,
  };
});

const renderedImageSize = computed(() => ({
  width: baseImageSize.value.width * zoom.value,
  height: baseImageSize.value.height * zoom.value,
}));

const imageStyle = computed(() => {
  if (props.fitImage) {
    return { width: wholeImage.value.width
      ? `${wholeImage.value.width * Math.min(zoom.value, wholeImage.value.maxZoom)}px` : undefined };
  }
  const width = baseImageSize.value.width;
  const height = baseImageSize.value.height;
  return {
    width: width ? `${width}px` : "auto",
    height: height ? `${height}px` : "auto",
    transform: `translate(-50%, -50%) translate(${offset.value.x}px, ${offset.value.y}px) scale(${zoom.value})`,
  };
});

const canPan = computed(
  () =>
    !props.fitImage && (renderedImageSize.value.width > stageSize.value.width + 1 ||
    renderedImageSize.value.height > stageSize.value.height + 1)
);

const minimapSize = computed(() => {
  const naturalWidth = naturalSize.value.width;
  const naturalHeight = naturalSize.value.height;
  if (!naturalWidth || !naturalHeight) return { width: 0, height: 0 };
  const maxWidth = 152;
  const maxHeight = 112;
  const scale = Math.min(maxWidth / naturalWidth, maxHeight / naturalHeight);
  return {
    width: Math.round(naturalWidth * scale),
    height: Math.round(naturalHeight * scale),
  };
});

const minimapStyle = computed(() => ({
  width: `${minimapSize.value.width}px`,
  height: `${minimapSize.value.height}px`,
}));

const minimapViewportStyle = computed(() => {
  const mapWidth = minimapSize.value.width;
  const mapHeight = minimapSize.value.height;
  const stageWidth = stageSize.value.width;
  const stageHeight = stageSize.value.height;
  const imageWidth = renderedImageSize.value.width;
  const imageHeight = renderedImageSize.value.height;
  if (!mapWidth || !mapHeight || !stageWidth || !stageHeight || !imageWidth || !imageHeight) {
    return { display: "none" };
  }

  const imageLeft = stageWidth / 2 - imageWidth / 2 + offset.value.x;
  const imageTop = stageHeight / 2 - imageHeight / 2 + offset.value.y;
  const x = imageWidth > stageWidth ? Math.max(0, Math.min(mapWidth, (-imageLeft / imageWidth) * mapWidth)) : 0;
  const y = imageHeight > stageHeight ? Math.max(0, Math.min(mapHeight, (-imageTop / imageHeight) * mapHeight)) : 0;
  const width =
    imageWidth > stageWidth ? Math.max(12, Math.min(mapWidth, (stageWidth / imageWidth) * mapWidth)) : mapWidth;
  const height =
    imageHeight > stageHeight ? Math.max(12, Math.min(mapHeight, (stageHeight / imageHeight) * mapHeight)) : mapHeight;

  return {
    width: `${Math.min(width, mapWidth - x)}px`,
    height: `${Math.min(height, mapHeight - y)}px`,
    transform: `translate(${x}px, ${y}px)`,
  };
});

function clamp(value: number, min: number, max: number) {
  return Math.min(max, Math.max(min, value));
}

function clampOffset(nextOffset: ImagePreviewOffset = offset.value, nextZoom = zoom.value): ImagePreviewOffset {
  const baseWidth = baseImageSize.value.width;
  const baseHeight = baseImageSize.value.height;
  const imageWidth = baseWidth * nextZoom;
  const imageHeight = baseHeight * nextZoom;
  const maxX = Math.max(0, (imageWidth - stageSize.value.width) / 2);
  const maxY = Math.max(0, (imageHeight - stageSize.value.height) / 2);
  return {
    x: maxX ? clamp(nextOffset.x, -maxX, maxX) : 0,
    y: maxY ? clamp(nextOffset.y, -maxY, maxY) : 0,
  };
}

function setZoom(value: unknown, anchorPoint: ImagePreviewOffset | null = null) {
  const currentZoom = zoom.value;
  const nextZoom = Math.round(clamp(Number(value) || 1, clampedMinZoom.value, clampedMaxZoom.value) * 1000) / 1000;
  if (!anchorPoint || nextZoom === currentZoom) {
    zoom.value = nextZoom;
    offset.value = clampOffset(offset.value, nextZoom);
    return;
  }

  const baseWidth = baseImageSize.value.width;
  const baseHeight = baseImageSize.value.height;
  const stageWidth = stageSize.value.width;
  const stageHeight = stageSize.value.height;
  if (!baseWidth || !baseHeight || !stageWidth || !stageHeight) {
    zoom.value = nextZoom;
    offset.value = clampOffset(offset.value, nextZoom);
    return;
  }

  const currentWidth = baseWidth * currentZoom;
  const currentHeight = baseHeight * currentZoom;
  const currentLeft = stageWidth / 2 - currentWidth / 2 + offset.value.x;
  const currentTop = stageHeight / 2 - currentHeight / 2 + offset.value.y;
  const anchorInImage =
    anchorPoint.x >= currentLeft &&
    anchorPoint.x <= currentLeft + currentWidth &&
    anchorPoint.y >= currentTop &&
    anchorPoint.y <= currentTop + currentHeight;

  zoom.value = nextZoom;
  if (!anchorInImage) {
    offset.value = clampOffset(offset.value, nextZoom);
    return;
  }

  const nextWidth = baseWidth * nextZoom;
  const nextHeight = baseHeight * nextZoom;
  const ratioX = clamp((anchorPoint.x - currentLeft) / currentWidth, 0, 1);
  const ratioY = clamp((anchorPoint.y - currentTop) / currentHeight, 0, 1);
  offset.value = clampOffset(
    {
      x: anchorPoint.x - stageWidth / 2 + nextWidth / 2 - ratioX * nextWidth,
      y: anchorPoint.y - stageHeight / 2 + nextHeight / 2 - ratioY * nextHeight,
    },
    nextZoom
  );
}

function pointerEventTarget(event?: PointerEvent): HTMLElement | null {
  return event?.currentTarget instanceof HTMLElement ? event.currentTarget : null;
}

function resetView() {
  zoom.value = 1;
  offset.value = { x: 0, y: 0 };
}

function updateStageSize() {
  const rect = stageRef.value?.getBoundingClientRect?.();
  if (!rect) return;
  stageSize.value = {
    width: Math.max(1, rect.width),
    height: Math.max(1, rect.height),
  };
  offset.value = clampOffset();
}

function handleImageLoad(event: Event) {
  const image = event.target instanceof HTMLImageElement ? event.target : null;
  if (!image) return;
  naturalSize.value = {
    width: Number(image.naturalWidth || 0),
    height: Number(image.naturalHeight || 0),
  };
  nextTick(() => {
    updateStageSize();
    resetView();
  });
}

function handleWheelZoom(event: WheelEvent) {
  if (!props.src) return;
  event.preventDefault();
  const rawDeltaY = Number(event.deltaY || 0);
  if (!rawDeltaY) return;
  const modeScale = event.deltaMode === 1 ? 16 : event.deltaMode === 2 ? stageSize.value.height : 1;
  const normalizedSteps = clamp((-rawDeltaY * modeScale) / wheelPixelsPerZoomStep, -1, 1);
  if (props.fitImage) {
    const max = Math.min(clampedMaxZoom.value, wholeImage.value.maxZoom);
    zoom.value = clamp(Math.min(zoom.value, max) + normalizedSteps * props.zoomStep, clampedMinZoom.value, max);
    return;
  }
  const rect = stageRef.value?.getBoundingClientRect?.();
  const anchorPoint = rect
    ? {
        x: Number(event.clientX || 0) - rect.left,
        y: Number(event.clientY || 0) - rect.top,
      }
    : null;
  setZoom(zoom.value + normalizedSteps * props.zoomStep, anchorPoint);
}

function handlePointerDown(event: PointerEvent) {
  if (!props.src || !canPan.value) return;
  if (event.pointerType === "mouse" && event.button !== 0) return;
  const target = pointerEventTarget(event);
  dragging.value = true;
  dragState = {
    pointerId: event.pointerId,
    startX: Number(event.clientX || 0),
    startY: Number(event.clientY || 0),
    offsetX: offset.value.x,
    offsetY: offset.value.y,
  };
  target?.setPointerCapture(event.pointerId);
}

function handlePointerMove(event: PointerEvent) {
  if (!dragState || dragState.pointerId !== event.pointerId) return;
  const nextOffset = {
    x: dragState.offsetX + Number(event.clientX || 0) - dragState.startX,
    y: dragState.offsetY + Number(event.clientY || 0) - dragState.startY,
  };
  offset.value = clampOffset(nextOffset);
}

function resetDrag(event?: PointerEvent) {
  if (dragState?.pointerId !== undefined) {
    try {
      pointerEventTarget(event)?.releasePointerCapture(dragState.pointerId);
    } catch {
      // Pointer capture can be released by the browser before this callback.
    }
  }
  dragging.value = false;
  dragState = null;
}

function setOffsetFromMinimapPointer(event: PointerEvent) {
  if (!props.src || !canPan.value) return;
  const rect = minimapDragState?.target?.getBoundingClientRect() || pointerEventTarget(event)?.getBoundingClientRect();
  if (!rect) return;
  const ratioX = clamp((Number(event.clientX || 0) - rect.left) / rect.width, 0, 1);
  const ratioY = clamp((Number(event.clientY || 0) - rect.top) / rect.height, 0, 1);
  const imageWidth = renderedImageSize.value.width;
  const imageHeight = renderedImageSize.value.height;
  const maxX = Math.max(0, (imageWidth - stageSize.value.width) / 2);
  const maxY = Math.max(0, (imageHeight - stageSize.value.height) / 2);
  offset.value = clampOffset({
    x: maxX ? (0.5 - ratioX) * imageWidth : 0,
    y: maxY ? (0.5 - ratioY) * imageHeight : 0,
  });
}

function handleMinimapPointerDown(event: PointerEvent) {
  if (!props.src || !canPan.value) return;
  const target = pointerEventTarget(event);
  minimapDragging.value = true;
  minimapDragState = {
    pointerId: event.pointerId,
    target,
  };
  target?.setPointerCapture(event.pointerId);
  setOffsetFromMinimapPointer(event);
}

function handleMinimapPointerMove(event: PointerEvent) {
  if (!minimapDragState || minimapDragState.pointerId !== event.pointerId) return;
  setOffsetFromMinimapPointer(event);
}

function resetMinimapDrag(event?: PointerEvent) {
  if (minimapDragState?.pointerId !== undefined) {
    try {
      pointerEventTarget(event)?.releasePointerCapture(minimapDragState.pointerId);
    } catch {
      // Pointer capture can be released by the browser before this callback.
    }
  }
  minimapDragging.value = false;
  minimapDragState = null;
}

watch(
  () => [props.open, props.src],
  ([open]) => {
    if (!open) return;
    naturalSize.value = { width: 0, height: 0 };
    nextTick(() => {
      resetView();
      updateStageSize();
    });
  }
);

watch([baseImageSize, stageSize], () => {
  offset.value = clampOffset();
});

watch(stageRef, (element) => {
  resizeObserver?.disconnect?.();
  resizeObserver = null;
  if (!element || typeof ResizeObserver === "undefined") return;
  resizeObserver = new ResizeObserver(updateStageSize);
  resizeObserver.observe(element);
});

onBeforeUnmount(() => {
  resizeObserver?.disconnect?.();
  resizeObserver = null;
  minimapDragState = null;
});
</script>

<template>
  <AppModal
    v-model:open="modalOpen"
    class="app-image-preview-modal"
    :class="{ 'app-image-preview-fit': fitImage }"
    :footer="null"
    centered
    :width="fitImage ? 'max-content' : width"
    :overlay-class="fitImage ? 'bg-transparent backdrop-blur-none' : undefined"
    body-class="app-image-preview-body"
  >
    <div
      ref="stageRef"
      class="app-image-preview-stage"
      :class="{ 'is-image-sized': fitImage, 'is-pannable': canPan, 'is-dragging': dragging }"
      @wheel="handleWheelZoom"
      @pointerdown="handlePointerDown"
      @pointermove="handlePointerMove"
      @pointerup="resetDrag"
      @pointercancel="resetDrag"
      @lostpointercapture="resetDrag"
    >
      <img
        v-if="src"
        ref="imageRef"
        class="app-image-preview-img"
        :style="imageStyle"
        :src="src"
        :alt="alt"
        draggable="false"
        @click="fitImage && (modalOpen = false)"
        @load="handleImageLoad"
      />

      <button
        v-if="images && images.length > 1 && imageIndex >= 0"
        type="button" class="image-step previous" aria-label="上一张" title="上一张"
        :disabled="imageIndex === 0" @click="step(-1)"
      ><ChevronLeft aria-hidden="true" /></button>
      <button
        v-if="images && images.length > 1 && imageIndex >= 0"
        type="button" class="image-step next" aria-label="下一张" title="下一张"
        :disabled="imageIndex === images.length - 1" @click="step(1)"
      ><ChevronRight aria-hidden="true" /></button>
      <button
        v-if="src && !fitImage && minimapSize.width && minimapSize.height"
        type="button"
        class="app-image-preview-minimap"
        :class="{ 'is-dragging': minimapDragging }"
        :style="minimapStyle"
        aria-label="图片当前位置缩略图"
        @pointerdown.stop.prevent="handleMinimapPointerDown"
        @pointermove.stop.prevent="handleMinimapPointerMove"
        @pointerup.stop.prevent="resetMinimapDrag"
        @pointercancel.stop.prevent="resetMinimapDrag"
        @lostpointercapture.stop.prevent="resetMinimapDrag"
      >
        <img :src="src" :alt="`${alt}缩略图`" draggable="false" />
        <span class="app-image-preview-minimap-view" :style="minimapViewportStyle"></span>
      </button>
    </div>
  </AppModal>
</template>

<style scoped src="./AppImagePreviewModal.css"></style>
