<script setup lang="ts">
import { computed, ref, watch } from "vue";
import { Image, RefreshCw, Upload } from "lucide-vue-next";
import { AppAlert, AppButton, AppInput, AppModal, AppPagination, AppSelect, AppUpload } from "@/shared/ui";
import type { ImmutableImage } from "../api/immutable-image.api";
import {
  IMMUTABLE_IMAGE_PICKER_SIZE,
  IMMUTABLE_IMAGE_PICKER_MAX_PAGE,
  useImmutableImagePicker,
} from "../model/useImmutableImagePicker";
import ImmutableImagePreview from "./ImmutableImagePreview.vue";

const props = defineProps<{ open: boolean; workspaceId: string; disabled?: boolean; withDescription?: boolean }>();
const emit = defineEmits<{ "update:open": [value: boolean]; select: [image: ImmutableImage, alt: string] }>();
const { page, directory, selected, listing, busy, error, requestId, load, upload, submit, turnPage } =
  useImmutableImagePicker(
    () => props.workspaceId,
    () => props.open
  );
const ready = ref(false);
const alt = ref("");
const choices = computed(() => {
  const images = [...directory.value.records];
  if (selected.value && !images.some((image) => image.assetId === selected.value?.assetId))
    images.unshift(selected.value);
  return images.map((image) => ({
    value: image.assetId,
    label: `${image.fileName} (${image.width} × ${image.height})`,
  }));
});
watch(selected, () => {
  ready.value = false;
  alt.value = "";
});
function choose(value: unknown) {
  selected.value = directory.value.records.find((image) => image.assetId === value) ?? selected.value;
}
function confirm() {
  if (!props.disabled && !busy.value && !requestId.value && ready.value && selected.value) {
    emit("select", selected.value, alt.value);
  }
}
async function acceptUpload(file: File): Promise<void> {
  if (!props.disabled) await upload(file);
}
</script>

<template>
  <AppModal
    :open="open"
    title="选择图片"
    size="lg"
    :closable="!busy"
    :mask-closable="!busy"
    @update:open="!busy && emit('update:open', $event)"
  >
    <div class="immutable-image-picker">
      <div class="immutable-image-actions">
        <AppUpload
          accept="image/jpeg,image/png,.jpg,.jpeg,.png"
          :disabled="disabled || busy || Boolean(requestId)"
          :before-upload="acceptUpload"
        >
          <AppButton :icon="Upload" :disabled="disabled || busy || Boolean(requestId)" :loading="busy"
            >上传图片</AppButton
          >
        </AppUpload>
        <AppButton :icon="RefreshCw" :disabled="listing || busy" @click="load">刷新目录</AppButton>
      </div>
      <AppAlert v-if="error" type="warning" :message="error" />
      <div v-if="requestId" class="immutable-image-recovery">
        <p>原上传请求：{{ requestId }}</p>
        <div class="immutable-image-actions">
          <AppButton :disabled="busy" @click="submit(true)">查询原上传</AppButton>
          <AppButton :disabled="busy || disabled" @click="submit(false)">原请求重试</AppButton>
        </div>
      </div>
      <label class="immutable-image-field">
        <span>图片目录</span>
        <AppSelect
          :value="selected?.assetId"
          :options="choices"
          :disabled="listing || busy || disabled"
          placeholder="选择一张图片"
          aria-label="图片目录"
          @update:value="choose"
        />
      </label>
      <p v-if="listing" role="status">正在读取图片目录...</p>
      <p v-else-if="!choices.length">暂无图片</p>
      <AppPagination
        :offset="(page - 1) * IMMUTABLE_IMAGE_PICKER_SIZE"
        :limit="IMMUTABLE_IMAGE_PICKER_SIZE"
        :total="Math.min(directory.totalCount, IMMUTABLE_IMAGE_PICKER_MAX_PAGE * IMMUTABLE_IMAGE_PICKER_SIZE)"
        :loading="listing"
        :disabled="busy"
        @change="turnPage"
      />
      <ImmutableImagePreview
        v-if="selected"
        :key="selected.assetId"
        :image="selected"
        :alt="alt"
        @ready="ready = $event"
      />
      <label v-if="withDescription && selected" class="immutable-image-field">
        <span>图片说明</span>
        <AppInput v-model:value="alt" :maxlength="1000" :disabled="disabled || busy" aria-label="图片说明" />
      </label>
    </div>
    <template #footer>
      <AppButton :disabled="busy" @click="emit('update:open', false)">取消</AppButton>
      <AppButton :icon="Image" :disabled="disabled || busy || !ready || Boolean(requestId)" @click="confirm"
        >使用这张图片</AppButton
      >
    </template>
  </AppModal>
</template>

<style src="../styles/ImmutableImage.css"></style>
