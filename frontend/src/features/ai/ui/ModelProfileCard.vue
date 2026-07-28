<script setup lang="ts">
import { computed, ref } from "vue";

import { buildPublicAssetUrl } from "@/shared/config";
import { IMAGE_MODEL_PROVIDER_PRESETS, TEXT_MODEL_PROVIDER_PRESETS } from "../config";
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

type ModelWatermark = {
  label: string;
  url: string;
};

const GENERIC_PROTOCOLS = new Set(["anthropic", "openai"]);
const MODEL_PROVIDER_PRESETS = [...TEXT_MODEL_PROVIDER_PRESETS, ...IMAGE_MODEL_PROVIDER_PRESETS].filter(
  (item) => !item.custom
);

interface ModelProfileCardProps {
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

function modelProviderPartnerLogoUrl(filename: string): string {
  return modelProviderLogoUrl(filename);
}

function fallbackModelProviderLogoUrl(): string {
  return modelProviderLogoUrl("PIPELLM.png");
}

function normalizedMatchText(value: unknown): string {
  return String(value || "")
    .trim()
    .toLowerCase();
}

function normalizedMatchUrl(value: unknown): string {
  return normalizedMatchText(value).replace(/\/+$/, "");
}

function presetWatermark(preset: ModelProviderPreset): ModelWatermark {
  return {
    label: preset.label,
    url: preset.icon,
  };
}

function resolvePresetWatermark(profile: ModelProfile): ModelWatermark | null {
  const baseUrl = normalizedMatchUrl(profile.baseUrl);
  const websiteUrl = normalizedMatchUrl(profile.websiteUrl);
  const name = normalizedMatchText(profile.name);
  const provider = normalizedMatchText(profile.provider);

  if (baseUrl) {
    const match = MODEL_PROVIDER_PRESETS.find((preset) => normalizedMatchUrl(preset.baseUrl) === baseUrl);
    if (match) return presetWatermark(match);
  }

  if (websiteUrl) {
    const match = MODEL_PROVIDER_PRESETS.find((preset) => normalizedMatchUrl(preset.websiteUrl) === websiteUrl);
    if (match) return presetWatermark(match);
  }

  if (name) {
    const match = MODEL_PROVIDER_PRESETS.find((preset) => normalizedMatchText(preset.label) === name);
    if (match) return presetWatermark(match);
  }

  if (provider && !GENERIC_PROTOCOLS.has(provider)) {
    const match = MODEL_PROVIDER_PRESETS.find((preset) =>
      [preset.key, preset.protocol, preset.label].some((value) => normalizedMatchText(value) === provider)
    );
    if (match) return presetWatermark(match);
  }

  return null;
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

const modelWatermark = computed(() => {
  const preset = resolvePresetWatermark(props.profile);
  if (preset) return preset;

  const providerHint = normalizedMatchText(props.profile.provider);
  const reliableProviderHint = GENERIC_PROTOCOLS.has(providerHint) ? "" : providerHint;
  const text = [props.profile.model, props.profile.name, reliableProviderHint, props.profile.websiteUrl, props.profile.baseUrl]
    .join(" ")
    .toLowerCase();
  if (/shengsuanyun|shengsuan|生算云/.test(text)) return { label: "生算云", url: modelProviderPartnerLogoUrl("胜算云.svg") };
  if (/pateway/.test(text)) return { label: "Pateway", url: modelProviderPartnerLogoUrl("PatewayAI.jpg") };
  if (/ccsub/.test(text)) return { label: "CCSub", url: modelProviderPartnerLogoUrl("CCSub.svg") };
  if (/unity2/.test(text)) return { label: "Unity2", url: modelProviderPartnerLogoUrl("Unity2.ai.png") };
  if (/claudeapi/.test(text)) return { label: "ClaudeAPI", url: modelProviderPartnerLogoUrl("ClaudeAPI.png") };
  if (/claudecn/.test(text)) return { label: "ClaudeCN", url: modelProviderPartnerLogoUrl("ClaudeCN.png") };
  if (/crazyrouter/.test(text)) return { label: "CrazyRouter", url: modelProviderPartnerLogoUrl("CrazyRouter.svg") };
  if (/apikey/.test(text)) return { label: "APIKey", url: modelProviderPartnerLogoUrl("APIKEY.FUN.png") };
  if (/apinebula/.test(text)) return { label: "APINebula", url: modelProviderPartnerLogoUrl("APINebula.png") };
  if (/atlascloud/.test(text)) return { label: "AtlasCloud", url: modelProviderPartnerLogoUrl("AtlasCloud.png") };
  if (/siliconflow|silicon\.cn|silicon|硅基流动/.test(text)) return { label: "SiliconFlow", url: modelProviderLogoUrl("SiliconFlow.svg") };
  if (/byteplus/.test(text)) return { label: "BytePlus", url: modelProviderPartnerLogoUrl("BytePlus.png") };
  if (/volces|volcengine|ark\.cn|huoshan|火山/.test(text)) return { label: "火山引擎", url: modelProviderPartnerLogoUrl("火山引擎.png") };
  if (/ucloud/.test(text)) return { label: "UCloud", url: modelProviderPartnerLogoUrl("优云智算.svg") };
  if (/dmx/.test(text)) return { label: "DMX", url: modelProviderPartnerLogoUrl("DMXAPI.svg") };
  if (/aigocode|algocode/.test(text)) return { label: "AIGoCode", url: modelProviderPartnerLogoUrl("AlgoCode.svg") };
  if (/aicodemirror/.test(text)) return { label: "AICodeMirror", url: modelProviderPartnerLogoUrl("AICodeMirror.svg") };
  if (/aicoding/.test(text)) return { label: "AICoding", url: modelProviderPartnerLogoUrl("AICoding.svg") };
  if (/packycode/.test(text)) return { label: "PackyCode", url: modelProviderPartnerLogoUrl("PackyCode.svg") };
  if (/rightcode/.test(text)) return { label: "RightCode", url: modelProviderPartnerLogoUrl("RightCode.svg") };
  if (/runapi/.test(text)) return { label: "RunAPI", url: modelProviderPartnerLogoUrl("RunAPI.jpg") };
  if (/deepseek/.test(text)) return { label: "DeepSeek", url: modelProviderLogoUrl("DeepSeek.svg") };
  if (/gemini|google/.test(text)) return { label: "Gemini", url: modelProviderLogoUrl("Gemini.svg") };
  if (/doubao|seedream|豆包/.test(text)) return { label: "豆包", url: modelProviderLogoUrl("豆包.svg") };
  if (/qwen|tongyi|dashscope|aliyun|alibaba|通义|千问/.test(text)) return { label: "Qwen", url: modelProviderLogoUrl("Qwen.svg") };
  if (/claude|anthropic/.test(text)) return { label: "Claude", url: modelProviderLogoUrl("Anthropic.svg") };
  if (/kimi|moonshot/.test(text)) return { label: "Kimi", url: modelProviderLogoUrl("Kimi.svg") };
  if (/grok|xai/.test(text)) return { label: "Grok", url: modelProviderLogoUrl("Grok.svg") };
  if (/mistral/.test(text)) return { label: "Mistral", url: modelProviderLogoUrl("Mistral.svg") };
  if (/llama|meta/.test(text)) return { label: "Llama", url: modelProviderLogoUrl("Meta.svg") };
  if (/mimo|xiaomi|小米/.test(text)) return { label: "MiMo", url: modelProviderLogoUrl("Xiaomi MiMo.svg") };
  if (/gpt|openai|dall-e/.test(text)) return { label: "OpenAI", url: modelProviderLogoUrl("OpenAI.svg") };
  return { label: "AI", url: fallbackModelProviderLogoUrl() };
});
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
      <strong class="model-profile-provider">{{ providerLabel || "未选择协议" }}</strong>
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
