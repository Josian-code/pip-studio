<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from "vue";
import { FileImage } from "lucide-vue-next";

import { AppButton, AppCard, AppPhonePreview } from "@/shared/ui";
import type { StickerImage, StickerPlan } from "../types";

type PhoneInputFollowOptions = {
  bottomGap?: number | undefined;
  keepVisible?: boolean | undefined;
  pinToBottom?: boolean | undefined;
};

type PreviewBlockKey = "caption" | "image" | "tags" | "title";
type StickerPhonePlanField = "caption" | "title";

type PreviewDragState = {
  active: boolean;
  pointerId: number | null;
  startX: number;
  startY: number;
  switched: boolean;
};

interface StickerPhonePreviewPanelProps {
  plan: StickerPlan;
  selectedImage?: StickerImage | null | undefined;
  selectedImageIndex?: number | undefined;
  editableTags?: string | undefined;
  captionStreaming?: boolean | undefined;
  planning?: boolean | undefined;
  generatingAll?: boolean | undefined;
  generationContinueVisible?: boolean | undefined;
}

const props = withDefaults(defineProps<StickerPhonePreviewPanelProps>(), {
  selectedImage: null,
  selectedImageIndex: 0,
  editableTags: "",
  captionStreaming: false,
  planning: false,
  generatingAll: false,
  generationContinueVisible: false,
});

const emit = defineEmits<{
  "select-image": [image: StickerImage];
  "preview-image": [image: StickerImage];
  "update:editableTags": [value: string];
  "normalize-tags": [];
  "caption-blur": [];
  "save-draft": [];
  "stop-generation": [];
  "continue-generation": [];
  "update-plan-field": [field: StickerPhonePlanField, value: string];
}>();

const titleInput = ref<HTMLTextAreaElement | null>(null);
const captionInput = ref<HTMLTextAreaElement | null>(null);
const phoneViewport = ref<HTMLDivElement | null>(null);
const previewImageDragging = ref(false);
const activePreviewBlock = ref("");
let previewWheelLastAt = 0;
let previewWheelDeltaX = 0;
let previewWheelResetTimer: number | null = null;
let previewWheelGestureLocked = false;
const previewDragState: PreviewDragState = {
  active: false,
  pointerId: null,
  startX: 0,
  startY: 0,
  switched: false,
};

const localEditableTags = computed({
  get: () => props.editableTags,
  set: (value) => emit("update:editableTags", value),
});

const previewBusy = computed(() => props.planning || Boolean(props.selectedImage?.generating));
const phoneStreaming = computed(() => props.captionStreaming || previewBusy.value);
const stopGenerationVisible = computed(
  () => props.planning || props.generatingAll || (props.plan?.images || []).some((item) => item.generating)
);
const previewBusyTitle = computed(() => (props.planning ? "内容规划中" : "配图生成中"));
const previewBusyDescription = computed(() =>
  props.planning
    ? "正在生成内容规划、图片顺序和生图提示词"
    : `正在生成：第 ${props.selectedImage?.order || props.selectedImageIndex + 1} 张贴图`
);

function selectImage(item: StickerImage) {
  emit("select-image", item);
  activatePreviewBlock("image");
}

function selectImageByOffset(offset: number) {
  const images = props.plan?.images || [];
  if (!images.length) return;
  const currentIndex = Math.max(
    0,
    images.findIndex((item) => item.id === props.selectedImage?.id)
  );
  const nextIndex = (currentIndex + offset + images.length) % images.length;
  const image = images[nextIndex];
  if (image) selectImage(image);
}

function handlePhoneWheel(event: WheelEvent) {
  const deltaX = Number(event.deltaX || 0);
  const deltaY = Number(event.deltaY || 0);
  const absX = Math.abs(deltaX);
  const absY = Math.abs(deltaY);
  if (absX < 8 || absX <= absY * 1.18) return;

  event.preventDefault();
  event.stopPropagation();
  if (previewWheelGestureLocked) return;

  previewWheelDeltaX += deltaX;
  if (previewWheelResetTimer) {
    window.clearTimeout(previewWheelResetTimer);
  }
  previewWheelResetTimer = window.setTimeout(() => {
    previewWheelDeltaX = 0;
    previewWheelResetTimer = null;
  }, 140);
  if (Math.abs(previewWheelDeltaX) < 72) return;

  previewWheelLastAt = Date.now();
  previewWheelGestureLocked = true;
  selectImageByOffset(previewWheelDeltaX > 0 ? 1 : -1);
  previewWheelDeltaX = 0;
  if (previewWheelResetTimer) {
    window.clearTimeout(previewWheelResetTimer);
  }
  previewWheelResetTimer = window.setTimeout(() => {
    previewWheelGestureLocked = false;
    previewWheelResetTimer = null;
  }, 260);
}

function resetPreviewDrag(event: PointerEvent) {
  const target = event.currentTarget instanceof Element ? event.currentTarget : null;
  if (target?.releasePointerCapture && previewDragState.pointerId !== null) {
    try {
      target.releasePointerCapture(previewDragState.pointerId);
    } catch {
      // Pointer capture may already be released by the browser.
    }
  }
  previewDragState.active = false;
  previewDragState.pointerId = null;
  previewDragState.startX = 0;
  previewDragState.startY = 0;
  previewDragState.switched = false;
  previewImageDragging.value = false;
}

function handlePhoneImagePointerDown(event: PointerEvent) {
  const images = props.plan?.images || [];
  if (images.length <= 1) return;
  if (event.pointerType === "mouse" && event.button !== 0) return;

  previewDragState.active = true;
  previewDragState.pointerId = event.pointerId;
  previewDragState.startX = Number(event.clientX || 0);
  previewDragState.startY = Number(event.clientY || 0);
  previewDragState.switched = false;
  previewImageDragging.value = true;
  if (event.currentTarget instanceof Element) {
    event.currentTarget.setPointerCapture?.(event.pointerId);
  }
}

function handlePhoneImagePointerMove(event: PointerEvent) {
  if (!previewDragState.active || previewDragState.pointerId !== event.pointerId || previewDragState.switched) return;
  const deltaX = Number(event.clientX || 0) - previewDragState.startX;
  const deltaY = Number(event.clientY || 0) - previewDragState.startY;
  const absX = Math.abs(deltaX);
  const absY = Math.abs(deltaY);
  if (absX < 58 || absX <= absY * 1.15) return;

  event.preventDefault();
  selectImageByOffset(deltaX < 0 ? 1 : -1);
  previewWheelLastAt = Date.now();
  previewDragState.switched = true;
}

function openImagePreview(item: StickerImage | null | undefined) {
  if (!item?.url || props.planning || item?.generating) return;
  if (Date.now() - previewWheelLastAt < 320) return;
  emit("preview-image", item);
}

function activatePreviewBlock(key: PreviewBlockKey) {
  activePreviewBlock.value = key;
}

function clearPreviewBlock() {
  activePreviewBlock.value = "";
}

function selectableClass(key: PreviewBlockKey) {
  return {
    "sticker-preview-selectable": true,
    "is-preview-active": activePreviewBlock.value === key,
  };
}

function handlePreviewPanelPointerDown(event: PointerEvent) {
  const target = event.target instanceof Element ? event.target : null;
  if (target?.closest(".sticker-preview-selectable, .sticker-phone-thumb")) return;
  clearPreviewBlock();
}

function handlePreviewImageClick() {
  activatePreviewBlock("image");
  openImagePreview(props.selectedImage);
}

function keepPhoneInputVisible(element: Element | null | undefined, options: PhoneInputFollowOptions = {}) {
  const viewport = phoneViewport.value;
  if (!viewport || !(element instanceof Element)) return;

  const viewportRect = viewport.getBoundingClientRect();
  const elementRect = element.getBoundingClientRect();
  const bottomGap = Number(options.bottomGap || 28);
  const topGap = 12;
  const targetBottom = viewportRect.bottom - bottomGap;

  if (elementRect.bottom > targetBottom) {
    viewport.scrollTop += elementRect.bottom - targetBottom;
  } else if (elementRect.top < viewportRect.top + topGap) {
    viewport.scrollTop -= viewportRect.top + topGap - elementRect.top;
  }
}

function isActiveElement(element: Element | null) {
  return typeof document !== "undefined" && document.activeElement === element;
}

function isTextCaretNearEnd(element: HTMLInputElement | HTMLTextAreaElement | null) {
  const value = String(element?.value || "");
  if (!value) return true;
  const selectionStart = Number(element?.selectionStart ?? value.length);
  return selectionStart >= value.length - 2;
}

function pinPhoneViewportToBottom() {
  const viewport = phoneViewport.value;
  if (!viewport) return;
  viewport.scrollTop = Math.max(0, viewport.scrollHeight - viewport.clientHeight);
}

function schedulePhoneInputFollow(element: Element | null | undefined, options: PhoneInputFollowOptions = {}) {
  nextTick(() => {
    window.requestAnimationFrame(() => {
      if (options.pinToBottom) {
        pinPhoneViewportToBottom();
        return;
      }
      keepPhoneInputVisible(element, { bottomGap: 34 });
    });
  });
}

function resizeCaptionInput(options: PhoneInputFollowOptions = {}) {
  nextTick(() => {
    const element = captionInput.value;
    if (!element) return;
    const shouldPinToBottom = Boolean(options.keepVisible && isActiveElement(element) && isTextCaretNearEnd(element));
    element.style.height = "auto";
    element.style.height = `${Math.max(32, element.scrollHeight)}px`;
    if (options.keepVisible) {
      schedulePhoneInputFollow(element, { pinToBottom: shouldPinToBottom });
    }
  });
}

function resizeTitleInput(options: PhoneInputFollowOptions = {}) {
  nextTick(() => {
    const element = titleInput.value;
    if (!element) return;
    element.style.height = "auto";
    element.style.height = `${Math.max(34, element.scrollHeight)}px`;
    if (options.keepVisible) {
      schedulePhoneInputFollow(element);
    }
  });
}

function handlePhoneTextFocus(event: FocusEvent) {
  const target = event.target instanceof Element ? event.target : null;
  schedulePhoneInputFollow(target);
}

function handlePreviewTextFocus(event: FocusEvent, key: PreviewBlockKey) {
  activatePreviewBlock(key);
  handlePhoneTextFocus(event);
}

function handlePhoneTextInput(event: Event) {
  const target = event.target instanceof Element ? event.target : null;
  schedulePhoneInputFollow(target);
}

function handlePhoneTitleInput(event: Event) {
  emitPlanTextField("title", event);
  resizeTitleInput({ keepVisible: true });
  handlePhoneTextInput(event);
}

function handleCaptionInput(event: Event) {
  emitPlanTextField("caption", event);
  resizeCaptionInput({ keepVisible: true });
}

function emitPlanTextField(field: StickerPhonePlanField, event: Event) {
  const target = event.target as HTMLInputElement | HTMLTextAreaElement | null;
  emit("update-plan-field", field, target?.value ?? "");
}

watch(
  () => props.plan?.caption,
  () => {
    resizeCaptionInput({ keepVisible: isActiveElement(captionInput.value) });
  },
  { flush: "post" }
);

watch(
  () => props.plan?.title,
  () => {
    resizeTitleInput({ keepVisible: isActiveElement(titleInput.value) });
  },
  { flush: "post" }
);

onMounted(() => {
  resizeTitleInput();
  resizeCaptionInput();
});

onBeforeUnmount(() => {
  if (previewWheelResetTimer) {
    window.clearTimeout(previewWheelResetTimer);
  }
});
</script>

<template>
  <section class="sticker-preview-panel" @pointerdown.capture="handlePreviewPanelPointerDown">
    <AppCard class="page-panel" :bordered="false" title="预览区">
      <template #extra>
        <div class="sticker-preview-head-actions">
          <AppButton
            v-if="stopGenerationVisible"
            class="sticker-stop-generation-button"
            size="large"
            @click.stop="emit('stop-generation')"
          >
            停止生成
          </AppButton>
          <AppButton
            v-else-if="generationContinueVisible"
            class="sticker-continue-generation-button"
            size="large"
            @click.stop="emit('continue-generation')"
          >
            继续生成
          </AppButton>
          <AppButton
            v-else
            class="sticker-save-draft-button"
            type="primary"
            size="large"
            @click.stop="emit('save-draft')"
          >
            保存草稿
          </AppButton>
        </div>
      </template>
      <div class="sticker-phone">
        <AppPhonePreview body-class="sticker-phone-preview-body" :streaming="phoneStreaming">
          <div ref="phoneViewport" class="sticker-phone-viewport">
            <div
              class="sticker-phone-image"
              :class="{
                ...selectableClass('image'),
                'is-dragging': previewImageDragging,
                'is-generating': previewBusy,
              }"
              @wheel="handlePhoneWheel"
              @pointerdown="handlePhoneImagePointerDown"
              @pointermove="handlePhoneImagePointerMove"
              @pointerup="resetPreviewDrag"
              @pointercancel="resetPreviewDrag"
              @lostpointercapture="resetPreviewDrag"
              @click="handlePreviewImageClick"
              @dragstart.prevent
            >
              <img v-if="selectedImage?.url" :src="selectedImage.url" :alt="selectedImage.title" draggable="false" />
              <div v-else class="sticker-phone-empty">
                <FileImage />
                <span>第 {{ selectedImage?.order || 1 }} 张待生成</span>
              </div>
              <div v-if="previewBusy" class="sticker-generate-shimmer" role="status" aria-live="polite">
                <span class="sticker-generate-spinner" aria-hidden="true"></span>
                <strong>{{ previewBusyTitle }}</strong>
                <span>{{ previewBusyDescription }}</span>
              </div>
              <div v-if="plan.images.length" class="sticker-phone-counter">
                {{ selectedImageIndex + 1 }}/{{ plan.images.length }}
              </div>
            </div>

            <div class="sticker-phone-strip">
              <button
                v-for="item in plan.images"
                :key="item.id"
                type="button"
                class="sticker-phone-thumb"
                :class="{ active: selectedImage?.id === item.id }"
                @click="selectImage(item)"
              >
                <img v-if="item.url" :src="item.url" :alt="item.title" />
                <span v-else>{{ item.order }}</span>
              </button>
            </div>

            <div class="sticker-phone-dots" aria-hidden="true">
              <span
                v-for="item in plan.images"
                :key="`dot-${item.id}`"
                :class="{ active: selectedImage?.id === item.id }"
              ></span>
            </div>

            <div class="sticker-phone-text">
              <textarea
                ref="titleInput"
                :value="plan.title"
                class="sticker-phone-title-input"
                :class="selectableClass('title')"
                maxlength="96"
                rows="1"
                placeholder="公众号贴图标题"
                @focus="handlePreviewTextFocus($event, 'title')"
                @click="activatePreviewBlock('title')"
                @input="handlePhoneTitleInput"
              ></textarea>
              <textarea
                ref="captionInput"
                :value="plan.caption"
                class="sticker-phone-caption-input"
                :class="{ ...selectableClass('caption'), 'is-streaming': captionStreaming }"
                rows="1"
                placeholder="填写图片下方配文"
                :readonly="captionStreaming"
                @focus="handlePreviewTextFocus($event, 'caption')"
                @click="activatePreviewBlock('caption')"
                @input="handleCaptionInput"
                @blur="emit('caption-blur')"
              ></textarea>
              <input
                v-model="localEditableTags"
                class="sticker-phone-tags-input"
                :class="selectableClass('tags')"
                placeholder="#标签 #话题"
                @focus="handlePreviewTextFocus($event, 'tags')"
                @click="activatePreviewBlock('tags')"
                @input="handlePhoneTextInput"
                @blur="emit('normalize-tags')"
              />
            </div>
          </div>
        </AppPhonePreview>
      </div>
    </AppCard>
  </section>
</template>

<style scoped src="../styles/StickerPhonePreviewPanel.css"></style>
