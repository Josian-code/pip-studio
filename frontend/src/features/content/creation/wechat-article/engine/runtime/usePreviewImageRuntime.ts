import { useWriterWorkbenchHost } from "./writerWorkbenchHost";
import { type Ref } from "vue";

import { generateArticleImage, uploadArticleImage } from "@/features/content/editor";

import { isDomElement } from "../../lib/dom";
import { replaceHtmlSourceBlockAtIndex } from "../../lib/htmlSourceBlocks";
import { serializePreviewEditedNode } from "../../lib/previewEditedNode";
import {
  applyPreviewImageWidthToElement,
  findInlineImageSourceNode,
  htmlSourceWithImageWidthAtIndex,
  insertPlanImageAtPlannedPosition,
  removeInlineImageSourceById,
  replaceInlineImageSourceById,
  stripImageBlockMetadata,
} from "../../lib/previewImageSourceEditing";
import {
  clampPreviewImageWidthPercent,
  positionPreviewImageResizeControls,
  previewImageWidthPercentFromElement,
} from "../../lib/previewImageSizing";
import {
  cleanImageCaptionText,
  generatedInlineImageSourceHtml,
  imageCaptionFromPrompt,
  imageCaptionFromSourceNode,
  imagePlaceholderCaptionText,
  inferPreviewImageFileName,
  normalizePlanImagePromptForAttr,
  planImageCaption,
  planImagePromptText,
  previewLargeImageInfo,
  replacePreviewImagePlaceholderInHtml,
} from "../../lib/previewImages";
import {
  getPreviewInlineRange,
  isCaretAtImageCaptionStart,
  placeCaretAtFirstTextStart,
} from "../../lib/previewSelectionRange";
import type { PlanImageLike } from "../../types/planImageTypes";

type ArticleId = string | number | null | undefined;

type PreviewStreamState = {
  articleId?: ArticleId | undefined;
  articleTitle?: string | undefined;
  contentFormat?: string | undefined;
  markdown: string;
};

type NotifyApi = {
  error?: ((message: string) => void) | undefined;
  success?: ((message: string) => void) | undefined;
  warning?: ((message: string) => void) | undefined;
};

type PreviewImageDialogState = {
  previewImageAlt: Ref<string>;
  previewImageFileInput: Ref<HTMLInputElement | null>;
  previewImageLoading: Ref<boolean>;
  previewImageOpen: Ref<boolean>;
  previewImagePreviewName: Ref<string>;
  previewImagePreviewUrl: Ref<string>;
  previewImagePrompt: Ref<string>;
  previewImageUploading: Ref<boolean>;
};

type PreviewLargeImageState = {
  previewLargeImageAlt?: Ref<string> | undefined;
  previewLargeImageOpen?: Ref<boolean> | undefined;
  previewLargeImageSrc?: Ref<string> | undefined;
};

type PartialPreviewImageDialogState = Partial<
  Pick<
    PreviewImageDialogState,
    "previewImageAlt" | "previewImageOpen" | "previewImagePreviewName" | "previewImagePreviewUrl" | "previewImagePrompt"
  >
> &
  PreviewLargeImageState;

type InlinePreviewState = {
  originalHtml?: string | undefined;
  originalOuterHtml?: string | undefined;
};

type PendingImagePlaceholderTarget = {
  sourceIndex: number;
};

type PreviewInsertTargetState = {
  capturePendingInlineInsertSnapshot?: (() => void) | undefined;
  clearAllPendingInsertState?: (() => void) | undefined;
  clearPendingImagePlaceholderTarget?: (() => void) | undefined;
  clearPendingInlineInsertSnapshot?: (() => void) | undefined;
  clearPendingInsertTargetIndex?: (() => void) | undefined;
  clearPendingInsertTargetState?: (() => void) | undefined;
  getPendingImagePlaceholderTarget?: (() => PendingImagePlaceholderTarget | null) | undefined;
  getPendingInlineInsertSnapshot?: (() => unknown) | undefined;
  setPendingImagePlaceholderTarget?: ((target: PendingImagePlaceholderTarget) => void) | undefined;
  setPendingInsertTargetIndex?: ((index: unknown) => void) | undefined;
};

type ScheduleRefreshOptions = {
  delayMs?: number | undefined;
};

type PreviewImageActionResult = {
  name?: unknown | undefined;
  url?: unknown | undefined;
};

export type PreviewImageActionsOptions = {
  getTargetIndex?: (() => unknown) | undefined;
  insertPreviewImageByUrl: (url: unknown, alt: unknown, successText?: string) => boolean;
  notify: {
    error: (message: string) => void;
    success: (message: string) => void;
    warning: (message: string) => void;
  };
  state: PreviewImageDialogState;
  stream: PreviewStreamState;
};

export type PreviewImageInsertionActionsOptions = {
  clearInlinePreviewEditing?: (() => void) | undefined;
  clearPreviewImageResizeControls?: (() => void) | undefined;
  clearTransientRedoHtml?: (() => void) | undefined;
  commitInlinePreviewEdit?: (() => boolean) | undefined;
  getInlineEditNode?: (() => Element | null) | undefined;
  getPreviewNodeIndex?: ((node: Element) => unknown) | undefined;
  imageState?: PartialPreviewImageDialogState | undefined;
  inlineState?: InlinePreviewState | undefined;
  insertPreviewHtmlAtTargetIndex?: ((html: string, targetIndex: unknown, successText?: string) => boolean) | undefined;
  insertTargetState?: PreviewInsertTargetState | undefined;
  lockInlineCommit?: (() => void) | undefined;
  notify?: NotifyApi | undefined;
  rememberPreviewHistoryBaseline?: (() => void) | undefined;
  rememberPreviewInlineSelection?: ((node: Element | null) => unknown) | undefined;
  rememberPreviewInsertTargetIndex?: (() => void) | undefined;
  resolvePreviewInsertTargetIndex?: (() => unknown) | undefined;
  restorePreviewToolbarSelection?: ((node: Element) => void) | undefined;
  schedulePreviewRefreshAfterInlineCommit?: (() => void) | undefined;
  setActivePreviewBlock?: (sourceIndex: number, state: { nodeKey: string; pointerActive: boolean }) => void | undefined;
  stream: PreviewStreamState;
};

type PreviewImageResizeCommitOptions = {
  captureHistory?: boolean | undefined;
  refresh?: boolean | undefined;
};

type PreviewImageResizeSetOptions = {
  commit?: boolean | undefined;
  refresh?: boolean | undefined;
};

export type PreviewImageResizeActionsOptions = {
  getPreviewNodeIndex: (node: Element) => unknown;
  rememberPreviewHistoryBaseline: () => void;
  schedulePreviewRefresh: (options?: ScheduleRefreshOptions) => void;
  setInlineCommitLockUntil: (value: number) => void;
  stream: PreviewStreamState;
};

type ReplacePlanImageOptions = {
  forcePosition?: boolean | undefined;
  widthPercent?: unknown | undefined;
};

export type PreviewGeneratedImageSourceActionsOptions = {
  clearInlinePreviewEditing?: (() => void) | undefined;
  lockInlineCommit?: (() => void) | undefined;
  rememberPreviewHistoryBaseline?: (() => void) | undefined;
  schedulePreviewRefreshAfterInlineCommit?: (() => void) | undefined;
  stream: PreviewStreamState;
};

export type PreviewInlineImageCaptionActionsOptions = {
  clearPreviewImageResizeControls?: (() => void) | undefined;
  clearSelectedImageOnlyIndex?: (() => void) | undefined;
  clearTransientRedoHtml?: (() => void) | undefined;
  inlineState?: InlinePreviewState | undefined;
  notify?: NotifyApi | undefined;
  rememberPreviewHistoryBaseline?: (() => void) | undefined;
  rememberPreviewInlineSelection?: ((node: Element) => unknown) | undefined;
  stream: PreviewStreamState;
};

function errorMessage(error: unknown, fallback: string): string {
  const message = error && typeof error === "object" ? (error as { message?: unknown }).message : "";
  return String(message || fallback);
}

function inputElementFromEvent(event: unknown): HTMLInputElement | null {
  const target = event && typeof event === "object" ? (event as { target?: unknown }).target : null;
  return target instanceof HTMLInputElement ? target : null;
}

function imageWidthButtonFromEvent(event: Event): Element | null {
  const target = event.target;
  return isDomElement(target) ? target.closest("[data-image-width]") : null;
}

export function usePreviewImageActions(options: PreviewImageActionsOptions = {} as PreviewImageActionsOptions) {
  const host = useWriterWorkbenchHost();
  const { stream, state, insertPreviewImageByUrl, notify } = options;

  const {
    previewImageFileInput,
    previewImageOpen,
    previewImageAlt,
    previewImagePrompt,
    previewImagePreviewUrl,
    previewImagePreviewName,
    previewImageLoading,
    previewImageUploading,
  } = state;

  function chooseLocalPreviewImage() {
    previewImageFileInput.value?.click?.();
  }

  async function uploadLocalPreviewImage(event: unknown) {
    if (host && (host.readOnly.value || host.saving.value)) return;
    const input = inputElementFromEvent(event);
    const file = input?.files?.[0];
    if (input) input.value = "";
    if (!file) return;
    if (!stream.articleId) {
      notify.warning("请先保存为草稿，再插入本地图片。");
      return;
    }
    previewImageUploading.value = true;
    const formData = new FormData();
    formData.append("image", file, inferPreviewImageFileName(file));
    try {
      const uploaded = host ? await host.uploadImage(file) : null;
      if (host && !uploaded) { previewImageOpen.value = false; return; }
      const result = uploaded ? { url: uploaded.url, name: uploaded.fileName } : (await uploadArticleImage(stream.articleId, formData)) as PreviewImageActionResult;
      const inserted = insertPreviewImageByUrl(result.url, cleanImageCaptionText(previewImageAlt.value) || result.name || "配图");
      if (inserted) {
        previewImageOpen.value = false;
      }
    } catch (error) {
      notify.error(errorMessage(error, "图片上传失败"));
    } finally {
      previewImageUploading.value = false;
    }
  }

  async function generatePreviewAiImage() {
    if (host && (host.readOnly.value || host.saving.value)) return;
    if (!stream.articleId) {
      notify.warning("请先保存为草稿，再生成正文配图。");
      return;
    }
    const prompt = previewImagePrompt.value.trim();
    if (!prompt) {
      notify.warning("先输入图片生成要求。");
      return;
    }
    previewImageLoading.value = true;
    try {
      const targetIndex = Number(options.getTargetIndex?.());
      const generated = host ? await host.generateImage({ prompt, alt: previewImageAlt.value, purpose: "insert",
        ...(Number.isFinite(targetIndex) ? { blockIndex: targetIndex } : {}),
      }) : null;
      if (host && !generated) { previewImageOpen.value = false; return; }
      const result = generated ? { url: generated.url, name: generated.fileName } : (await generateArticleImage(stream.articleId, { promptHint: prompt })) as PreviewImageActionResult;
      previewImagePreviewUrl.value = String(result.url || "");
      previewImagePreviewName.value = String(result.name || "AI 配图");
      notify.success("AI 图片已生成，确认后再插入正文");
    } catch (error) {
      notify.error(errorMessage(error, "AI 图片生成失败"));
    } finally {
      previewImageLoading.value = false;
    }
  }

  function insertGeneratedPreviewImage() {
    if (!previewImagePreviewUrl.value) {
      notify.warning("先生成一张 AI 图片预览。");
      return false;
    }
    const inserted = insertPreviewImageByUrl(
      previewImagePreviewUrl.value,
      previewImagePreviewName.value || previewImageAlt.value || "AI 配图"
    );
    if (inserted) {
      previewImageOpen.value = false;
    }
    return inserted;
  }

  return {
    chooseLocalPreviewImage,
    generatePreviewAiImage,
    insertGeneratedPreviewImage,
    uploadLocalPreviewImage,
  };
}

export function usePreviewImageInsertionActions(
  options: PreviewImageInsertionActionsOptions = {} as PreviewImageInsertionActionsOptions
) {
  const stream = options.stream;
  const imageState = options.imageState || {};
  const insertTargetState = options.insertTargetState;
  const notify = options.notify;

  const getInlineEditNode = options.getInlineEditNode || (() => null);
  const getPreviewNodeIndex = options.getPreviewNodeIndex || (() => null);
  const resolvePreviewInsertTargetIndex = options.resolvePreviewInsertTargetIndex || (() => null);
  const insertPreviewHtmlAtTargetIndex = options.insertPreviewHtmlAtTargetIndex || (() => false);
  const rememberPreviewInlineSelection = options.rememberPreviewInlineSelection || (() => false);
  const restorePreviewToolbarSelection = options.restorePreviewToolbarSelection || (() => {});
  const commitInlinePreviewEdit = options.commitInlinePreviewEdit || (() => false);
  const clearInlinePreviewEditing = options.clearInlinePreviewEditing || (() => {});
  const rememberPreviewHistoryBaseline = options.rememberPreviewHistoryBaseline || (() => {});
  const schedulePreviewRefreshAfterInlineCommit = options.schedulePreviewRefreshAfterInlineCommit || (() => {});
  const lockInlineCommit = options.lockInlineCommit || (() => {});
  const setActivePreviewBlock = options.setActivePreviewBlock || (() => {});
  const clearPreviewImageResizeControls = options.clearPreviewImageResizeControls || (() => {});

  function manualPreviewImageSourceHtml(url: unknown, alt: unknown) {
    const caption = cleanImageCaptionText(alt) || "正文配图";
    const imageId = `manual_${Date.now()}`;
    return generatedInlineImageSourceHtml(url, caption, imageId, "", caption, 100);
  }

  function insertPreviewImageModuleAtTargetIndex(
    url: unknown,
    alt: unknown,
    targetIndex: unknown,
    successText = "图片已插入"
  ) {
    const inserted = insertPreviewHtmlAtTargetIndex(manualPreviewImageSourceHtml(url, alt), targetIndex, successText);
    if (inserted) {
      insertTargetState?.clearPendingInsertTargetState?.();
    }
    return inserted;
  }

  function resetImageDialogFields(alt = "配图") {
    if (imageState.previewImageAlt) imageState.previewImageAlt.value = alt;
    if (imageState.previewImagePrompt) imageState.previewImagePrompt.value = "";
    if (imageState.previewImagePreviewUrl) imageState.previewImagePreviewUrl.value = "";
    if (imageState.previewImagePreviewName) imageState.previewImagePreviewName.value = "";
    if (imageState.previewImageOpen) imageState.previewImageOpen.value = true;
  }

  function openPreviewImageDialog() {
    insertTargetState?.clearPendingImagePlaceholderTarget?.();
    rememberPreviewInlineSelection(getInlineEditNode());
    insertTargetState?.capturePendingInlineInsertSnapshot?.();
    options.rememberPreviewInsertTargetIndex?.();
    resetImageDialogFields("配图");
    return true;
  }

  function openPreviewImagePlaceholderDialog(block: unknown) {
    if (!isDomElement(block)) return false;
    const sourceIndex = getPreviewNodeIndex(block);
    if (!Number.isFinite(Number(sourceIndex))) return false;
    if (isDomElement(getInlineEditNode())) {
      commitInlinePreviewEdit();
    } else {
      clearInlinePreviewEditing();
    }
    insertTargetState?.setPendingImagePlaceholderTarget?.({ sourceIndex: Number(sourceIndex) });
    insertTargetState?.clearPendingInlineInsertSnapshot?.();
    insertTargetState?.setPendingInsertTargetIndex?.(sourceIndex);
    setActivePreviewBlock(Number(sourceIndex), { nodeKey: "", pointerActive: true });
    resetImageDialogFields(imagePlaceholderCaptionText(block));
    return true;
  }

  function replacePreviewImagePlaceholderAtPendingTarget(url: unknown, alt: unknown, successText = "图片已插入") {
    const targetInfo = insertTargetState?.getPendingImagePlaceholderTarget?.();
    if (!targetInfo || stream.contentFormat !== "html") return false;
    const result = replacePreviewImagePlaceholderInHtml(stream.markdown, targetInfo.sourceIndex, url, alt);
    if (!result.replaced || !result.html || result.html === stream.markdown) return false;
    rememberPreviewHistoryBaseline();
    stream.markdown = result.html;
    insertTargetState?.clearAllPendingInsertState?.();
    lockInlineCommit();
    clearInlinePreviewEditing();
    schedulePreviewRefreshAfterInlineCommit();
    notify?.success?.(successText);
    return true;
  }

  function openPreviewLargeImageDialog(image: unknown) {
    const info = previewLargeImageInfo(image);
    if (!info) return false;
    clearPreviewImageResizeControls();
    if (imageState.previewLargeImageSrc) imageState.previewLargeImageSrc.value = info.src;
    if (imageState.previewLargeImageAlt) imageState.previewLargeImageAlt.value = info.alt;
    if (imageState.previewLargeImageOpen) imageState.previewLargeImageOpen.value = true;
    return true;
  }

  function insertPreviewImageAtPendingInlineSnapshot(url: unknown, alt: unknown, successText = "图片已插入") {
    const snapshot = insertTargetState?.getPendingInlineInsertSnapshot?.();
    if (!snapshot || stream.contentFormat !== "html") return false;
    if (isDomElement(getInlineEditNode())) {
      commitInlinePreviewEdit();
    }
    const targetIndex =
      snapshot && typeof snapshot === "object" ? (snapshot as { sourceIndex?: unknown }).sourceIndex : null;
    return insertPreviewImageModuleAtTargetIndex(url, alt, targetIndex, successText);
  }

  function insertPreviewImageAtInlineCaret(url: unknown, alt: unknown, successText = "图片已插入") {
    const node = getInlineEditNode();
    if (!isDomElement(node) || stream.contentFormat !== "html") return false;
    if (String(node.getAttribute("data-preview-source-role") || "").trim() === "title") return false;
    const sourceIndex = Number(node.getAttribute("data-preview-source-index"));
    if (!Number.isFinite(sourceIndex)) return false;

    restorePreviewToolbarSelection(node);
    const range = getPreviewInlineRange(node);
    if (!range) return false;
    commitInlinePreviewEdit();
    return insertPreviewImageModuleAtTargetIndex(url, alt, sourceIndex, successText);
  }

  function insertPreviewImageByUrl(url: unknown, alt: unknown, successText = "图片已插入") {
    if (replacePreviewImagePlaceholderAtPendingTarget(url, alt, successText)) {
      return true;
    }
    if (insertPreviewImageAtPendingInlineSnapshot(url, alt, successText)) {
      return true;
    }
    if (insertPreviewImageAtInlineCaret(url, alt, successText)) {
      return true;
    }
    return insertPreviewImageModuleAtTargetIndex(url, alt, resolvePreviewInsertTargetIndex(), successText);
  }

  return {
    insertPreviewImageAtInlineCaret,
    insertPreviewImageAtPendingInlineSnapshot,
    insertPreviewImageByUrl,
    openPreviewImageDialog,
    openPreviewImagePlaceholderDialog,
    openPreviewLargeImageDialog,
    replacePreviewImagePlaceholderAtPendingTarget,
  };
}

export function usePreviewImageResizeActions(
  options: PreviewImageResizeActionsOptions = {} as PreviewImageResizeActionsOptions
) {
  const {
    stream,
    getPreviewNodeIndex,
    rememberPreviewHistoryBaseline,
    setInlineCommitLockUntil,
    schedulePreviewRefresh,
  } = options;

  let previewImageResizeCleanup: (() => void) | null = null;

  function commitPreviewImageWidthAtIndex(
    sourceIndex: unknown,
    widthPercent: unknown,
    commitOptions: PreviewImageResizeCommitOptions = {}
  ) {
    if (stream.contentFormat !== "html" || !Number.isFinite(Number(sourceIndex))) return false;
    const nextHtml = htmlSourceWithImageWidthAtIndex(stream.markdown, Number(sourceIndex), widthPercent);
    if (!nextHtml.trim() || nextHtml === stream.markdown) return false;
    if (commitOptions.captureHistory) {
      rememberPreviewHistoryBaseline();
    }
    setInlineCommitLockUntil(Date.now() + 280);
    stream.markdown = nextHtml;
    if (commitOptions.refresh) {
      schedulePreviewRefresh({ delayMs: 180 });
    }
    return true;
  }

  function clearPreviewImageResizeControls() {
    if (previewImageResizeCleanup) {
      previewImageResizeCleanup();
    }
    previewImageResizeCleanup = null;
  }

  function openPreviewImageResizeControls(doc: Document | null | undefined, block: unknown) {
    if (!doc?.body || !isDomElement(block)) return false;
    const sourceIndex = getPreviewNodeIndex(block);
    const image = block.querySelector?.("img");
    if (!isDomElement(image) || !Number.isFinite(Number(sourceIndex))) return false;

    clearPreviewImageResizeControls();
    const panel = doc.createElement("div");
    panel.className = "pip-preview-image-resize-popover";
    panel.setAttribute("contenteditable", "false");
    const currentWidth = previewImageWidthPercentFromElement(image, block);
    panel.innerHTML = `
      <button type="button" data-image-width="50">50%</button>
      <input type="range" min="20" max="100" step="5" value="${currentWidth}" aria-label="图片宽度" />
      <output>${currentWidth}%</output>
      <button type="button" data-image-width="100">100%</button>
    `;
    doc.body.appendChild(panel);

    const rangeInput = panel.querySelector<HTMLInputElement>("input[type='range']");
    const output = panel.querySelector<HTMLOutputElement>("output");
    let historyCaptured = false;
    let positionFrame: number | null | undefined = null;
    const setWidth = (rawValue: unknown, setOptions: PreviewImageResizeSetOptions = {}) => {
      const width = clampPreviewImageWidthPercent(rawValue);
      block.querySelectorAll("img").forEach((targetImage) => applyPreviewImageWidthToElement(targetImage, width));
      if (rangeInput) rangeInput.value = String(width);
      if (output) output.textContent = `${width}%`;
      positionPreviewImageResizeControls(panel, block);
      if (setOptions.commit) {
        const changed = commitPreviewImageWidthAtIndex(sourceIndex, width, {
          captureHistory: !historyCaptured,
          refresh: Boolean(setOptions.refresh),
        });
        if (changed) historyCaptured = true;
      }
    };
    const schedulePosition = () => {
      if (positionFrame) return;
      positionFrame = doc.defaultView?.requestAnimationFrame?.(() => {
        positionFrame = null;
        positionPreviewImageResizeControls(panel, block);
      });
    };
    const closeOnScroll = () => {
      clearPreviewImageResizeControls();
    };
    const stopPanelEvent = (event: Event) => {
      event.stopPropagation();
    };
    const onInput = () => setWidth(rangeInput?.value, { commit: false });
    const onChange = () => setWidth(rangeInput?.value, { commit: true, refresh: true });
    const onClick = (event: Event) => {
      const button = imageWidthButtonFromEvent(event);
      if (!button) return;
      event.preventDefault();
      setWidth(button.getAttribute("data-image-width"), { commit: true, refresh: true });
    };
    panel.addEventListener("mousedown", stopPanelEvent, true);
    panel.addEventListener("click", stopPanelEvent, true);
    panel.addEventListener("click", onClick, true);
    rangeInput?.addEventListener("input", onInput);
    rangeInput?.addEventListener("change", onChange);
    doc.addEventListener("scroll", closeOnScroll, true);
    doc.defaultView?.addEventListener("resize", schedulePosition, true);
    positionPreviewImageResizeControls(panel, block);
    previewImageResizeCleanup = () => {
      panel.removeEventListener("mousedown", stopPanelEvent, true);
      panel.removeEventListener("click", stopPanelEvent, true);
      panel.removeEventListener("click", onClick, true);
      rangeInput?.removeEventListener("input", onInput);
      rangeInput?.removeEventListener("change", onChange);
      doc.removeEventListener("scroll", closeOnScroll, true);
      doc.defaultView?.removeEventListener("resize", schedulePosition, true);
      if (positionFrame) {
        doc.defaultView?.cancelAnimationFrame?.(positionFrame);
      }
      panel.remove();
    };
    return true;
  }

  return {
    clearPreviewImageResizeControls,
    openPreviewImageResizeControls,
  };
}

export function usePreviewGeneratedImageSourceActions(
  options: PreviewGeneratedImageSourceActionsOptions = {} as PreviewGeneratedImageSourceActionsOptions
) {
  const stream = options.stream;
  const rememberPreviewHistoryBaseline = options.rememberPreviewHistoryBaseline || (() => {});
  const lockInlineCommit = options.lockInlineCommit || (() => {});
  const clearInlinePreviewEditing = options.clearInlinePreviewEditing || (() => {});
  const schedulePreviewRefreshAfterInlineCommit = options.schedulePreviewRefreshAfterInlineCommit || (() => {});

  function replaceOrInsertPlanImageInSource(
    image: PlanImageLike | null | undefined,
    imageUrl: unknown,
    imageName = "",
    promptOverride = "",
    actionOptions: ReplacePlanImageOptions = {}
  ) {
    if (stream.contentFormat !== "html") return false;
    const imageId = String(image?.imageId || image?.image_id || image?.id || "").trim() || `plan_${Date.now()}`;
    const prompt = normalizePlanImagePromptForAttr(promptOverride || planImagePromptText(image));
    const wrapper = document.createElement("div");
    wrapper.innerHTML = stream.markdown;
    const sourceCaption = imageCaptionFromSourceNode(findInlineImageSourceNode(wrapper, imageId));
    const caption = sourceCaption || planImageCaption(image);
    const alt = cleanImageCaptionText(image?.alt) || caption || cleanImageCaptionText(imageName) || "正文配图";
    const widthPercent = clampPreviewImageWidthPercent(
      actionOptions.widthPercent || image?.widthPercent || image?.width_percent || 100
    );
    const replacementHtml = generatedInlineImageSourceHtml(imageUrl, alt, imageId, prompt, caption, widthPercent);
    const baseHtml = actionOptions.forcePosition
      ? removeInlineImageSourceById(stream.markdown, imageId)
      : stream.markdown;
    const replacedHtml = actionOptions.forcePosition
      ? baseHtml
      : replaceInlineImageSourceById(baseHtml, imageId, replacementHtml);
    const nextHtml =
      replacedHtml !== baseHtml ? replacedHtml : insertPlanImageAtPlannedPosition(baseHtml, image, replacementHtml);
    if (!nextHtml.trim() || nextHtml === stream.markdown) return false;
    rememberPreviewHistoryBaseline();
    lockInlineCommit();
    stream.markdown = nextHtml;
    clearInlinePreviewEditing();
    schedulePreviewRefreshAfterInlineCommit();
    return true;
  }

  function replaceInlineImageSlotWithGeneratedImage(slot: unknown, imageUrl: unknown, imageName = "") {
    if (!isDomElement(slot) || stream.contentFormat !== "html") return false;
    const sourceIndex = Number(slot.getAttribute("data-preview-source-index"));
    if (!Number.isFinite(sourceIndex)) return false;
    const imageId = String(slot.getAttribute("data-image-id") || "").trim();
    const prompt = String(slot.getAttribute("data-image-prompt") || "").trim();
    const caption =
      cleanImageCaptionText(
        slot.getAttribute("data-image-caption") || slot.getAttribute("data-image-alt") || imageName
      ) || imageCaptionFromPrompt(prompt);
    const alt =
      cleanImageCaptionText(slot.getAttribute("data-image-alt")) ||
      caption ||
      cleanImageCaptionText(imageName) ||
      "正文配图";
    const replacementHtml = generatedInlineImageSourceHtml(imageUrl, alt, imageId, prompt, caption);
    const nextHtml = replaceHtmlSourceBlockAtIndex(stream.markdown, sourceIndex, replacementHtml);
    if (!nextHtml.trim() || nextHtml === stream.markdown) return false;
    rememberPreviewHistoryBaseline();
    lockInlineCommit();
    stream.markdown = nextHtml;
    clearInlinePreviewEditing();
    schedulePreviewRefreshAfterInlineCommit();
    return true;
  }

  return {
    replaceInlineImageSlotWithGeneratedImage,
    replaceOrInsertPlanImageInSource,
  };
}

export function usePreviewInlineImageCaptionActions(
  options: PreviewInlineImageCaptionActionsOptions = {} as PreviewInlineImageCaptionActionsOptions
) {
  const stream = options.stream;
  const inlineState = options.inlineState || {};
  const notify = options.notify;

  const rememberPreviewHistoryBaseline = options.rememberPreviewHistoryBaseline || (() => {});
  const clearPreviewImageResizeControls = options.clearPreviewImageResizeControls || (() => {});
  const clearTransientRedoHtml = options.clearTransientRedoHtml || (() => {});
  const clearSelectedImageOnlyIndex = options.clearSelectedImageOnlyIndex || (() => {});
  const rememberPreviewInlineSelection = options.rememberPreviewInlineSelection || (() => false);

  function deleteImageBeforeCaption(target: unknown) {
    if (!isDomElement(target) || !isCaretAtImageCaptionStart(target)) return false;
    const sourceIndex = Number(target.getAttribute("data-preview-source-index"));
    if (!Number.isFinite(sourceIndex) || stream.contentFormat !== "html") return false;
    target.querySelectorAll("img").forEach((image) => image.remove());
    stripImageBlockMetadata(target);
    const replacementHtml = serializePreviewEditedNode(target);
    const nextHtml = replaceHtmlSourceBlockAtIndex(stream.markdown, sourceIndex, replacementHtml);
    if (!nextHtml.trim() || nextHtml === stream.markdown) return false;
    rememberPreviewHistoryBaseline();
    clearPreviewImageResizeControls();
    stream.markdown = nextHtml;
    inlineState.originalHtml = target.innerHTML;
    inlineState.originalOuterHtml = replacementHtml;
    clearTransientRedoHtml();
    clearSelectedImageOnlyIndex();
    placeCaretAtFirstTextStart(target);
    rememberPreviewInlineSelection(target);
    notify?.success?.("图片已删除，说明文字已保留。");
    return true;
  }

  return {
    deleteImageBeforeCaption,
  };
}
