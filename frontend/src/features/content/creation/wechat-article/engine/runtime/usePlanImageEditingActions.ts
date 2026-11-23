import { useWriterWorkbenchHost } from "./writerWorkbenchHost";
import { nextTick, watch, type Ref } from "vue";

import { generateArticleImage, uploadArticleImage } from "@/features/content/editor";

import {
  buildPlanImageDraft,
  currentPlanImageWidthPercentFromHtml,
  updateContentPlanImageMetadata,
} from "../../lib/planImageEditing";
import { inferPreviewImageFileName, planImagePromptText, planImageWidthPercent } from "../../lib/previewImages";
import { htmlSourceWithImageWidthById } from "../../lib/previewImageSourceEditing";
import type { PlanImageDraft, PlanImageLike } from "../../types/planImageTypes";

type ArticleId = string | number | null | undefined;

type PlanImageEditMode = string;

type PlanImageEditingState = {
  planImageEditMode: Ref<PlanImageEditMode>;
  planImageEditParagraphIndex: Ref<number>;
  planImageEditPrompt: Ref<string>;
  planImageEditSectionIndex: Ref<number>;
  planImageEditWidthPercent: Ref<number>;
  planImageFileInput: Ref<HTMLInputElement | null>;
  planImageRegenerateLoading: Ref<boolean>;
  planImageRegenerateOpen: Ref<boolean>;
  planImageRegenerateTarget: Ref<PlanImageLike | null>;
  planImageReplacementFile: Ref<File | null>;
  planImageReplacementName: Ref<string>;
  planImageReplacementPreviewUrl: Ref<string>;
  planImageUploadLoading: Ref<boolean>;
};

type PlanImageStreamState = {
  active?: boolean | undefined;
  articleId?: ArticleId | undefined;
  contentFormat?: string | undefined;
  contentPlan?: unknown | undefined;
  markdown: string;
};

type NotifyApi = {
  error: (message: string) => void;
  info: (message: string) => void;
  success: (message: string) => void;
  warning: (message: string) => void;
};

type ImageServiceResult = {
  name?: string | undefined;
  url?: string | undefined;
};

function planImageWidthOption(...values: unknown[]): number {
  for (const value of values) {
    if (value === null || value === undefined || value === "") continue;
    const numeric = Number(value);
    if (Number.isFinite(numeric)) return numeric;
  }
  return 100;
}

type PlanImageEditDomEvent = {
  currentTarget?: {
    blur?: (() => void) | undefined;
  } | null;
  preventDefault?: (() => void) | undefined;
  stopPropagation?: (() => void) | undefined;
};

export type UsePlanImageEditingActionsOptions = {
  applyPendingPreviewScrollRestore: () => void;
  getPreviewScrollElement: () => { scrollTop?: number } | null;
  notify: NotifyApi;
  queuePreviewScrollRestore: (previewTop: number, pageTop: number, duration?: number) => void;
  rememberPreviewHistoryBaseline: () => void;
  replaceOrInsertPlanImageInSource: (
    image: PlanImageDraft,
    url: string,
    name: string,
    prompt: string,
    options: { forcePosition: boolean; widthPercent: number }
  ) => boolean;
  saveStreamDraft: (options: { silent: boolean; syncRoute?: boolean }) => Promise<unknown>;
  schedulePreviewRefreshAfterInlineCommit: () => void;
  setInlineCommitLockUntil: (timestamp: number) => void;
  state: PlanImageEditingState;
  stream: PlanImageStreamState;
};

function errorMessage(error: unknown): string {
  return error instanceof Error ? error.message : String(error || "");
}

export function usePlanImageEditingActions(options: UsePlanImageEditingActionsOptions) {
  const host = useWriterWorkbenchHost();
  const {
    stream,
    state,
    saveStreamDraft,
    replaceOrInsertPlanImageInSource,
    rememberPreviewHistoryBaseline,
    schedulePreviewRefreshAfterInlineCommit,
    queuePreviewScrollRestore,
    applyPendingPreviewScrollRestore,
    getPreviewScrollElement,
    setInlineCommitLockUntil,
    notify,
  } = options;

  const {
    planImageFileInput,
    planImageRegenerateOpen,
    planImageRegenerateLoading,
    planImageUploadLoading,
    planImageRegenerateTarget,
    planImageEditMode,
    planImageEditSectionIndex,
    planImageEditParagraphIndex,
    planImageEditPrompt,
    planImageEditWidthPercent,
    planImageReplacementFile,
    planImageReplacementPreviewUrl,
    planImageReplacementName,
  } = state;

  function currentPlanImageDraft(): PlanImageDraft {
    return buildPlanImageDraft(planImageRegenerateTarget.value || {}, {
      paragraphIndex: planImageEditParagraphIndex.value,
      prompt: planImageEditPrompt.value,
      sectionIndex: planImageEditSectionIndex.value,
      widthPercent: planImageEditWidthPercent.value,
    });
  }

  function updatePlanImageMetadata(imageId: unknown, patch: PlanImageDraft) {
    updateContentPlanImageMetadata(
      stream.contentPlan && typeof stream.contentPlan === "object" ? stream.contentPlan : null,
      imageId,
      patch
    );
  }

  function clearPlanImageReplacementFile() {
    if (planImageReplacementPreviewUrl.value) {
      URL.revokeObjectURL(planImageReplacementPreviewUrl.value);
    }
    planImageReplacementFile.value = null;
    planImageReplacementPreviewUrl.value = "";
    planImageReplacementName.value = "";
  }

  function currentPlanImageWidthPercent(image: PlanImageLike | null | undefined) {
    if (stream.contentFormat === "html") {
      return currentPlanImageWidthPercentFromHtml(stream.markdown, image);
    }
    return planImageWidthPercent(image);
  }

  function openPlanImageRegenerateDialog(image: PlanImageLike | null | undefined) {
    if (host?.readOnly.value) return;
    if (planImageRegenerateLoading.value || planImageUploadLoading.value) {
      notify.info("已有一张正文插图正在处理。");
      return;
    }
    clearPlanImageReplacementFile();
    planImageRegenerateTarget.value = image || null;
    planImageEditMode.value = "prompt";
    planImageEditSectionIndex.value = Math.max(
      1,
      Number(
        image?.sectionIndex ||
          image?.section_index ||
          image?.insertAfterSectionIndex ||
          image?.insert_after_section_index ||
          1
      ) || 1
    );
    planImageEditParagraphIndex.value = Math.max(
      1,
      Number(
        image?.paragraphIndex ||
          image?.paragraph_index ||
          image?.insertAfterParagraphIndex ||
          image?.insert_after_paragraph_index ||
          1
      ) || 1
    );
    planImageEditPrompt.value = planImagePromptText(image);
    planImageEditWidthPercent.value = currentPlanImageWidthPercent(image);
    planImageRegenerateOpen.value = true;
  }

  function switchPlanImageEditMode(mode: PlanImageEditMode, event: PlanImageEditDomEvent | null = null) {
    event?.preventDefault?.();
    event?.stopPropagation?.();
    event?.currentTarget?.blur?.();
    const previewTop = Number(getPreviewScrollElement()?.scrollTop || 0);
    const pageTop = Number(window.scrollY || document.documentElement?.scrollTop || 0);
    planImageEditMode.value = mode;
    queuePreviewScrollRestore(previewTop, pageTop, 1200);
    nextTick(() => window.requestAnimationFrame(() => applyPendingPreviewScrollRestore()));
  }

  async function ensurePlanImageArticleReady(actionText = "处理正文插图") {
    if (stream.active) {
      throw new Error("正文还在生成中，等这一轮完成后再处理配图。");
    }
    if (stream.contentFormat !== "html") {
      throw new Error("当前文章不是可视化正文，暂不支持在规划区替换配图。");
    }
    if (!stream.markdown.trim()) {
      throw new Error("先生成正文，再处理配图。");
    }
    if (!stream.articleId) {
      const saved = await saveStreamDraft({ silent: true });
      if (!saved || !stream.articleId) {
        throw new Error(`请先保存为草稿，再${actionText}。`);
      }
    }
  }

  async function regeneratePlanImage() {
    if (host && (host.readOnly.value || host.saving.value)) return;
    const image = planImageRegenerateTarget.value;
    if (!image) return;
    if (planImageRegenerateLoading.value) return;
    const draftImage = currentPlanImageDraft();
    const prompt = draftImage.prompt.trim();
    if (!prompt) {
      notify.warning("先填写图片提示词。");
      return;
    }
    planImageRegenerateLoading.value = true;
    try {
      await ensurePlanImageArticleReady("重新生成配图");
      const generated = host ? await host.generateImage({ prompt, purpose: "replace", sourceUrl: String(image["url"] || image["imageUrl"] || "") }) : null;
      if (host && !generated) { planImageRegenerateOpen.value = false; return; }
      const result = generated ? { url: generated.url, name: generated.fileName } : (await generateArticleImage(stream.articleId, { promptHint: prompt })) as ImageServiceResult;
      if (!result?.url) {
        throw new Error("图片服务没有返回图片地址。");
      }
      if (
        !replaceOrInsertPlanImageInSource(draftImage, result.url, result.name || "正文配图", prompt, {
          forcePosition: true,
          widthPercent: planImageWidthOption(draftImage.widthPercent, draftImage.width_percent),
        })
      ) {
        throw new Error("图片已生成，但没有找到可替换或插入的位置。");
      }
      updatePlanImageMetadata(draftImage.imageId || draftImage.image_id, draftImage);
      await saveStreamDraft({ silent: true, syncRoute: false });
      planImageRegenerateOpen.value = false;
      clearPlanImageReplacementFile();
      notify.success("正文插图已重新生成");
    } catch (error) {
      notify.error(errorMessage(error) || "重新生成正文插图失败");
    } finally {
      planImageRegenerateLoading.value = false;
      if (!planImageRegenerateOpen.value) {
        planImageRegenerateTarget.value = null;
      }
    }
  }

  function choosePlanImageReplacementFile() {
    if (planImageRegenerateLoading.value || planImageUploadLoading.value) return;
    planImageFileInput.value?.click?.();
  }

  function selectPlanImageReplacementFile(event: Event) {
    const target = event?.target as HTMLInputElement | null;
    const file = target?.files?.[0];
    if (target) target.value = "";
    if (!file || !planImageRegenerateTarget.value) return;
    clearPlanImageReplacementFile();
    planImageEditMode.value = "upload";
    planImageReplacementFile.value = file;
    planImageReplacementName.value = file.name || "本地图片";
    planImageReplacementPreviewUrl.value = URL.createObjectURL(file);
  }

  async function uploadPlanImageReplacement() {
    if (host && (host.readOnly.value || host.saving.value)) return;
    const file = planImageReplacementFile.value;
    if (!file || !planImageRegenerateTarget.value) {
      notify.warning("请先选择一张图片。");
      return;
    }
    const draftImage = currentPlanImageDraft();
    planImageUploadLoading.value = true;
    const formData = new FormData();
    formData.append("image", file, inferPreviewImageFileName(file));
    try {
      await ensurePlanImageArticleReady("上传替换配图");
      const uploaded = host ? await host.uploadImage(file) : null;
      if (host && !uploaded) { planImageRegenerateOpen.value = false; return; }
      const result = uploaded ? { url: uploaded.url, name: uploaded.fileName } : (await uploadArticleImage(stream.articleId, formData)) as ImageServiceResult;
      if (!result?.url) {
        throw new Error("上传接口没有返回图片地址。");
      }
      if (
        !replaceOrInsertPlanImageInSource(
          draftImage,
          result.url,
          result.name || file.name || "正文配图",
          draftImage.prompt,
          {
            forcePosition: true,
            widthPercent: planImageWidthOption(draftImage.widthPercent, draftImage.width_percent),
          }
        )
      ) {
        throw new Error("图片已上传，但没有找到可替换或插入的位置。");
      }
      updatePlanImageMetadata(draftImage.imageId || draftImage.image_id, draftImage);
      await saveStreamDraft({ silent: true, syncRoute: false });
      planImageRegenerateOpen.value = false;
      clearPlanImageReplacementFile();
      notify.success("正文插图已替换");
    } catch (error) {
      notify.error(errorMessage(error) || "上传替换正文插图失败");
    } finally {
      planImageUploadLoading.value = false;
      if (!planImageRegenerateOpen.value) {
        planImageRegenerateTarget.value = null;
      }
    }
  }

  function applyPlanImageSizeAdjustment() {
    if (host?.readOnly.value) return;
    const image = planImageRegenerateTarget.value;
    if (!image) return;
    const imageId = String(image.imageId || image.image_id || image.id || "").trim();
    const draftImage = currentPlanImageDraft();
    const previewTop = Number(getPreviewScrollElement()?.scrollTop || 0);
    const pageTop = Number(window.scrollY || document.documentElement?.scrollTop || 0);
    queuePreviewScrollRestore(previewTop, pageTop);
    let changed = false;
    if (stream.contentFormat === "html" && imageId) {
      const nextHtml = htmlSourceWithImageWidthById(
        stream.markdown,
        imageId,
        draftImage.widthPercent || draftImage.width_percent
      );
      if (nextHtml.trim() && nextHtml !== stream.markdown) {
        rememberPreviewHistoryBaseline();
        setInlineCommitLockUntil(Date.now() + 280);
        stream.markdown = nextHtml;
        schedulePreviewRefreshAfterInlineCommit();
        changed = true;
      }
    }
    updatePlanImageMetadata(imageId, draftImage);
    planImageRegenerateOpen.value = false;
    planImageRegenerateTarget.value = null;
    nextTick(() => {
      applyPendingPreviewScrollRestore();
      window.requestAnimationFrame(() => applyPendingPreviewScrollRestore());
      window.setTimeout(() => applyPendingPreviewScrollRestore(), 260);
      window.setTimeout(() => applyPendingPreviewScrollRestore(), 900);
      window.setTimeout(() => applyPendingPreviewScrollRestore(), 1600);
    });
    notify.success(changed ? "图片大小已调整" : "图片大小设置已更新");
  }

  function submitPlanImageEdit() {
    if (host?.readOnly.value) return;
    if (planImageEditMode.value === "size") {
      applyPlanImageSizeAdjustment();
      return;
    }
    if (planImageEditMode.value === "upload") {
      uploadPlanImageReplacement();
      return;
    }
    regeneratePlanImage();
  }

  watch(planImageRegenerateOpen, (open) => {
    if (!open) {
      clearPlanImageReplacementFile();
    }
  });

  return {
    choosePlanImageReplacementFile,
    clearPlanImageReplacementFile,
    currentPlanImageDraft,
    openPlanImageRegenerateDialog,
    selectPlanImageReplacementFile,
    submitPlanImageEdit,
    switchPlanImageEditMode,
  };
}
