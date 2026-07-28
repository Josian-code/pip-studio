<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, ref, watch } from "vue";

import { AppButton, AppModal } from "@/shared/ui";

const COVER_OUTPUT_WIDTH = 900;
const COVER_OUTPUT_HEIGHT = 383;
const MIN_ZOOM = 1;
const MAX_ZOOM = 3;

interface PublishCoverCropModalProps {
  imageUrl?: string | undefined;
  open?: boolean | undefined;
}

const props = withDefaults(defineProps<PublishCoverCropModalProps>(), {
  imageUrl: "",
  open: false,
});

const emit = defineEmits<{
  confirm: [file: File];
  "update:open": [value: boolean];
}>();

const openModel = computed({
  get: () => props.open,
  set: (value) => emit("update:open", value),
});

type Point = {
  x: number;
  y: number;
};

type Size = {
  height: number;
  width: number;
};

const frameRef = ref<HTMLElement | null>(null);
const sourceImage = ref<HTMLImageElement | null>(null);
const imageLoaded = ref(false);
const cropBusy = ref(false);
const cropError = ref("");
const naturalSize = ref<Size>({ width: 0, height: 0 });
const frameSize = ref<Size>({ width: 0, height: 0 });
const zoom = ref(1);
const offset = ref<Point>({ x: 0, y: 0 });
const dragging = ref(false);
const dragStart = ref({ pointerX: 0, pointerY: 0, x: 0, y: 0 });

const scale = computed(() => {
  if (!naturalSize.value.width || !naturalSize.value.height || !frameSize.value.width || !frameSize.value.height) {
    return 1;
  }
  return (
    Math.max(frameSize.value.width / naturalSize.value.width, frameSize.value.height / naturalSize.value.height) *
    zoom.value
  );
});

const imageStyle = computed(() => ({
  width: `${naturalSize.value.width * scale.value}px`,
  height: `${naturalSize.value.height * scale.value}px`,
  transform: `translate3d(${offset.value.x}px, ${offset.value.y}px, 0)`,
}));

const canConfirm = computed(() => Boolean(props.imageUrl && imageLoaded.value && !cropBusy.value));

function shouldUseAnonymousCors(url: string) {
  const text = String(url || "");
  return /^https?:\/\//i.test(text) && !text.startsWith(window.location.origin);
}

function measureFrame() {
  const rect = frameRef.value?.getBoundingClientRect?.();
  if (!rect?.width || !rect?.height) return false;
  frameSize.value = {
    width: rect.width,
    height: rect.height,
  };
  return true;
}

function constrainOffset(nextOffset: Point = offset.value, currentScale = scale.value): Point {
  const renderWidth = naturalSize.value.width * currentScale;
  const renderHeight = naturalSize.value.height * currentScale;
  const width = frameSize.value.width;
  const height = frameSize.value.height;
  if (!renderWidth || !renderHeight || !width || !height) return { x: 0, y: 0 };

  const minX = Math.min(0, width - renderWidth);
  const minY = Math.min(0, height - renderHeight);
  return {
    x: Math.min(0, Math.max(minX, nextOffset.x)),
    y: Math.min(0, Math.max(minY, nextOffset.y)),
  };
}

function resetCrop() {
  if (!measureFrame() || !naturalSize.value.width || !naturalSize.value.height) return;
  zoom.value = 1;
  const baseScale = Math.max(
    frameSize.value.width / naturalSize.value.width,
    frameSize.value.height / naturalSize.value.height
  );
  offset.value = constrainOffset(
    {
      x: (frameSize.value.width - naturalSize.value.width * baseScale) / 2,
      y: (frameSize.value.height - naturalSize.value.height * baseScale) / 2,
    },
    baseScale
  );
}

function loadImage() {
  cropError.value = "";
  imageLoaded.value = false;
  sourceImage.value = null;
  naturalSize.value = { width: 0, height: 0 };
  offset.value = { x: 0, y: 0 };
  if (!props.imageUrl) return;

  const image = new Image();
  if (shouldUseAnonymousCors(props.imageUrl)) {
    image.crossOrigin = "anonymous";
  }
  image.onload = async () => {
    naturalSize.value = {
      width: image.naturalWidth || image.width,
      height: image.naturalHeight || image.height,
    };
    sourceImage.value = image;
    imageLoaded.value = true;
    await nextTick();
    resetCrop();
  };
  image.onerror = () => {
    cropError.value = "封面图片加载失败，请重新生成或上传。";
  };
  image.src = props.imageUrl;
}

function startDrag(event: PointerEvent) {
  if (!imageLoaded.value) return;
  dragging.value = true;
  dragStart.value = {
    pointerX: event.clientX,
    pointerY: event.clientY,
    x: offset.value.x,
    y: offset.value.y,
  };
  (event.currentTarget as HTMLElement | null)?.setPointerCapture?.(event.pointerId);
}

function moveDrag(event: PointerEvent) {
  if (!dragging.value) return;
  offset.value = constrainOffset({
    x: dragStart.value.x + event.clientX - dragStart.value.pointerX,
    y: dragStart.value.y + event.clientY - dragStart.value.pointerY,
  });
}

function endDrag(event: PointerEvent) {
  dragging.value = false;
  (event.currentTarget as HTMLElement | null)?.releasePointerCapture?.(event.pointerId);
}

function updateZoom(event: Event) {
  const previousScale = scale.value;
  const frameCenter = {
    x: frameSize.value.width / 2,
    y: frameSize.value.height / 2,
  };
  const cropCenter = {
    x: (frameCenter.x - offset.value.x) / previousScale,
    y: (frameCenter.y - offset.value.y) / previousScale,
  };
  zoom.value = Math.min(
    MAX_ZOOM,
    Math.max(MIN_ZOOM, Number((event.target as HTMLInputElement | null)?.value) || MIN_ZOOM)
  );
  const nextScale = scale.value;
  offset.value = constrainOffset({
    x: frameCenter.x - cropCenter.x * nextScale,
    y: frameCenter.y - cropCenter.y * nextScale,
  });
}

async function confirmCrop() {
  if (!canConfirm.value || !sourceImage.value) return;
  cropBusy.value = true;
  cropError.value = "";
  try {
    const canvas = document.createElement("canvas");
    canvas.width = COVER_OUTPUT_WIDTH;
    canvas.height = COVER_OUTPUT_HEIGHT;
    const context = canvas.getContext("2d") as CanvasRenderingContext2D;
    const currentScale = scale.value;
    const sourceX = Math.max(0, -offset.value.x / currentScale);
    const sourceY = Math.max(0, -offset.value.y / currentScale);
    const sourceWidth = Math.min(naturalSize.value.width - sourceX, frameSize.value.width / currentScale);
    const sourceHeight = Math.min(naturalSize.value.height - sourceY, frameSize.value.height / currentScale);

    context.drawImage(
      sourceImage.value,
      sourceX,
      sourceY,
      sourceWidth,
      sourceHeight,
      0,
      0,
      COVER_OUTPUT_WIDTH,
      COVER_OUTPUT_HEIGHT
    );

    const blob = await new Promise<Blob>((resolve, reject) => {
      canvas.toBlob(
        (result) => {
          if (result) {
            resolve(result);
            return;
          }
          reject(new Error("封面裁切失败"));
        },
        "image/jpeg",
        0.92
      );
    });
    const file = new File([blob], `cover-${COVER_OUTPUT_WIDTH}x${COVER_OUTPUT_HEIGHT}.jpg`, {
      type: "image/jpeg",
      lastModified: Date.now(),
    });
    emit("confirm", file);
    openModel.value = false;
  } catch (error) {
    cropError.value = error instanceof Error ? error.message : "封面裁切失败，请换一张图片重试。";
  } finally {
    cropBusy.value = false;
  }
}

watch(
  () => [props.open, props.imageUrl],
  async ([open]) => {
    if (!open) return;
    await nextTick();
    measureFrame();
    loadImage();
  },
  { immediate: true }
);

onBeforeUnmount(() => {
  dragging.value = false;
});
</script>

<template>
  <AppModal
    v-model:open="openModel"
    title="封面裁切"
    centered
    width="780px"
    :destroy-on-close="true"
    :mask-closable="!cropBusy"
  >
    <div class="publish-cover-crop-modal-vue">
      <div class="publish-cover-crop-main-vue">
        <div class="publish-cover-crop-head-vue">
          <span>裁切结果</span>
          <strong>900 × 383</strong>
        </div>
        <div
          ref="frameRef"
          :class="['publish-cover-crop-frame-vue', { 'is-dragging': dragging }]"
          @pointerdown="startDrag"
          @pointermove="moveDrag"
          @pointerup="endDrag"
          @pointercancel="endDrag"
          @pointerleave="endDrag"
        >
          <img v-if="imageUrl" :src="imageUrl" alt="封面裁切预览" :style="imageStyle" draggable="false" />
        </div>
        <div class="publish-cover-crop-controls-vue">
          <span>缩放</span>
          <input :value="zoom" type="range" min="1" max="3" step="0.01" @input="updateZoom" />
          <button type="button" @click="resetCrop">重置</button>
        </div>
      </div>

      <div class="publish-cover-crop-original-vue">
        <span>完整图</span>
        <div class="publish-cover-crop-original-box-vue">
          <img v-if="imageUrl" :src="imageUrl" alt="封面完整预览" />
        </div>
      </div>

      <p v-if="cropError" class="publish-cover-crop-error-vue">{{ cropError }}</p>
    </div>

    <template #footer>
      <div class="publish-cover-crop-footer-vue">
        <AppButton :disabled="cropBusy" @click="openModel = false">取消</AppButton>
        <AppButton type="primary" :loading="cropBusy" :disabled="!canConfirm" @click="confirmCrop">
          确认裁切
        </AppButton>
      </div>
    </template>
  </AppModal>
</template>

<style scoped src="../styles/PublishCoverCropModal.css"></style>
