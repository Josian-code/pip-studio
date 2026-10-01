import { computed, onBeforeUnmount, onMounted, ref, unref, watch, type Ref } from "vue";
import { useRoute, useRouter } from "vue-router";
import { storeToRefs } from "pinia";

import { switchAccount as switchActiveAccount } from "@/features/account";
import {
  buildCommandIdempotencyKey,
  commandJson,
  confirmCommandForExecution,
  createCommand,
  resolveCommandContext,
} from "@/features/execution/command";
import {
  DEFAULT_STICKER_RATIO,
  STICKER_SIZE_PRESETS,
  STICKER_SOURCE_TYPE_LABELS as sourceTypeLabels,
} from "../../config";
import {
  generateStickerImage,
  getStickerPostContext,
  planStickerPost,
  regenerateStickerCopy,
  uploadStickerImage,
} from "../../api";
import { useStickerPostStore } from "../state";
import { useStickerGalleryHandoff } from "./useStickerGalleryHandoff";
import { loadStickerDraft, updateStickerDraft } from "../../lib/draftStorage";
import { imageCommandInput } from "../../lib/imageCommandInput";
import { sameStickerImageGenerationScope, type StickerImageGenerationScope } from "../../lib/imageGenerationScope";
import { createImageReplacementTracker } from "../../lib/imageReplacement";
import { buildStickerSourceReference, frozenStickerPlanId } from "../../lib/stickerCreator";
import {
  extractTagsFromText,
  mergeTags,
  normalizePlan,
  normalizeStickerRatio,
  normalizeTags,
  normalizeTitleCandidates,
  stickerSizeFromRatio,
  stickerSizeLabel,
  stripCaptionTags,
} from "../../lib/stickerPlan";
import type {
  AccountId,
  StickerDraftPayload,
  StickerEditorContext,
  StickerImage,
  StickerPlan,
  StickerRecord,
} from "../../types";

const noopRefreshSession = async () => {};
const noopNotify = {
  error: () => {},
  success: () => {},
  warning: () => {},
};

type MaybeRef<T> = T | Ref<T>;

type NotifyApi = {
  error: (message: string) => void;
  success: (message: string) => void;
  warning: (message: string) => void;
};

type ShellSessionLike = {
  accounts?: Array<{
    id?: unknown | undefined;
    name?: unknown | undefined;
  }>;
};

type StickerImageTextField = "prompt" | "title";
type StickerPlanTextField = "caption" | "textPrompt" | "title";
type StickerCopyRegenerationTarget = "caption" | "titleCandidates";

type StickerEditorRuntimeOptions = {
  notify?: NotifyApi | undefined;
  refreshShellSession?: (() => Promise<unknown> | unknown) | undefined;
  shellSession?: MaybeRef<ShellSessionLike | null> | undefined;
};

function asStickerPlan(value: unknown): StickerPlan | null {
  return value && typeof value === "object" ? (value as StickerPlan) : null;
}

function errorMessage(error: unknown, fallback: string): string {
  const message = error && typeof error === "object" ? (error as { message?: unknown }).message : "";
  return String(message || fallback);
}

function redirectTo(error: unknown): string {
  const value = error && typeof error === "object" ? (error as { redirectTo?: unknown }).redirectTo : "";
  return String(value || "");
}

function normalizePlanRecord(rawPlan: unknown, context: unknown): StickerPlan {
  const normalized = normalizePlan(rawPlan, context);
  const planRecord = asStickerPlan(normalized);
  return planRecord ? planRecord : ({ images: [] } as StickerPlan);
}

function greatestCommonDivisor(left: unknown, right: unknown): number {
  let a = Math.abs(Number(left) || 0);
  let b = Math.abs(Number(right) || 0);
  while (b) {
    const next = a % b;
    a = b;
    b = next;
  }
  return a || 1;
}

function stickerRatioDisplay(value: unknown): string {
  const normalizedRatio = normalizeStickerRatio(value || DEFAULT_STICKER_RATIO);
  const preset = STICKER_SIZE_PRESETS.find((item) => item.value === normalizedRatio);
  if (preset?.label) {
    const match = preset.label.match(/^\s*([0-9]+:[0-9]+)/);
    if (match?.[1]) return match[1];
  }
  const { width, height } = stickerSizeFromRatio(normalizedRatio);
  const divisor = greatestCommonDivisor(width, height);
  return `${Math.round(width / divisor)}:${Math.round(height / divisor)}`;
}

function stickerSizeDisplay(value: unknown): string {
  const normalizedRatio = normalizeStickerRatio(value || DEFAULT_STICKER_RATIO);
  const { width, height } = stickerSizeFromRatio(normalizedRatio);
  return `${stickerRatioDisplay(normalizedRatio)} · ${width}×${height}`;
}

function captionWordsDisplay(payload: StickerDraftPayload = {}, currentCaption: unknown = ""): string {
  const targetWords = Number(payload?.captionWords || 0);
  const captionLength = String(currentCaption || "").replace(/\s+/g, "").length;
  const planned = targetWords > 0 ? `规划 ${targetWords} 字` : "规划未设置";
  const actual = captionLength ? `当前 ${captionLength} 字` : "当前 0 字";
  return `${planned} · ${actual}`;
}

export function useStickerPostEditorRuntime(options: StickerEditorRuntimeOptions = {}) {
  const route = useRoute();
  const router = useRouter();
  const refreshShellSession = options.refreshShellSession || noopRefreshSession;
  const shellSession = options.shellSession || null;
  const notify = options.notify || noopNotify;
  const galleryHandoff = useStickerGalleryHandoff(shellSession);

  const stickerPostStore = useStickerPostStore();
  stickerPostStore.resetEditorState();
  const {
    editorAccountSwitching: accountSwitching,
    editorAutoGenerateStarted: autoGenerateStarted,
    editorCaptionStreaming: captionStreaming,
    editorContext: context,
    editorCopyRegenerating: copyRegenerating,
    editorDraftPayload: draftPayload,
    editorEditableTags: editableTags,
    editorGeneratingAll: generatingAll,
    editorImageGenerationStopped: imageGenerationStopped,
    editorLoading: loading,
    editorMissingDraft: missingDraft,
    editorPlan: plan,
    editorPlanning: planning,
    editorPublishing: publishing,
    editorSelectedAccountId: selectedAccountId,
    editorSelectedImageId: selectedImageId,
  } = storeToRefs(stickerPostStore);
  const replaceInput = ref<HTMLInputElement | null>(null);
  const imagePreviewOpen = ref(false);
  const imagePreviewTarget = ref<StickerImage | null>(null);
  const activeImageControllers = new Map<string, AbortController>();
  const activeImageTokens = new WeakMap<StickerImage, object>();
  const imageReplacements = createImageReplacementTracker();
  let activePlanController: AbortController | null = null;
  let captionStreamTimer: number | null = null;
  let captionStreamSeq = 0;
  let imageGenerationRunSeq = 0;

  const draftId = computed(() => String(route.query["contentItemId"] || route.params["draftId"] || ""));

  const accountOptions = computed(() => {
    const sessionValue = shellSession ? unref(shellSession) : null;
    const rows = Array.isArray(sessionValue?.accounts) ? sessionValue.accounts : [];
    if (rows.length) {
      return rows.map((item) => ({
        label: String(item.name || "未命名账号"),
        value: item.id as string | number,
      }));
    }
    return context.value.account?.id
      ? [
          {
            label: String(context.value.account.name || "当前账号"),
            value: context.value.account.id as string | number,
          },
        ]
      : [];
  });

  const selectedImage = computed(() => {
    const images = plan.value?.images || [];
    return images.find((item) => item.id === selectedImageId.value) || images[0] || null;
  });

  const selectedImageIndex = computed(() => {
    const images = plan.value?.images || [];
    const index = images.findIndex((item) => item.id === selectedImage.value?.id);
    return index >= 0 ? index : 0;
  });

  const canPublish = computed(() => {
    const images = plan.value?.images || [];
    return Boolean(plan.value?.title && !planning.value && !copyRegenerating.value && !captionStreaming.value
      && images.length && images.every((item) => item.url && !item.generating));
  });

  const sourceTypeLabel = computed(
    () =>
      (sourceTypeLabels as Record<string, string>)[String(plan.value?.sourceType || draftPayload.value?.sourceType)] ||
      "公众号贴图"
  );

  const generatedImageCount = computed(() => (plan.value?.images || []).filter((item) => item.url).length);

  const totalImageCount = computed(() => {
    const plannedCount = (plan.value?.images || []).length;
    return plannedCount || Number(draftPayload.value?.imageCount || 0);
  });
  const missingImageCount = computed(() => (plan.value?.images || []).filter((item) => !item.url).length);
  const imageGenerationActive = computed(
    () => generatingAll.value || (plan.value?.images || []).some((item) => item.generating)
  );
  const imageGenerationContinueVisible = computed(
    () => imageGenerationStopped.value && !planning.value && !imageGenerationActive.value && missingImageCount.value > 0
  );

  const generationInfoItems = computed(() => [
    { label: "创作入口", value: sourceTypeLabel.value },
    {
      label: "图片尺寸",
      value: stickerSizeDisplay(draftPayload.value?.ratio || plan.value?.ratio || DEFAULT_STICKER_RATIO),
    },
    {
      label: "图片进度",
      value: planning.value ? "规划中" : `${generatedImageCount.value}/${Math.max(totalImageCount.value, 0)} 张`,
    },
    { label: "配文字数", value: captionWordsDisplay(draftPayload.value, plan.value?.caption) },
  ]);

  const titleCandidateOptions = computed(() =>
    normalizeTitleCandidates(plan.value?.titleCandidates, plan.value?.title).map((item) => ({
      label: item,
      value: item,
      title: "",
    }))
  );

  const tagList = computed(() => normalizeTags(editableTags.value));
  const tagText = computed(() => tagList.value.join(" "));

  function normalizeEditableTags() {
    editableTags.value = tagText.value;
  }

  function updatePlanTextField(field: StickerPlanTextField, value: unknown) {
    if (!plan.value) return;
    plan.value[field] = String(value ?? "");
  }

  function updateSelectedImageTextField(field: StickerImageTextField, value: unknown) {
    if (!selectedImage.value) return;
    selectedImage.value[field] = String(value ?? "");
  }

  function normalizeCaptionAndTags() {
    if (!plan.value) return;
    const captionTags = extractTagsFromText(plan.value.caption);
    const cleanCaption = stripCaptionTags(plan.value.caption);
    if (cleanCaption !== plan.value.caption) {
      plan.value.caption = cleanCaption;
    }
    editableTags.value = mergeTags(editableTags.value, captionTags);
  }

  function selectImage(item: StickerImage | null | undefined) {
    selectedImageId.value = item?.id || "";
  }

  function selectImageByOffset(offset: number) {
    const images = plan.value?.images || [];
    if (!images.length) return;
    const currentIndex = Math.max(
      0,
      images.findIndex((item) => item.id === selectedImage.value?.id)
    );
    const nextIndex = (currentIndex + offset + images.length) % images.length;
    selectImage(images[nextIndex]);
  }

  function isTypingTarget(target: EventTarget | null) {
    const element = target instanceof HTMLElement ? target : null;
    if (!element) return false;
    const tagName = element.tagName.toLowerCase();
    return tagName === "input" || tagName === "textarea" || tagName === "select" || element.isContentEditable;
  }

  function handleEditorKeydown(event: KeyboardEvent) {
    if (isTypingTarget(event.target)) return;
    if (event.key === "ArrowLeft") {
      event.preventDefault();
      selectImageByOffset(-1);
    } else if (event.key === "ArrowRight") {
      event.preventDefault();
      selectImageByOffset(1);
    }
  }

  function openImagePreview(item: StickerImage | null | undefined) {
    if (!item?.url) return;
    imagePreviewTarget.value = item;
    imagePreviewOpen.value = true;
  }

  function handleCaptionBlur() {
    normalizeCaptionAndTags();
  }

  async function loadContext() {
    const identity = galleryHandoff.identity.value;
    const data = await getStickerPostContext();
    context.value = { account: data.account || null };
    selectedAccountId.value = data.account?.id ? (data.account.id as string | number) : null;
    await refreshShellSession();
    galleryHandoff.capture(identity);
  }

  function loadDraft() {
    const draft = loadStickerDraft(draftId.value);
    if (!draft?.plan) {
      missingDraft.value = true;
      return;
    }
    const payloadRatio = normalizeStickerRatio(draft.payload?.ratio || draft.plan?.ratio || DEFAULT_STICKER_RATIO);
    draftPayload.value = {
      ...(draft.payload || {}),
      ratio: payloadRatio,
      imageWidth: stickerSizeFromRatio(payloadRatio).width,
      imageHeight: stickerSizeFromRatio(payloadRatio).height,
      sizeLabel: stickerSizeLabel(payloadRatio),
    };
    plan.value = normalizePlanRecord(draft.plan, {
      fallbackRatio: draftPayload.value?.ratio,
      sourceType: draftPayload.value?.sourceType,
    });
    selectedImageId.value = plan.value.images[0]?.id || "";
    editableTags.value = mergeTags(plan.value.tags || [], extractTagsFromText(plan.value.caption));
    plan.value.caption = stripCaptionTags(plan.value.caption);
    if (draftPayload.value?.pendingPlan) {
      createPendingPlan();
    } else {
      maybeAutoGenerateImages();
    }
  }

  async function switchAccount(accountId: AccountId) {
    if (!accountId || Number(accountId) === Number(context.value.account?.id || 0)) return;
    accountSwitching.value = true;
    try {
      await switchActiveAccount(accountId);
      await refreshShellSession();
      await loadContext();
      notify.success("已切换当前账号");
    } catch (error) {
      notify.error(errorMessage(error, "切换账号失败"));
    } finally {
      accountSwitching.value = false;
    }
  }

  function persistDraft() {
    if (!plan.value || missingDraft.value || captionStreaming.value) return;
    updateStickerDraft(draftId.value, {
      payload: draftPayload.value,
      plan: {
        ...plan.value,
        tags: tagList.value,
      },
    });
  }

  function saveDraft() {
    if (!plan.value || missingDraft.value) return;
    if (!captionStreaming.value) {
      normalizeCaptionAndTags();
      normalizeEditableTags();
    }
    updateStickerDraft(draftId.value, {
      payload: draftPayload.value,
      plan: {
        ...plan.value,
        tags: tagList.value,
      },
    });
    notify.success("草稿已保存");
  }

  function clearCaptionStream() {
    captionStreamSeq += 1;
    if (captionStreamTimer) {
      window.clearTimeout(captionStreamTimer);
      captionStreamTimer = null;
    }
    captionStreaming.value = false;
  }

  function streamCaptionText(value: unknown) {
    if (!plan.value) return;
    const text = stripCaptionTags(value);
    clearCaptionStream();
    plan.value.caption = "";
    if (!text) {
      persistDraft();
      return;
    }

    const streamSeq = captionStreamSeq;
    const chunkSize = Math.max(1, Math.ceil(text.length / 72));
    let cursor = 0;
    captionStreaming.value = true;

    const tick = () => {
      if (streamSeq !== captionStreamSeq || !plan.value) return;
      cursor = Math.min(text.length, cursor + chunkSize);
      plan.value.caption = text.slice(0, cursor);
      if (cursor >= text.length) {
        captionStreaming.value = false;
        captionStreamTimer = null;
        persistDraft();
        return;
      }
      captionStreamTimer = window.setTimeout(tick, 24);
    };

    tick();
  }

  async function createPendingPlan() {
    if (planning.value || !draftPayload.value?.pendingPlan) return;
    const controller = new AbortController();
    activePlanController = controller;
    planning.value = true;
    try {
      const commandId = await createStickerPlanCommand(draftPayload.value);
      if (commandId) {
        draftPayload.value = { ...draftPayload.value, commandId };
        if (!updateStickerDraft(draftId.value, { payload: draftPayload.value })) {
          throw new Error("无法保存规划请求标识，请刷新后核对草稿");
        }
      }
      const planPayload = {
        ...draftPayload.value,
        commandId,
      };
      const result = await planStickerPost(planPayload, {
        signal: controller.signal,
      });
      const nextPlan = result.plan || null;
      if (!nextPlan) {
        notify.error("生成失败，没有拿到可编辑规划");
        return;
      }
      plan.value = normalizePlanRecord(nextPlan, {
        fallbackRatio: draftPayload.value?.ratio,
        sourceType: draftPayload.value?.sourceType,
      });
      const fullCaption = plan.value.caption;
      selectedImageId.value = plan.value.images[0]?.id || "";
      editableTags.value = mergeTags(plan.value.tags || [], extractTagsFromText(fullCaption));
      plan.value.caption = "";
      draftPayload.value = {
        ...draftPayload.value,
        pendingPlan: false,
        autoGenerateImages: true,
        commandId: result.commandId || commandId || draftPayload.value.commandId || null,
        contentItemId: result.contentItemId || draftPayload.value.contentItemId || null,
      };
      persistDraft();
      planning.value = false;
      streamCaptionText(fullCaption);
      maybeAutoGenerateImages();
    } catch (error) {
      if (isAbortError(error)) {
        return;
      }
      notify.error(errorMessage(error, "生成规划失败"));
    } finally {
      if (activePlanController === controller) {
        activePlanController = null;
      }
      planning.value = false;
    }
  }

  function imageStatusLabel(item: StickerImage | null | undefined): string {
    if (item?.generating) return "生成中";
    if (item?.url) return "已生成";
    return "待生成";
  }

  async function uploadOneImage(
    file: File,
    ratio: string
  ): Promise<{ name?: string; url?: string; mediaAssetId?: string | number | null | undefined }> {
    const formData = new FormData();
    formData.append("image", file);
    formData.append("ratio", ratio);
    const result = await uploadStickerImage(formData);
    return {
      url: result.url || "",
      name: result.name || file.name,
      mediaAssetId: result.mediaAssetId,
    };
  }

  function chooseReplacement() {
    if (!selectedImage.value) return;
    replaceInput.value?.click();
  }

  function chooseReplacementFor(item: StickerImage | null | undefined) {
    selectImage(item);
    chooseReplacement();
  }

  async function handleReplacement(event: Event) {
    const input = event.target instanceof HTMLInputElement ? event.target : null;
    const file = input?.files?.[0];
    const currentPlan = plan.value;
    const target = selectedImage.value;
    if (!file || !currentPlan || !target) return;
    const isLatestReplacement = imageReplacements.begin(target);
    const ratio = target.ratio || draftPayload.value?.ratio || DEFAULT_STICKER_RATIO;
    const routeKey = route.fullPath;
    const identity = galleryHandoff.identity.value;
    const accountId = String(context.value.account?.id ?? "");
    const activeAccountId = String(resolveCommandContext(shellSession)?.activePlatformAccountId ?? "");
    const originalUrl = target.url;
    const originalAssetId = target.mediaAssetId;
    const originalCommand = target.imageCommandRequest;
    const originalCommandId = originalCommand?.commandId;
    try {
      const uploaded = await uploadOneImage(file, ratio);
      if (!isLatestReplacement() || route.fullPath !== routeKey || galleryHandoff.identity.value !== identity
          || String(context.value.account?.id ?? "") !== accountId
          || String(resolveCommandContext(shellSession)?.activePlatformAccountId ?? "") !== activeAccountId
          || plan.value !== currentPlan || !currentPlan.images.includes(target)
          || (target.ratio || draftPayload.value?.ratio || DEFAULT_STICKER_RATIO) !== ratio
          || target.url !== originalUrl || target.mediaAssetId !== originalAssetId
          || target.imageCommandRequest !== originalCommand
          || target.imageCommandRequest?.commandId !== originalCommandId || target.generating) {
        throw new Error("图片组或账号已变化，请重新选择图片后上传");
      }
      target.url = uploaded.url;
      target.name = uploaded.name;
      target.mediaAssetId = uploaded.mediaAssetId;
      persistDraft();
      notify.success("图片已替换");
    } catch (error) {
      notify.error(errorMessage(error, "替换失败"));
    } finally {
      if (input) input.value = "";
    }
  }

  function isAbortError(error: unknown): boolean {
    const name = error && typeof error === "object" ? (error as { name?: unknown }).name : "";
    const code = error && typeof error === "object" ? (error as { code?: unknown }).code : undefined;
    return name === "AbortError" || (typeof DOMException !== "undefined" && code === DOMException.ABORT_ERR);
  }

  async function generateImage(item: StickerImage | null | undefined, generateOptions: { silent?: boolean } = {}) {
    if (!item) return;
    if (item.generating) return;
    if (!item.prompt?.trim()) {
      if (!generateOptions.silent) {
        notify.warning("请先填写这张图的提示词");
      }
      return;
    }
    const controller = new AbortController();
    const generationToken = {};
    activeImageControllers.set(item.id, controller);
    activeImageTokens.set(item, generationToken);
    imageGenerationStopped.value = false;
    item.generating = true;
    try {
      const frozen = generationScope(item);
      const commandId = await createStickerImageCommand(item, frozen);
      requireGenerationScope(frozen);
      const result = await generateStickerImage(
        {
          commandId,
          contentItemId: frozen.contentItemId,
          prompt: frozen.prompt,
          ratio: frozen.ratio,
        },
        {
          signal: controller.signal,
        }
      );
      requireGenerationScope(frozen);
      if (String(item.imageCommandRequest?.commandId ?? "") !== String(commandId)) {
        throw new Error("原生图请求已变化，请核对原任务，勿自动重试");
      }
      item.url = result.url;
      item.name = result.name;
      item.mediaAssetId = result.mediaAssetId;
      item.imageCommandRequest = undefined;
      selectedImageId.value = item.id;
      if (!generateOptions.silent) {
        notify.success("图片已生成");
      }
      persistDraft();
    } catch (error) {
      if (isAbortError(error)) {
        return;
      }
      if (!generateOptions.silent) {
        notify.error(errorMessage(error, "图片生成失败"));
      }
      throw error;
    } finally {
      if (activeImageTokens.get(item) === generationToken) {
        item.generating = false;
        activeImageTokens.delete(item);
      }
      if (activeImageControllers.get(item.id) === controller) {
        activeImageControllers.delete(item.id);
      }
    }
  }

  function generationScope(item: StickerImage): StickerImageGenerationScope {
    const commandContext = resolveCommandContext(shellSession);
    return {
      plan: asStickerPlan(plan.value),
      image: item,
      routeKey: route.fullPath,
      identity: galleryHandoff.identity.value,
      workspaceId: String(commandContext?.workspaceId ?? ""),
      accountId: String(context.value.account?.id ?? ""),
      activeAccountId: String(commandContext?.activePlatformAccountId ?? ""),
      prompt: String(item.prompt || ""),
      ratio: normalizeStickerRatio(item.ratio || draftPayload.value?.ratio || DEFAULT_STICKER_RATIO),
      contentItemId: frozenStickerPlanId(draftPayload.value?.contentItemId),
      url: String(item.url || ""),
      mediaAssetId: item.mediaAssetId,
      draftId: draftId.value,
    };
  }

  function requireGenerationScope(frozen: StickerImageGenerationScope) {
    if (!sameStickerImageGenerationScope(frozen, generationScope(frozen.image))) {
      throw new Error("图片、提示词或账号已变化，请核对原生图请求，勿自动重试");
    }
  }

  async function createStickerImageCommand(item: StickerImage, frozen: StickerImageGenerationScope) {
    const commandContext = resolveCommandContext(shellSession);
    if (!commandContext) {
      throw new Error("无法确认当前账号，请刷新后核对原生图请求");
    }
    const sessionAccountId = String(commandContext.activePlatformAccountId ?? "");
    const currentAccountId = String(context.value.account?.id ?? "");
    if (sessionAccountId && currentAccountId && sessionAccountId !== currentAccountId) {
      throw new Error("账号正在切换，请刷新后核对原生图请求");
    }
    requireGenerationScope(frozen);
    const input = await imageCommandInput(frozen.prompt, frozen.ratio, frozen.contentItemId);
    requireGenerationScope(frozen);
    let original = item.imageCommandRequest;
    if (original) {
      if (original.workspaceId !== String(commandContext.workspaceId)
          || original.accountId !== (sessionAccountId || currentAccountId)
          || JSON.stringify(original.input) !== JSON.stringify(input)) {
        throw new Error("原生图请求的账号或输入已变化，请核对原任务，勿自动重试");
      }
    } else {
      original = {
        idempotencyKey: buildCommandIdempotencyKey("sticker-image"),
        workspaceId: String(commandContext.workspaceId),
        accountId: sessionAccountId || currentAccountId,
        input,
      };
      item.imageCommandRequest = original;
      if (!updateStickerDraft(draftId.value, { plan: plan.value, payload: draftPayload.value })) {
        throw new Error("无法保存生图请求键，请刷新后核对草稿");
      }
    }
    if (original.commandId) return original.commandId;
    const command = await createCommand({
        ...commandContext,
        commandType: "content.generate_media",
        commandSource: "web",
        idempotencyKey: original.idempotencyKey,
        requestJson: commandJson({
          contentItemId: frozen.contentItemId,
          contentType: "stickerPost",
          imageId: item.id,
          promptLength: frozen.prompt.length,
          ratio: frozen.ratio,
          stickerImageInput: input,
        }),
        riskLevel: "normal",
        requiresConfirmation: false,
        metaJson: commandJson({
          commandEntry: "stickerPost.editor.generateImage",
        }),
    });
    if (!command.commandId) {
      throw new Error("未取得原生图请求标识，请刷新后核对状态");
    }
    original.commandId = command.commandId;
    requireGenerationScope(frozen);
    if (!updateStickerDraft(draftId.value, { plan: plan.value, payload: draftPayload.value })) {
      throw new Error("无法保存生图请求标识，请刷新后核对草稿");
    }
    return command.commandId;
  }

  async function generateAllImages() {
    const images = plan.value?.images || [];
    if (!images.length) return;
    const missingImages = images.filter((item) => !item.url);
    if (!missingImages.length) return;
    const runSeq = ++imageGenerationRunSeq;
    imageGenerationStopped.value = false;
    generatingAll.value = true;
    let completedCount = 0;
    let failedCount = 0;
    let stopped = false;
    try {
      for (const item of missingImages) {
        if (runSeq !== imageGenerationRunSeq || imageGenerationStopped.value) {
          stopped = true;
          break;
        }
        if (item.url) continue;
        selectedImageId.value = item.id;
        try {
          await generateImage(item, { silent: true });
          if (imageGenerationStopped.value || runSeq !== imageGenerationRunSeq) {
            stopped = true;
            break;
          }
          if (item.url) completedCount += 1;
        } catch (error) {
          if (isAbortError(error) || imageGenerationStopped.value || runSeq !== imageGenerationRunSeq) {
            stopped = true;
            break;
          }
          failedCount += 1;
        }
      }
      if (stopped) return;
      if (failedCount) {
        notify.warning(`${completedCount} 张生成完成，${failedCount} 张生成失败`);
      } else {
        notify.success("全部图片已生成");
      }
    } finally {
      generatingAll.value = false;
    }
  }

  function stopImageGeneration() {
    const stoppingPlan = planning.value;
    const stoppingImages = imageGenerationActive.value;
    if (!stoppingPlan && !stoppingImages) return;
    if (stoppingPlan) {
      activePlanController?.abort();
      activePlanController = null;
      planning.value = false;
    }
    if (stoppingImages) {
      imageGenerationStopped.value = true;
      imageGenerationRunSeq += 1;
      activeImageControllers.forEach((controller) => controller.abort());
      activeImageControllers.clear();
      (plan.value?.images || []).forEach((item) => {
        item.generating = false;
      });
      generatingAll.value = false;
    }
    notify.warning(stoppingImages ? "已停止图片生成，可以继续生成剩余图片" : "已停止生成");
  }

  function continueImageGeneration() {
    if (!imageGenerationContinueVisible.value) return;
    generateAllImages();
  }

  function stickerCopyPayload(mode: string) {
    const currentPlan = plan.value;
    return {
      mode,
      plan: {
        sourceType: currentPlan?.sourceType || draftPayload.value?.sourceType || null,
        ratio: currentPlan?.ratio || draftPayload.value?.ratio || DEFAULT_STICKER_RATIO,
        title: currentPlan?.title || "",
        titleCandidates: currentPlan?.titleCandidates || [],
        textPrompt: currentPlan?.textPrompt || "",
        communicationGoal: currentPlan?.communicationGoal || "",
        readerTakeaway: currentPlan?.readerTakeaway || "",
        caption: currentPlan?.caption || "",
        usedModel: Boolean(currentPlan?.usedModel),
        tags: tagList.value,
        images: (currentPlan?.images || []).map((item) => ({
          order: item.order,
          role: item.role,
          title: item.title,
          contentGoal: item.contentGoal,
          imageCopy: item.imageCopy,
          layout: item.layout,
        })),
      },
    };
  }

  async function regenerateCopy(mode: StickerCopyRegenerationTarget) {
    if (!plan.value) return;
    copyRegenerating.value = mode;
    try {
      const result = await regenerateStickerCopy(stickerCopyPayload(mode));
      if (mode !== "caption") {
        const candidates = normalizeTitleCandidates(result.titleCandidates, plan.value.title);
        plan.value.titleCandidates = candidates;
        if (!candidates.includes(plan.value.title || "")) {
          plan.value.title = candidates[0];
        }
      }
      if (mode !== "titleCandidates" && result.caption) {
        editableTags.value = mergeTags(editableTags.value, extractTagsFromText(result.caption));
        streamCaptionText(result.caption);
      }
      notify.success(mode === "caption" ? "文本已重新生成" : "标题候选已重新生成");
      persistDraft();
    } catch (error) {
      notify.error(errorMessage(error, "内容生成失败"));
    } finally {
      copyRegenerating.value = "";
    }
  }

  function maybeAutoGenerateImages() {
    if (autoGenerateStarted.value || !plan.value || planning.value) return;
    if (!draftPayload.value?.autoGenerateImages) return;
    autoGenerateStarted.value = true;
    draftPayload.value = { ...draftPayload.value, autoGenerateImages: false };
    persistDraft();
    setTimeout(() => {
      generateAllImages();
    }, 300);
  }

  async function publishStickerPost() {
    if (publishing.value) return;
    if (!canPublish.value) {
      notify.warning("发布前需要先生成或上传所有图片");
      return;
    }
    const currentPlan = plan.value;
    if (!currentPlan) return;
    publishing.value = true;
    try {
      normalizeCaptionAndTags();
      normalizeEditableTags();
      const content = [stripCaptionTags(currentPlan.caption), tagText.value].filter(Boolean).join("\n\n");
      await galleryHandoff.handoff({
        contentItemId: draftPayload.value?.contentItemId || null,
        title: currentPlan.title || "",
        caption: content,
        images: currentPlan.images,
      });
      notify.success("已进入图片组审阅");
    } catch (error) {
      notify.error(errorMessage(error, "进入统一发布准备失败"));
    } finally {
      publishing.value = false;
    }
  }

  async function createStickerPlanCommand(payload: StickerDraftPayload | null) {
    if (payload?.commandId) {
      return payload.commandId;
    }
    const commandContext = resolveCommandContext(shellSession);
    if (!commandContext) {
      throw new Error("无法确认当前账号，请刷新后再生成规划");
    }
    const sessionAccountId = String(commandContext.activePlatformAccountId ?? "");
    const currentAccountId = String(context.value.account?.id ?? "");
    if (sessionAccountId && currentAccountId && sessionAccountId !== currentAccountId) {
      throw new Error("账号正在切换，请刷新后再核对规划");
    }
    const original = loadStickerDraft(draftId.value)?.planCommandRequest;
    if (!original || typeof original.idempotencyKey !== "string"
        || !original.idempotencyKey.startsWith("sticker-plan:")
        || original.idempotencyKey.length > 128) {
      throw new Error("旧草稿缺少可恢复的规划请求键，请先核对原任务，勿重复生成");
    }
    if (original.workspaceId !== String(commandContext.workspaceId)
        || original.accountId !== (sessionAccountId || currentAccountId)) {
      throw new Error("当前工作空间或账号已变化，请切回原账号核对规划");
    }
    const command = await createCommand({
        ...commandContext,
        commandType: "content.generate_sticker_post",
        commandSource: "web",
        idempotencyKey: original.idempotencyKey,
        requestJson: commandJson({
          captionWords: payload?.captionWords || null,
          hotspotId: payload?.hotspotId || null,
          imageCount: payload?.imageCount || null,
          ratio: payload?.ratio || null,
          ...buildStickerSourceReference(payload),
          sourceType: payload?.sourceType || null,
          stickerPlanInput: {
            sourceType: payload?.sourceType ?? null,
            hotspotId: payload?.hotspotId == null ? null : String(payload.hotspotId),
            hotspotTitle: payload?.hotspotTitle ?? null,
            hotspotSummary: payload?.hotspotSummary ?? null,
            tags: payload?.tags ?? null,
            sourceUrl: payload?.sourceUrl ?? null,
            linkTitle: payload?.linkTitle ?? null,
            linkSummary: payload?.linkSummary ?? null,
            imageTitle: payload?.imageTitle ?? null,
            imagePoints: payload?.imagePoints ?? null,
            uploadTitle: payload?.uploadTitle ?? null,
            uploadText: payload?.uploadText ?? null,
            keyPoints: payload?.keyPoints ?? null,
            ratio: payload?.ratio ?? null,
            sizeLabel: payload?.sizeLabel ?? null,
            captionWords: payload?.captionWords == null ? null : Number(payload.captionWords),
            imageCount: payload?.imageCount == null ? null : Number(payload.imageCount),
            imageWidth: payload?.imageWidth ?? null,
            imageHeight: payload?.imageHeight ?? null,
            autoGenerateImages: payload?.autoGenerateImages ?? null,
            pendingPlan: payload?.pendingPlan ?? null,
            contentItemId: frozenStickerPlanId(payload?.contentItemId),
            publishPackageId: frozenStickerPlanId(payload?.publishPackageId),
            sourceContentItemId: frozenStickerPlanId(payload?.sourceContentItemId),
            uploadedImages: payload?.uploadedImages ?? null,
          },
        }),
        riskLevel: "normal",
        requiresConfirmation: false,
        metaJson: commandJson({
          commandEntry: "stickerPost.editor.generatePlan",
        }),
    });
    if (!command.commandId) {
      throw new Error("未取得规划请求标识，请刷新后核对状态");
    }
    return command.commandId;
  }

  function goToStickerCreator() {
    router.push({ path: "/stickers/new" });
  }

  function handleShellAccountSwitched() {
    loadContext();
  }

  watch(
    [plan, editableTags],
    () => {
      persistDraft();
    },
    { deep: true }
  );

  onMounted(async () => {
    window.addEventListener("keydown", handleEditorKeydown);
    window.addEventListener("pip-studio-account-switched", handleShellAccountSwitched);
    try {
      await loadContext();
      loadDraft();
    } catch (error) {
      const target = redirectTo(error);
      if (target) {
        router.replace(target);
        return;
      }
      notify.error(errorMessage(error, "公众号贴图编辑页加载失败"));
    } finally {
      loading.value = false;
    }
  });

  onBeforeUnmount(() => {
    clearCaptionStream();
    window.removeEventListener("keydown", handleEditorKeydown);
    window.removeEventListener("pip-studio-account-switched", handleShellAccountSwitched);
  });

  return {
    accountOptions,
    accountSwitching,
    canPublish,
    captionStreaming,
    chooseReplacementFor,
    copyRegenerating,
    editableTags,
    generateImage,
    generationInfoItems,
    goToStickerCreator,
    handleCaptionBlur,
    handleReplacement,
    imagePreviewOpen,
    imagePreviewTarget,
    imageStatusLabel,
    imageGenerationActive,
    imageGenerationContinueVisible,
    loading,
    missingDraft,
    normalizeEditableTags,
    openImagePreview,
    plan,
    planning,
    publishStickerPost,
    publishing,
    regenerateCopy,
    replaceInput,
    saveDraft,
    selectImage,
    selectedAccountId,
    selectedImage,
    selectedImageIndex,
    stopImageGeneration,
    switchAccount,
    titleCandidateOptions,
    continueImageGeneration,
    generatingAll,
    updatePlanTextField,
    updateSelectedImageTextField,
  };
}
