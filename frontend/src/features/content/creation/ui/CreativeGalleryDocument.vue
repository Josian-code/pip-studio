<script setup lang="ts">
import { onBeforeUnmount, ref, watch } from "vue";
import { ArrowDown, ArrowUp, Crop, ImagePlus, RefreshCw, Trash2, WandSparkles } from "lucide-vue-next";
import { ImmutableImagePicker, ImmutableImagePreview } from "@/features/material";
import type { ImmutableImage } from "@/features/material";
import { AppButton, AppInput, AppTextarea, AppTooltip } from "@/shared/ui";
import { appMessage } from "@/shared/lib/notification";
import type { ContentDocument, ContentImageEvidence } from "../api/content-revision.api";
import type { ImageEditTarget } from "../api/content-image-edit.api";
import { creativeDocumentKey } from "../lib/creative-document";

const props = defineProps<{
  document: Extract<ContentDocument, { schemaVersion: 4 }>;
  workspaceId: string;
  readOnly: boolean;
  saving: boolean;
}>();
const emit = defineEmits<{ change: [value: ContentDocument]; interactionChange: [value: boolean]; editImage: [target: ImageEditTarget]; cropImage: [target: ImageEditTarget] }>();
const pickerOpen = ref(false);
let pickerSource = "";
let pickerWorkspace = "";
let replacement: { index: number; assetId: string } | null = null;
watch(pickerOpen, (open) => emit("interactionChange", open), { flush: "sync" });
onBeforeUnmount(() => emit("interactionChange", false));
watch(
  () => [props.workspaceId, props.document],
  () => {
    if (pickerOpen.value &&
        (pickerWorkspace !== props.workspaceId || pickerSource !== creativeDocumentKey(props.document))) {
      pickerOpen.value = false;
      appMessage.info("图片组已变化，请重新选择图片。");
    }
  }
);

function change(field: "title" | "summary", value: string) {
  if (!props.readOnly && !props.saving) emit("change", { ...props.document, [field]: value });
}
function openPicker(index?: number) {
  if (props.readOnly || props.saving || (index === undefined && props.document.media.length >= 20)
      || (index !== undefined && !props.document.media[index])) return;
  replacement = index === undefined ? null : { index, assetId: props.document.media[index]!.assetId };
  pickerSource = creativeDocumentKey(props.document);
  pickerWorkspace = props.workspaceId;
  pickerOpen.value = true;
}
function add(image: ImmutableImage) {
  if (!pickerOpen.value || props.readOnly || props.saving ||
      image.workspaceId !== props.workspaceId || pickerWorkspace !== props.workspaceId ||
      pickerSource !== creativeDocumentKey(props.document) ||
      (replacement && props.document.media[replacement.index]?.assetId !== replacement.assetId)) {
    appMessage.warning("图片组已变化，请重新选择图片。");
    pickerOpen.value = false;
    return;
  }
  if (!replacement && props.document.media.length >= 20) return;
  if (replacement && replacement.assetId === image.assetId) {
    pickerOpen.value = false;
    return;
  }
  const { schemaVersion, contentType, sizeBytes, width, height, checksum } = image;
  const evidence: ContentImageEvidence = { schemaVersion, contentType, sizeBytes, width, height, checksum };
  const media = [...props.document.media];
  const next = { role: "gallery" as const, assetId: image.assetId, image: evidence };
  if (replacement) media[replacement.index] = next;
  else media.push(next);
  emit("change", {
    ...props.document,
    media,
  });
  pickerOpen.value = false;
}
function move(index: number, offset: number) {
  const next = index + offset;
  if (props.readOnly || props.saving || next < 0 || next >= props.document.media.length) return;
  const media = [...props.document.media];
  [media[index], media[next]] = [media[next]!, media[index]!];
  emit("change", { ...props.document, media });
}
function remove(index: number) {
  if (!props.readOnly && !props.saving)
    emit("change", { ...props.document, media: props.document.media.filter((_, position) => position !== index) });
}
</script>

<template>
  <div class="creative-document creative-gallery">
    <label class="creative-field">
      <span>作品标题</span>
      <AppInput :value="document.title" :maxlength="1000" :disabled="readOnly || saving"
        aria-label="图片作品标题" @update:value="change('title', $event)" />
    </label>
    <label class="creative-field">
      <span>配文</span>
      <AppTextarea :value="document.summary" :maxlength="8000" :rows="4" :disabled="readOnly || saving"
        aria-label="图片作品配文" @update:value="change('summary', $event)" />
    </label>
    <div class="creative-row">
      <h2>图片顺序 · {{ document.media.length }}/20</h2>
      <AppButton v-if="!readOnly" :icon="ImagePlus" :disabled="saving || document.media.length >= 20"
        @click="openPicker()">添加图片</AppButton>
      <AppButton v-if="!readOnly" :icon="WandSparkles" :disabled="saving || document.media.length >= 20"
        @click="emit('editImage', { operation: 'appendGallery', role: 'gallery' })">AI 添加图片</AppButton>
    </div>
    <p v-if="!document.media.length">尚无图片</p>
    <ol v-else class="creative-gallery-list">
      <li v-for="(item, index) in document.media" :key="`${index}:${item.assetId}`">
        <ImmutableImagePreview :image="{ ...item.image, assetId: item.assetId, workspaceId }"
          :alt="`图片 ${index + 1}`" />
        <div class="creative-gallery-meta">
          <span>{{ index === 0 ? "首图" : `第 ${index + 1} 张` }} · {{ item.image.width }} × {{ item.image.height }}</span>
          <div v-if="!readOnly" class="creative-row">
            <AppTooltip title="更换这张图片">
              <AppButton :icon="RefreshCw" size="icon" aria-label="更换这张图片" :disabled="saving"
                @click="openPicker(index)" />
            </AppTooltip>
            <AppTooltip title="重新创作这张图片">
              <AppButton :icon="WandSparkles" size="icon" :aria-label="`重新创作第 ${index + 1} 张图片`"
                :disabled="saving" @click="emit('editImage', { operation: 'replaceGallery', role: 'gallery', mediaIndex: index, sourceAssetId: item.assetId })" />
            </AppTooltip>
            <AppTooltip title="裁切这张图片">
              <AppButton :icon="Crop" size="icon" aria-label="裁切这张图片" :disabled="saving"
                @click="emit('cropImage', { operation: 'crop', role: 'gallery', mediaIndex: index, sourceAssetId: item.assetId })" />
            </AppTooltip>
            <AppTooltip title="上移图片">
              <AppButton :icon="ArrowUp" size="icon" aria-label="上移图片" :disabled="saving || index === 0"
                @click="move(index, -1)" />
            </AppTooltip>
            <AppTooltip title="下移图片">
              <AppButton :icon="ArrowDown" size="icon" aria-label="下移图片"
                :disabled="saving || index === document.media.length - 1" @click="move(index, 1)" />
            </AppTooltip>
            <AppTooltip title="移除图片">
              <AppButton :icon="Trash2" size="icon" aria-label="移除图片" :disabled="saving"
                @click="remove(index)" />
            </AppTooltip>
          </div>
        </div>
      </li>
    </ol>
    <ImmutableImagePicker v-model:open="pickerOpen" :workspace-id="workspaceId" :disabled="readOnly || saving"
      @select="add" />
  </div>
</template>
