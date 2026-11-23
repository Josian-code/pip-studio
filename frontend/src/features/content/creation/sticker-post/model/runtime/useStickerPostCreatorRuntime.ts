import { computed, onActivated, onBeforeUnmount, onMounted, ref, unref, watch, type Ref } from "vue";
import { useRoute, useRouter, type LocationQueryRaw } from "vue-router";
import { storeToRefs } from "pinia";

import { switchAccount as switchActiveAccount } from "@/features/account";
import {
  buildCommandIdempotencyKey,
  commandJson,
  confirmCommandForExecution,
  createCommand,
  resolveCommandContext,
} from "@/features/execution/command";
import { getHotspots, normalizeHotspotPagination } from "@/features/inspiration/hotspot";
import {
  generateStickerImage,
  getStickerPostContext,
  uploadStickerImage,
} from "../../api";
import {
  CUSTOM_STICKER_RATIO,
  DEFAULT_STICKER_IMAGE_HEIGHT,
  DEFAULT_STICKER_IMAGE_WIDTH,
  DEFAULT_STICKER_RATIO,
  HOTSPOT_PAGE_SIZE,
  STICKER_CAPTION_WORD_OPTIONS as captionWordOptions,
  STICKER_COUNT_OPTIONS as countOptions,
  STICKER_SIZE_PRESETS as stickerSizePresets,
  STICKER_SIZE_PRESET_OPTIONS as stickerSizePresetOptions,
  STICKER_SIZE_PRESET_VALUES as stickerSizePresetValues,
} from "../../config";
import { saveStickerDraft, updateStickerDraft } from "../../lib/draftStorage";
import { imageCommandInput } from "../../lib/imageCommandInput";
import { sameStickerImageGenerationScope, type StickerImageGenerationScope } from "../../lib/imageGenerationScope";
import { createImageReplacementTracker } from "../../lib/imageReplacement";
import { useStickerPostStore } from "../state";
import {
  buildArticleCreatorQuery,
  buildHotspotSelectOptions,
  buildPendingStickerPlan,
  buildStickerPlanPayload,
  buildStickerSourceReference,
  findHotspotByValue,
  frozenStickerPlanId,
  mergeUniqueHotspots,
  normalizeCreatorSourceType,
} from "../../lib/stickerCreator";
import { clampStickerSize, normalizeStickerRatio, stickerSizeFromRatio } from "../../lib/stickerPlan";
import { useStickerGalleryHandoff } from "./useStickerGalleryHandoff";
import type {
  AccountId,
  StickerDefaults,
  StickerImage,
  StickerPlan,
  StickerPlanPayload,
  StickerRecord,
  UploadedStickerImage,
} from "../../types";

const noopRefreshSession = async () => {};
const noopNotify = {
  warning: () => {},
  success: () => {},
  error: () => {},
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

type StickerCreatorImageTextField = "prompt";
type StickerCreatorFormField =
  | "captionWords"
  | "hotspotId"
  | "imageCount"
  | "imageHeight"
  | "imagePoints"
  | "imageRatioPreset"
  | "imageTitle"
  | "imageWidth"
  | "keyPoints"
  | "linkSummary"
  | "linkTitle"
  | "sourceUrl"
  | "uploadText"
  | "uploadTitle";
type StickerCreatorPlanTextField = "caption" | "title";

type StickerCreatorRuntimeOptions = {
  notify?: NotifyApi | undefined;
  refreshShellSession?: (() => Promise<unknown> | unknown) | undefined;
  shellSession?: MaybeRef<ShellSessionLike | null> | undefined;
};

function asStickerPlan(value: unknown): StickerPlan | null {
  return value && typeof value === "object" ? (value as StickerPlan) : null;
}

function planImages(value: unknown): StickerImage[] {
  const images = asStickerPlan(value)?.images;
  return Array.isArray(images) ? images : [];
}

function errorMessage(error: unknown, fallback: string): string {
  const message = error && typeof error === "object" ? (error as { message?: unknown }).message : "";
  return String(message || fallback);
}

function redirectTo(error: unknown): string {
  const value = error && typeof error === "object" ? (error as { redirectTo?: unknown }).redirectTo : "";
  return String(value || "");
}

function routeScalar(value: unknown): string {
  if (Array.isArray(value)) return String(value[0] || "").trim();
  return String(value || "").trim();
}

function normalizeAccountId(value: unknown): AccountId {
  return typeof value === "string" || typeof value === "number" ? value : null;
}

function stickerSourceReference(...sources: unknown[]): StickerRecord {
  const result: StickerRecord = {};
  for (const source of sources) {
    Object.assign(result, buildStickerSourceReference(source));
  }
  return result;
}

function fileInputFromEvent(event: unknown): HTMLInputElement | null {
  const target = event && typeof event === "object" ? (event as { target?: unknown }).target : null;
  return target instanceof HTMLInputElement ? target : null;
}

function scrollElementFromEvent(event: unknown): HTMLElement | null {
  const target = event && typeof event === "object" ? (event as { target?: unknown }).target : null;
  return target instanceof HTMLElement ? target : null;
}

function recordValue(value: unknown): Record<string, unknown> | null {
  return value && typeof value === "object" ? (value as Record<string, unknown>) : null;
}

export function useStickerPostCreatorRuntime(options: StickerCreatorRuntimeOptions = {}) {
  const route = useRoute();
  const router = useRouter();
  const refreshShellSession = options.refreshShellSession || noopRefreshSession;
  const shellSession = options.shellSession || null;
  const notify = options.notify || noopNotify;
  const galleryHandoff = useStickerGalleryHandoff(shellSession);
  let imageGenerationDraftId = "";
  let imageGenerationPlan: StickerPlan | null = null;
  const imageReplacements = createImageReplacementTracker();

  const stickerPostStore = useStickerPostStore();
  stickerPostStore.resetCreatorState();
  const {
    creatorAccountSwitching: accountSwitching,
    creatorContext,
    creatorEditableTags: editableTags,
    creatorForm,
    creatorGeneratingAll: generatingAll,
    creatorHotspotLoadingMore: hotspotLoadingMore,
    creatorHotspotPagination,
    creatorLoading: loading,
    creatorPlan: plan,
    creatorPlanning: planning,
    creatorPublishing: publishing,
    creatorSelectedAccountId: selectedAccountId,
    creatorSelectedImageId: selectedImageId,
    creatorUploadedImages: uploadedImages,
  } = storeToRefs(stickerPostStore);
  const context = creatorContext.value;
  const form = creatorForm.value;
  const hotspotPagination = creatorHotspotPagination.value;
  const imagePreviewOpen = ref(false);
  const imagePreviewTarget = ref<StickerImage | null>(null);
  let loadedRouteKey = "";
  let loadContextSeq = 0;

  const hotspotSelectOptions = computed(() => buildHotspotSelectOptions(context.hotspots));

  const selectedHotspot = computed(() => findHotspotByValue(context.hotspots, form.hotspotId));

  const selectedImage = computed(() => {
    const images = planImages(plan.value);
    return images.find((item) => item.id === selectedImageId.value) || images[0] || null;
  });

  const accountOptions = computed(() => {
    const sessionValue = shellSession ? unref(shellSession) : null;
    const rows = Array.isArray(sessionValue?.accounts) ? sessionValue.accounts : [];
    if (rows.length) {
      return rows.map((item) => ({
        label: item.name || "未命名账号",
        value: item.id,
      }));
    }
    return context.account?.id ? [{ label: context.account.name || "当前账号", value: context.account.id }] : [];
  });

  const canPublish = computed(() => {
    const currentPlan = asStickerPlan(plan.value);
    const images = planImages(currentPlan);
    return Boolean(currentPlan?.title && !planning.value && images.length
      && images.every((item) => item.url && !item.generating));
  });

  const primaryActionLabel = computed(() => (form.sourceType === "upload" ? "进入编辑" : "开始生成"));

  const selectedStickerSize = computed(() => {
    const width = clampStickerSize(form.imageWidth, DEFAULT_STICKER_IMAGE_WIDTH);
    const height = clampStickerSize(form.imageHeight, DEFAULT_STICKER_IMAGE_HEIGHT);
    return { width, height, ratio: `${width}:${height}`, label: `${width}x${height}` };
  });

  const selectedStickerAspectRatio = computed(
    () => `${selectedStickerSize.value.width} / ${selectedStickerSize.value.height}`
  );

  const selectedStickerSizeHint = computed(() => {
    const preset = stickerSizePresets.find((item) => item.value === selectedStickerSize.value.ratio);
    return preset ? `当前：${preset.label.replace(/\s+/g, " ")}` : `当前：自定义 ${selectedStickerSize.value.label}`;
  });

  const stickerImageAspectStyle = computed(() => ({ aspectRatio: selectedStickerAspectRatio.value }));
  function pickSourceMode(key: string) {
    form.sourceType = key;
  }

  function updateCreatorFormField(field: StickerCreatorFormField, value: unknown) {
    (form as Record<StickerCreatorFormField, unknown>)[field] = value;
  }

  function applyHotspotPagination(raw: unknown, loadedCount = context.hotspots.length) {
    Object.assign(hotspotPagination, normalizeHotspotPagination(recordValue(raw), loadedCount));
  }

  async function loadInitialHotspots() {
    const data = await getHotspots({ limit: HOTSPOT_PAGE_SIZE, offset: 0 });
    context.hotspots = data.items || [];
    applyHotspotPagination(data.pagination, context.hotspots.length);
    return data;
  }

  async function loadMoreHotspots() {
    if (hotspotLoadingMore.value || !hotspotPagination.hasMore) return;
    hotspotLoadingMore.value = true;
    try {
      const data = await getHotspots({
        limit: HOTSPOT_PAGE_SIZE,
        offset: hotspotPagination.nextOffset || context.hotspots.length,
      });
      context.hotspots = mergeUniqueHotspots(context.hotspots, data.items || []);
      applyHotspotPagination(data.pagination, context.hotspots.length);
    } catch (error) {
      notify.error(errorMessage(error, "热点加载失败"));
    } finally {
      hotspotLoadingMore.value = false;
    }
  }

  function handleHotspotDropdownScroll(event: Event) {
    const target = scrollElementFromEvent(event);
    if (!target || !hotspotPagination.hasMore) return;
    if (target.scrollTop + target.clientHeight >= target.scrollHeight - 24) {
      loadMoreHotspots();
    }
  }

  function setStickerSizeFromRatio(value: unknown) {
    if (value === CUSTOM_STICKER_RATIO) {
      form.imageRatioPreset = CUSTOM_STICKER_RATIO;
      return;
    }
    const { width, height } = stickerSizeFromRatio(value);
    form.imageWidth = width;
    form.imageHeight = height;
    const ratio = `${width}:${height}`;
    form.imageRatioPreset = stickerSizePresetValues.has(ratio) ? ratio : CUSTOM_STICKER_RATIO;
  }

  function syncCustomStickerSize() {
    form.imageWidth = clampStickerSize(form.imageWidth, DEFAULT_STICKER_IMAGE_WIDTH);
    form.imageHeight = clampStickerSize(form.imageHeight, DEFAULT_STICKER_IMAGE_HEIGHT);
  }

  function applyRoutePrefill() {
    const sourceType = normalizeCreatorSourceType(route.query["sourceType"] || "hotspot");
    form.sourceType = sourceType;
    if (sourceType === "hotspot") {
      const hotspotValue =
        route.query["hotspotId"] || route.query["hotspot"] || route.query["hotspotTitle"] || route.query["title"] || "";
      const matched = findHotspotByValue(context.hotspots, hotspotValue);
      if (matched) {
        form.hotspotId = String(matched.id || matched.title);
      } else if (hotspotValue) {
        form.hotspotId = String(hotspotValue);
      }
      return;
    }
    if (sourceType === "title") {
      form.imageTitle = String(route.query["title"] || route.query["hotspot"] || "").trim();
      form.imagePoints = String(route.query["keyPoints"] || route.query["keywords"] || "").trim();
      return;
    }
    if (sourceType === "link") {
      form["sourceUrl"] = String(route.query["sourceUrl"] || route.query["url"] || "").trim();
      form.linkTitle = String(route.query["title"] || "").trim();
      form.linkSummary = String(route.query["summary"] || route.query["sourceExcerpt"] || "").trim();
    }
  }

  function articleCreatorQuery(): LocationQueryRaw {
    return buildArticleCreatorQuery(route.query, form, selectedHotspot.value) as LocationQueryRaw;
  }

  function openArticleCreator() {
    router.push({ path: "/articles/new", query: articleCreatorQuery() });
  }

  function applyDefaults(defaults: Partial<StickerDefaults> | StickerRecord | null | undefined) {
    const parsedSize = stickerSizeFromRatio(defaults?.ratio || DEFAULT_STICKER_RATIO);
    context.defaults = {
      imageCount: Number(defaults?.imageCount || 3),
      ratio: `${parsedSize.width}:${parsedSize.height}`,
      imageWidth: Number(defaults?.imageWidth || parsedSize.width),
      imageHeight: Number(defaults?.imageHeight || parsedSize.height),
      sizeLabel: String(defaults?.sizeLabel || `${parsedSize.width}x${parsedSize.height}`),
      captionWords: Number(defaults?.captionWords || 120),
      notes: String(defaults?.notes || ""),
    };
    form.imageCount = context.defaults.imageCount;
    setStickerSizeFromRatio(context.defaults.ratio);
    form.captionWords = context.defaults.captionWords;
  }

  async function loadContext() {
    const identity = galleryHandoff.identity.value;
    const routeKey = route.fullPath;
    const loadSeq = ++loadContextSeq;
    loading.value = true;
    try {
      const [data] = await Promise.all([
        getStickerPostContext({
          hotspotId: route.query["hotspotId"] || "",
        }),
        loadInitialHotspots(),
      ]);
      if (loadSeq !== loadContextSeq) return;
      context.account = data.account || null;
      selectedAccountId.value = normalizeAccountId(context.account?.id);
      applyDefaults(data.stickerDefaults);
      applyRoutePrefill();
      if (!form.hotspotId && context.hotspots[0]) {
        form.hotspotId = String(context.hotspots[0].id || context.hotspots[0].title);
      }
      loadedRouteKey = routeKey;
      await refreshShellSession();
      galleryHandoff.capture(identity);
    } catch (error) {
      if (loadSeq !== loadContextSeq) return;
      const redirect = redirectTo(error);
      if (redirect) {
        router.replace(redirect);
        return;
      }
      notify.error(errorMessage(error, "公众号贴图创作页加载失败"));
    } finally {
      if (loadSeq === loadContextSeq) {
        loading.value = false;
      }
    }
  }

  function syncRoutePrefill() {
    if (route.path !== "/stickers/new") return;
    const nextSourceType = normalizeCreatorSourceType(route.query["sourceType"] || "hotspot");
    const nextHotspotId = String(route.query["hotspotId"] || "").trim();
    const currentHotspotId = String(form.hotspotId || "").trim();
    const hasHotspot =
      !nextHotspotId || context.hotspots.some((item) => String(item.id || "").trim() === nextHotspotId);
    if (!context.hotspots.length || !hasHotspot || loadedRouteKey !== route.fullPath) {
      loadContext();
      return;
    }
    if (nextSourceType !== form.sourceType || (nextHotspotId && nextHotspotId !== currentHotspotId)) {
      applyRoutePrefill();
    }
  }

  async function switchAccount(accountId: AccountId) {
    if (!accountId || Number(accountId) === Number(context.account?.id || 0)) return;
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

  function buildPlanPayload() {
    const payload = buildStickerPlanPayload({
      form,
      selectedHotspot: selectedHotspot.value,
      selectedStickerSize: selectedStickerSize.value,
      sourceReference: stickerSourceReference(route.query),
      uploadedImages: uploadedImages.value,
      defaults: context.defaults,
    });
    const routeCommandId = routeScalar(route.query["commandId"]);
    if (routeCommandId) {
      payload["commandId"] = routeCommandId;
    }
    return payload;
  }

  function validateBeforePlan() {
    if (form.sourceType === "hotspot" && !selectedHotspot.value) {
      notify.warning("请先选择一条热点素材");
      return false;
    }
    if (form.sourceType === "title" && !form.imageTitle.trim() && !form.imagePoints.trim()) {
      notify.warning("请先填写你的想法或生图要点");
      return false;
    }
    if (form.sourceType === "link" && !form.sourceUrl.trim()) {
      notify.warning("请先填写文章链接");
      return false;
    }
    if (form.sourceType === "upload" && !form.uploadTitle.trim()) {
      notify.warning("请填写标题");
      return false;
    }
    if (form.sourceType === "upload" && !form.uploadText.trim()) {
      notify.warning("请填写配文");
      return false;
    }
    return true;
  }

  async function enterUploadEditor() {
    if (!validateBeforePlan()) return;
    const images = uploadedImages.value.length
      ? uploadedImages.value
      : [{ id: `upload-empty-${Date.now()}`, url: "", name: "" }];
    const payload = buildPlanPayload();
    const localPlan: StickerPlan = {
      sourceType: "upload",
      title: form.uploadTitle.trim(),
      caption: form.uploadText.trim(),
      tags: [],
      thinking: [],
      images: images.map((item, index) => ({
        id: String(item.id || ""),
        order: index + 1,
        role: item.url ? `图片 ${index + 1}` : "待上传图片",
        title: form.uploadTitle.trim(),
        prompt: "",
        notes: "",
        ratio: selectedStickerSize.value.ratio,
        url: String(item.url || ""),
        name: String(item.name || ""),
        mediaAssetId: item.mediaAssetId,
      })),
    };
    openStickerEditor(localPlan, payload, "已进入编辑");
  }

  function openStickerEditor(nextPlan?: StickerPlan | null, payload?: StickerPlanPayload | null, successText = "") {
    const basePayload = payload || buildPlanPayload();
    const nextPayload: StickerPlanPayload = {
      ...basePayload,
      autoGenerateImages: basePayload.autoGenerateImages ?? (basePayload.sourceType || form.sourceType) !== "upload",
    };
    const draftPlan = {
      ...(nextPlan || {}),
      sourceType: nextPlan?.sourceType || nextPayload.sourceType || form.sourceType,
    };
    const commandContext = nextPayload.pendingPlan ? resolveCommandContext(shellSession) : null;
    if (nextPayload.pendingPlan && !commandContext) {
      throw new Error("无法确认当前工作空间和账号，请刷新后再生成规划");
    }
    const sessionAccountId = String(commandContext?.activePlatformAccountId ?? "");
    const currentAccountId = String(context.account?.id ?? "");
    if (commandContext && sessionAccountId && currentAccountId && sessionAccountId !== currentAccountId) {
      throw new Error("账号正在切换，请刷新后再生成规划");
    }
    const nextDraftId = saveStickerDraft(draftPlan, nextPayload,
      commandContext ? {
        idempotencyKey: buildCommandIdempotencyKey("sticker-plan"),
        workspaceId: String(commandContext.workspaceId),
        accountId: sessionAccountId || currentAccountId,
      } : undefined);
    if (successText) {
      notify.success(successText);
    }
    router.push({ path: "/creation", query: { itemId: String(nextDraftId) } });
  }

  async function createPlan() {
    if (!validateBeforePlan()) return;
    if (form.sourceType === "upload") {
      await enterUploadEditor();
      return;
    }
    planning.value = true;
    try {
      const payload = buildPlanPayload();
      openStickerEditor(
        buildPendingStickerPlan(payload),
        {
          ...payload,
          pendingPlan: true,
          autoGenerateImages: true,
        },
        "已进入编辑页，开始生成"
      );
    } catch (error) {
      notify.error(errorMessage(error, "生成失败"));
    } finally {
      planning.value = false;
    }
  }

  async function handlePrimaryAction() {
    if (form.sourceType === "upload") {
      await enterUploadEditor();
      return;
    }
    await createPlan();
  }

  async function uploadOneImage(
    file: File,
    ratio = selectedStickerSize.value.ratio
  ): Promise<UploadedStickerImage> {
    const formData = new FormData();
    formData.append("image", file);
    formData.append("ratio", ratio);
    const result = await uploadStickerImage(formData);
    return {
      id: `upload-${Date.now()}-${Math.random().toString(16).slice(2)}`,
      url: String(result.url || ""),
      name: String(result.name || file.name),
      mediaAssetId: result.mediaAssetId,
    };
  }

  async function handleUploadFiles(event: unknown) {
    const input = fileInputFromEvent(event);
    const files = Array.from(input?.files || []);
    if (!files.length) return;
    try {
      for (const file of files) {
        uploadedImages.value.push(await uploadOneImage(file));
      }
      form.sourceType = "upload";
      form.imageCount = Math.min(uploadedImages.value.length, 9);
      notify.success("图片已上传");
    } catch (error) {
      notify.error(errorMessage(error, "图片上传失败"));
    } finally {
      if (input) input.value = "";
    }
  }

  function removeUploadedImage(id: string) {
    uploadedImages.value = uploadedImages.value.filter((item) => item.id !== id);
    if (form.sourceType === "upload") {
      form.imageCount = Math.max(1, Math.min(uploadedImages.value.length || context.defaults.imageCount, 9));
    }
  }

  async function generateImage(item: StickerImage | null | undefined) {
    if (!item) return;
    if (item.generating) return;
    if (!item.prompt?.trim()) {
      notify.warning("请先填写这张图的提示词");
      return;
    }
    item.generating = true;
    try {
      const frozen = generationScope(item);
      const commandId = await createStickerImageCommand(item, frozen);
      requireGenerationScope(frozen);
      const result = await generateStickerImage({
        commandId,
        contentItemId: frozen.contentItemId,
        prompt: frozen.prompt,
        ratio: frozen.ratio,
      });
      requireGenerationScope(frozen);
      if (String(item.imageCommandRequest?.commandId ?? "") !== String(commandId)) {
        throw new Error("原生图请求已变化，请核对原任务，勿自动重试");
      }
      item.url = String(result.url || "");
      item.name = String(result.name || "");
      item.mediaAssetId = result.mediaAssetId;
      item.imageCommandRequest = undefined;
      persistImageGenerationDraft();
      selectedImageId.value = item.id;
      notify.success("图片已生成");
    } catch (error) {
      notify.error(errorMessage(error, "图片生成失败"));
    } finally {
      item.generating = false;
    }
  }

  function persistImageGenerationDraft() {
    const currentPlan = asStickerPlan(plan.value);
    if (!currentPlan) {
      throw new Error("无法保存生图请求，请先核对规划");
    }
    const payload = { ...buildPlanPayload(), pendingPlan: false, autoGenerateImages: false };
    if (!imageGenerationDraftId || imageGenerationPlan !== currentPlan) {
      imageGenerationDraftId = saveStickerDraft(currentPlan, payload);
      imageGenerationPlan = currentPlan;
    } else if (!updateStickerDraft(imageGenerationDraftId, { plan: currentPlan, payload })) {
      throw new Error("无法保存生图请求，请刷新后核对草稿");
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
      accountId: String(context.account?.id ?? ""),
      activeAccountId: String(commandContext?.activePlatformAccountId ?? ""),
      prompt: String(item.prompt || ""),
      ratio: normalizeStickerRatio(item.ratio || selectedStickerSize.value.ratio),
      contentItemId: frozenStickerPlanId(asStickerPlan(plan.value)?.contentItemId),
      url: String(item.url || ""),
      mediaAssetId: item.mediaAssetId,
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
    const currentAccountId = String(context.account?.id ?? "");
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
      persistImageGenerationDraft();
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
          commandEntry: "stickerPost.creator.generateImage",
        }),
    });
    if (!command.commandId) {
      throw new Error("未取得原生图请求标识，请刷新后核对状态");
    }
    original.commandId = command.commandId;
    requireGenerationScope(frozen);
    persistImageGenerationDraft();
    return command.commandId;
  }

  async function generateAllImages() {
    const images = planImages(plan.value);
    if (!images.length) return;
    generatingAll.value = true;
    try {
      for (const item of images) {
        if (!item.url) {
          await generateImage(item);
        }
      }
    } finally {
      generatingAll.value = false;
    }
  }

  function openImagePreview(item: StickerImage | null | undefined) {
    if (!item?.url) return;
    imagePreviewTarget.value = item;
    imagePreviewOpen.value = true;
  }

  async function handleReplacement(event: unknown) {
    const input = fileInputFromEvent(event);
    const file = input?.files?.[0];
    const currentPlan = asStickerPlan(plan.value);
    const target = selectedImage.value;
    if (!file || !currentPlan || !target) return;
    const isLatestReplacement = imageReplacements.begin(target);
    const ratio = selectedStickerSize.value.ratio;
    const targetRatio = target.ratio;
    const routeKey = route.fullPath;
    const identity = galleryHandoff.identity.value;
    const accountId = String(context.account?.id ?? "");
    const activeAccountId = String(resolveCommandContext(shellSession)?.activePlatformAccountId ?? "");
    const originalUrl = target.url;
    const originalAssetId = target.mediaAssetId;
    const originalCommand = target.imageCommandRequest;
    const originalCommandId = originalCommand?.commandId;
    try {
      const uploaded = await uploadOneImage(file, ratio);
      if (!isLatestReplacement() || route.fullPath !== routeKey || galleryHandoff.identity.value !== identity
          || String(context.account?.id ?? "") !== accountId
          || String(resolveCommandContext(shellSession)?.activePlatformAccountId ?? "") !== activeAccountId
          || plan.value !== currentPlan || !currentPlan.images.includes(target)
          || selectedStickerSize.value.ratio !== ratio || target.ratio !== targetRatio
          || target.url !== originalUrl || target.mediaAssetId !== originalAssetId
          || target.imageCommandRequest !== originalCommand
          || target.imageCommandRequest?.commandId !== originalCommandId || target.generating) {
        throw new Error("图片组或账号已变化，请重新选择图片后上传");
      }
      target.url = uploaded.url;
      target.name = uploaded.name;
      target.mediaAssetId = uploaded.mediaAssetId;
      persistImageGenerationDraft();
      notify.success("图片已替换");
    } catch (error) {
      notify.error(errorMessage(error, "替换失败"));
    } finally {
      if (input) input.value = "";
    }
  }

  function updateCreatorPlanTextField(field: StickerCreatorPlanTextField, value: unknown) {
    const currentPlan = asStickerPlan(plan.value);
    if (!currentPlan) return;
    currentPlan[field] = String(value ?? "");
  }

  function updateCreatorSelectedImageField(field: StickerCreatorImageTextField, value: unknown) {
    if (!selectedImage.value) return;
    selectedImage.value[field] = String(value ?? "");
  }

  async function publishStickerPost() {
    if (publishing.value) return;
    if (!canPublish.value) {
      notify.warning("发布前需要先生成或上传所有图片");
      return;
    }
    publishing.value = true;
    try {
      const currentPlan = asStickerPlan(plan.value);
      const images = planImages(currentPlan);
      const content = [currentPlan?.caption || "", editableTags.value || ""].filter(Boolean).join("\n\n");
      await galleryHandoff.handoff({
        contentItemId: currentPlan?.contentItemId || null,
        title: currentPlan?.title || "",
        caption: content,
        images,
      });
      notify.success("已进入图片组审阅");
    } catch (error) {
      notify.error(errorMessage(error, "进入统一发布准备失败"));
    } finally {
      publishing.value = false;
    }
  }

  function handleShellAccountSwitched() {
    loadContext();
  }

  onMounted(() => {
    window.addEventListener("pip-studio-account-switched", handleShellAccountSwitched);
    loadContext();
  });
  onBeforeUnmount(() => {
    window.removeEventListener("pip-studio-account-switched", handleShellAccountSwitched);
  });
  onActivated(syncRoutePrefill);

  watch(
    () => route.fullPath,
    () => {
      syncRoutePrefill();
    }
  );

  return {
    accountOptions,
    accountSwitching,
    canPublish,
    captionWordOptions,
    countOptions,
    editableTags,
    form,
    generateAllImages,
    generateImage,
    generatingAll,
    handleHotspotDropdownScroll,
    handlePrimaryAction,
    handleReplacement,
    handleUploadFiles,
    hotspotSelectOptions,
    imagePreviewOpen,
    imagePreviewTarget,
    loading,
    openArticleCreator,
    openImagePreview,
    pickSourceMode,
    plan,
    planning,
    primaryActionLabel,
    publishStickerPost,
    publishing,
    removeUploadedImage,
    selectedAccountId,
    applyCaptionDefaults(words: number, notes: string) {
      if (form.captionWords === context.defaults.captionWords) form.captionWords = words;
      context.defaults.captionWords = words;
      context.defaults.notes = notes;
    },
    selectedImage,
    selectedImageId,
    selectedStickerSizeHint,
    setStickerSizeFromRatio,
    stickerImageAspectStyle,
    stickerSizePresetOptions,
    switchAccount,
    syncCustomStickerSize,
    updateCreatorFormField,
    updateCreatorPlanTextField,
    updateCreatorSelectedImageField,
    uploadedImages,
  };
}
