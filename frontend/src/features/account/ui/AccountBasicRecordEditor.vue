<script setup lang="ts">
import { computed, ref } from "vue";
import { Camera } from "lucide-vue-next";
import { AppButton, AppFormItem, AppInput, AppUpload } from "@/shared/ui";
import { resolvePlatformLogoUrl } from "@/entities/platform";
import AccountFieldLabel from "./AccountFieldLabel.vue";

type RecordForm = { name: string; displayName: string; avatarUrl: string; accountUrl: string; accountType: string; externalAccountId: string; authorName: string };
const props = defineProps<{
  value: RecordForm;
  avatarPreview?: string | null;
  disabled?: boolean;
}>();
const emit = defineEmits<{
  "update:value": [value: RecordForm];
  "avatar-file": [file: File];
  "avatar-clear": [];
}>();
const uploadError = ref("");
const imageSource = computed(() => props.avatarPreview || resolvePlatformLogoUrl(props.value.avatarUrl));

function update(field: keyof RecordForm, value: unknown) {
  emit("update:value", { ...props.value, [field]: String(value ?? "") });
}

function selectAvatar(file: File) {
  if (props.disabled) return;
  uploadError.value = "";
  if (!["image/png", "image/jpeg", "image/gif"].includes(file.type) || !file.size || file.size > 2 * 1024 * 1024) {
    uploadError.value = "头像支持 PNG、JPEG、GIF，文件不超过 2 MiB。";
    return;
  }
  emit("avatar-file", file);
}

function clearAvatar() {
  if (props.disabled) return;
  uploadError.value = "";
  emit("avatar-clear");
  emit("update:value", { ...props.value, avatarUrl: "" });
}
</script>

<template>
  <div class="flex flex-col gap-5 sm:flex-row sm:items-center">
    <AppFormItem class="order-2 w-full max-w-lg">
      <template #label><AccountFieldLabel label="账号名称" required /></template>
      <AppInput :value="value.name" :maxlength="255" :disabled="disabled" aria-label="账号名称" placeholder="给这个账号起一个容易识别的名称" @update:value="update('name', $event)" />
    </AppFormItem>
    <div class="order-1 flex shrink-0 flex-col items-start gap-2">
      <AppUpload accept="image/png,image/jpeg,image/gif" :disabled="disabled" :before-upload="selectAvatar">
        <button type="button" :disabled="disabled" aria-label="上传账号头像" title="点击更换头像"
          class="group relative flex h-24 w-24 items-center justify-center overflow-hidden rounded-full bg-studio-muted text-2xl font-semibold text-studio-secondary focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-4 focus-visible:outline-studio-primary disabled:cursor-not-allowed disabled:opacity-50">
          <img v-if="imageSource" :src="imageSource" alt="账号头像预览" class="h-full w-full object-cover" />
          <span v-else>{{ value.name.slice(0, 1) || "账" }}</span>
          <span class="absolute inset-x-0 bottom-0 flex h-7 items-center justify-center bg-black/35 text-white transition-colors group-hover:bg-black/55"><Camera :size="16" aria-hidden="true" /></span>
        </button>
      </AppUpload>
      <AppButton v-if="imageSource" type="link" size="small" :disabled="disabled" @click="clearAvatar">移除头像</AppButton>
      <p v-if="uploadError" role="alert" class="text-center text-[12px] leading-5 text-red-600">{{ uploadError }}</p>
    </div>
  </div>
</template>
