<script setup lang="ts">
import { computed, ref } from "vue";

import { buildPublicAssetUrl } from "@/shared/config";
import type { ModelProviderPreset } from "../config";

type ModelProfile = {
  apiFormat?: string | undefined;
  apiKey?: string | undefined;
  baseUrl?: string | undefined;
  name?: string | undefined;
  model?: string | undefined;
  provider?: string | undefined;
  websiteUrl?: string | undefined;
};

interface ModelProfileCardProps {
  preset?: ModelProviderPreset | undefined;
  profile: ModelProfile;
  providerLabel?: string | undefined;
  baseUrlLabel?: string | undefined;
  active?: boolean | undefined;
  draggable?: boolean | undefined;
  dragging?: boolean | undefined;
  dropTarget?: boolean | undefined;
}

const props = withDefaults(defineProps<ModelProfileCardProps>(), {
  providerLabel: "",
  baseUrlLabel: "",
  active: false,
  draggable: false,
  dragging: false,
  dropTarget: false,
});

const emit = defineEmits<{
  open: [profile: ModelProfile];
  dragstart: [event: DragEvent];
  dragover: [event: DragEvent];
  drop: [event: DragEvent];
  dragend: [event: DragEvent];
}>();

const suppressOpenAfterDrag = ref(false);

const missingItems = computed(() => {
  const items: string[] = [];
  if (!props.profile.name) items.push("配置名称");
  if (!props.profile.provider) items.push("协议");
  if (!props.profile.model) items.push("模型名称");
  if (!props.profile.baseUrl) items.push("接口");
  if (!props.profile.apiKey) items.push("API Key");
  return items;
});

const incompleteLabel = computed(() => missingItems.value.join("、"));
const apiKeyLabel = computed(() => (props.profile.apiKey ? "API Key 已填写" : "API Key 未配置"));

function modelProviderLogoUrl(filename: string): string {
  return buildPublicAssetUrl(`assets/images/model-provider-logos/${filename}`);
}

function fallbackModelProviderLogoUrl(): string {
  return modelProviderLogoUrl("PIPELLM.png");
}

function handleWatermarkError(event: Event): void {
  const image = event.currentTarget instanceof HTMLImageElement ? event.currentTarget : null;
  if (!image || image.src.endsWith("/PIPELLM.png")) return;
  image.src = fallbackModelProviderLogoUrl();
}

function openProfile(): void {
  if (suppressOpenAfterDrag.value) {
    suppressOpenAfterDrag.value = false;
    return;
  }
  emit("open", props.profile);
}

function handleCardDragStart(event: DragEvent): void {
  suppressOpenAfterDrag.value = true;
  emit("dragstart", event);
}

function handleCardDragEnd(event: DragEvent): void {
  emit("dragend", event);
  window.setTimeout(() => {
    suppressOpenAfterDrag.value = false;
  }, 120);
}

const modelWatermark = computed(() => ({ label: props.preset?.label || "AI", url: props.preset?.icon || fallbackModelProviderLogoUrl() }));
</script>

<template>
  <article
    class="model-profile-card studio-card-base studio-card-base--interactive"
    :class="{
      'studio-card-base--active': active,
      'is-draggable': draggable,
      'studio-card-base--dragging': dragging,
      'studio-card-base--drop-target': dropTarget,
      'is-incomplete': missingItems.length,
    }"
    role="button"
    tabindex="0"
    :draggable="draggable"
    :aria-label="`${profile.name || '未命名配置'}模型配置卡片，按回车编辑，拖动可排序`"
    @click="openProfile"
    @keydown.enter.prevent="openProfile"
    @dragstart="handleCardDragStart"
    @dragover="emit('dragover', $event)"
    @drop="emit('drop', $event)"
    @dragend="handleCardDragEnd"
  >
    <div
      class="model-profile-watermark"
      aria-hidden="true"
    >
      <img :src="modelWatermark.url" :alt="modelWatermark.label" @error="handleWatermarkError" />
    </div>

    <div class="model-profile-card-head">
      <strong class="model-profile-provider">{{ preset?.label || providerLabel || "未选择协议" }}</strong>
      <div class="model-profile-head-actions">
        <div class="model-profile-policy">
          <span v-if="missingItems.length" class="model-profile-incomplete-badge" :title="incompleteLabel">未配置</span>
          <slot name="badges">
            <span class="model-profile-policy-empty">备用</span>
          </slot>
        </div>
      </div>
    </div>

    <div class="model-profile-main">
      <strong>{{ profile.name || "未命名配置" }}</strong>
      <span>{{ profile.model || "未填写模型名称" }}</span>
    </div>

    <div class="model-profile-endpoint">
      <span>{{ baseUrlLabel || "未填写接口地址" }}</span>
      <span :class="{ 'is-missing': !profile.apiKey }">{{ apiKeyLabel }}</span>
    </div>

    <div class="model-profile-card-foot">
      <div class="model-profile-actions" @click.stop>
        <slot name="actions" />
      </div>
    </div>
  </article>
</template>

<style scoped src="../styles/ModelProfileCard.css"></style>
