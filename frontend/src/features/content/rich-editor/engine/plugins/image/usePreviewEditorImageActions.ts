import { ref } from "vue";

import type { RichEditorGenerateImagePayload, RichEditorImageResult } from "../../../types";
import { inferRichEditorImageFileName } from "./imageFile";

type PreviewEditorImageNotify = {
  warning: (message: string) => void;
  success: (message: string) => void;
  error: (message: string) => void;
};

type PreviewEditorImageActionsOptions = {
  getArticleId: () => unknown;
  getFileInput: () => HTMLInputElement | null | undefined;
  insertImage: (src: string | null | undefined, alt: string) => void;
  uploadImage?: (
    formData: FormData
  ) => Promise<RichEditorImageResult | null | undefined> | RichEditorImageResult | null | undefined;
  generateImage?: (
    payload: RichEditorGenerateImagePayload
  ) => Promise<RichEditorImageResult | null | undefined> | RichEditorImageResult | null | undefined;
  notify: PreviewEditorImageNotify;
};

type FileInputTarget = EventTarget & {
  files?: FileList | null | undefined;
  value: string;
};

function resolveFileInputTarget(event: Event | null | undefined): FileInputTarget | null {
  const target = event?.target;
  return target && typeof target === "object" ? (target as FileInputTarget) : null;
}

function errorMessage(error: unknown, fallback: string): string {
  if (error instanceof Error && error.message) return error.message;
  if (error && typeof error === "object" && "message" in error) {
    const message = (error as { message?: unknown }).message;
    if (message) return String(message);
  }
  return fallback;
}

export function usePreviewEditorImageActions(options: Partial<PreviewEditorImageActionsOptions> = {}) {
  const { getArticleId, getFileInput, insertImage, uploadImage, generateImage, notify } =
    options as PreviewEditorImageActionsOptions;

  const imageOpen = ref(false);
  const imageAlt = ref("配图");
  const imagePrompt = ref("");
  const imagePreviewUrl = ref("");
  const imagePreviewName = ref("");
  const imageLoading = ref(false);
  const imageUploading = ref(false);

  function openImageDialog() {
    imageAlt.value = "配图";
    imagePrompt.value = "";
    imagePreviewUrl.value = "";
    imagePreviewName.value = "";
    imageOpen.value = true;
  }

  function chooseLocalImage() {
    getFileInput()?.click?.();
  }

  async function uploadLocalImage(event?: Event) {
    const target = resolveFileInputTarget(event);
    const file = target?.files?.[0];
    if (target) target.value = "";
    if (!file) return;
    if (!getArticleId()) {
      notify.warning("请先保存为草稿，再插入本地图片。");
      return;
    }
    imageUploading.value = true;
    const formData = new FormData();
    formData.append("image", file, inferRichEditorImageFileName(file));
    try {
      if (typeof uploadImage !== "function") {
        throw new Error("编辑器未配置图片上传服务。");
      }
      const result = await uploadImage(formData);
      if (!result?.url) {
        throw new Error("图片上传没有返回可用地址。");
      }
      insertImage(result.url, result.name || imageAlt.value || "配图");
      imageOpen.value = false;
      notify.success("图片已插入");
    } catch (error) {
      notify.error(errorMessage(error, "图片上传失败"));
    } finally {
      imageUploading.value = false;
    }
  }

  async function generateAiImage() {
    if (!getArticleId()) {
      notify.warning("请先保存为草稿，再生成正文配图。");
      return;
    }
    const prompt = imagePrompt.value.trim();
    if (!prompt) {
      notify.warning("先输入图片生成要求。");
      return;
    }
    imageLoading.value = true;
    try {
      if (typeof generateImage !== "function") {
        throw new Error("编辑器未配置图片生成服务。");
      }
      const result = await generateImage({
        promptHint: prompt,
      });
      if (!result?.url) {
        throw new Error("AI 图片没有返回可用地址。");
      }
      imagePreviewUrl.value = result.url || "";
      imagePreviewName.value = result.name || "AI 配图";
      notify.success("AI 图片已生成，确认后再插入正文");
    } catch (error) {
      notify.error(errorMessage(error, "AI 图片生成失败"));
    } finally {
      imageLoading.value = false;
    }
  }

  function insertAiPreviewImage() {
    if (!imagePreviewUrl.value) {
      notify.warning("先生成一张 AI 图片预览。");
      return;
    }
    insertImage(imagePreviewUrl.value, imagePreviewName.value || imageAlt.value || "AI 配图");
    imageOpen.value = false;
  }

  return {
    imageAlt,
    imageLoading,
    imageOpen,
    imagePreviewName,
    imagePreviewUrl,
    imagePrompt,
    imageUploading,
    chooseLocalImage,
    generateAiImage,
    insertAiPreviewImage,
    openImageDialog,
    uploadLocalImage,
  };
}
