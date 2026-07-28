import { reactive, ref } from "vue";
import { defineStore } from "pinia";

import { DEFAULT_STICKER_IMAGE_HEIGHT, DEFAULT_STICKER_IMAGE_WIDTH, HOTSPOT_PAGE_SIZE } from "../../config";
import type {
  AccountId,
  HotspotPagination,
  StickerCreatorContext,
  StickerCreatorForm,
  StickerDraftPayload,
  StickerEditorContext,
  StickerPlan,
  UploadedStickerImage,
} from "../../types";

function createCreatorContext(): StickerCreatorContext {
  return {
    account: null,
    hotspots: [],
    defaults: {
      imageCount: 3,
      ratio: "1280:1707",
      imageWidth: DEFAULT_STICKER_IMAGE_WIDTH,
      imageHeight: DEFAULT_STICKER_IMAGE_HEIGHT,
      sizeLabel: `${DEFAULT_STICKER_IMAGE_WIDTH}x${DEFAULT_STICKER_IMAGE_HEIGHT}`,
      captionWords: 120,
      notes: "",
    },
  };
}

function createCreatorForm(): StickerCreatorForm {
  return {
    sourceType: "hotspot",
    hotspotId: "",
    imageTitle: "",
    imagePoints: "",
    sourceUrl: "",
    linkTitle: "",
    linkSummary: "",
    uploadTitle: "",
    uploadText: "",
    keyPoints: "",
    imageCount: 3,
    imageRatioPreset: "1280:1707",
    imageWidth: DEFAULT_STICKER_IMAGE_WIDTH,
    imageHeight: DEFAULT_STICKER_IMAGE_HEIGHT,
    captionWords: 120,
  };
}

function createHotspotPagination(): HotspotPagination {
  return {
    limit: HOTSPOT_PAGE_SIZE,
    offset: 0,
    total: 0,
    nextOffset: 0,
    hasMore: false,
  };
}

function createEditorContext(): StickerEditorContext {
  return {
    account: null,
  };
}

export const useStickerPostStore = defineStore("stickerPost", () => {
  const creatorLoading = ref(true);
  const creatorPlanning = ref(false);
  const creatorGeneratingAll = ref(false);
  const creatorPublishing = ref(false);
  const creatorAccountSwitching = ref(false);
  const creatorUploadedImages = ref<UploadedStickerImage[]>([]);
  const creatorPlan = ref<StickerPlan | null>(null);
  const creatorSelectedImageId = ref("");
  const creatorEditableTags = ref("");
  const creatorSelectedAccountId = ref<AccountId>(null);
  const creatorContext = reactive<StickerCreatorContext>(createCreatorContext());
  const creatorForm = reactive<StickerCreatorForm>(createCreatorForm());
  const creatorHotspotLoadingMore = ref(false);
  const creatorHotspotPagination = reactive<HotspotPagination>(createHotspotPagination());

  const editorLoading = ref(true);
  const editorMissingDraft = ref(false);
  const editorPlanning = ref(false);
  const editorGeneratingAll = ref(false);
  const editorPublishing = ref(false);
  const editorAccountSwitching = ref(false);
  const editorCaptionStreaming = ref(false);
  const editorCopyRegenerating = ref("");
  const editorSelectedImageId = ref("");
  const editorEditableTags = ref("");
  const editorPlan = ref<StickerPlan | null>(null);
  const editorDraftPayload = ref<StickerDraftPayload>({});
  const editorContext = ref<StickerEditorContext>(createEditorContext());
  const editorAutoGenerateStarted = ref(false);
  const editorSelectedAccountId = ref<AccountId>(null);
  const editorImageGenerationStopped = ref(false);

  function resetCreatorState() {
    creatorLoading.value = true;
    creatorPlanning.value = false;
    creatorGeneratingAll.value = false;
    creatorPublishing.value = false;
    creatorAccountSwitching.value = false;
    creatorUploadedImages.value = [];
    creatorPlan.value = null;
    creatorSelectedImageId.value = "";
    creatorEditableTags.value = "";
    creatorSelectedAccountId.value = null;
    Object.assign(creatorContext, createCreatorContext());
    Object.assign(creatorForm, createCreatorForm());
    creatorHotspotLoadingMore.value = false;
    Object.assign(creatorHotspotPagination, createHotspotPagination());
  }

  function resetEditorState() {
    editorLoading.value = true;
    editorMissingDraft.value = false;
    editorPlanning.value = false;
    editorGeneratingAll.value = false;
    editorPublishing.value = false;
    editorAccountSwitching.value = false;
    editorCaptionStreaming.value = false;
    editorCopyRegenerating.value = "";
    editorSelectedImageId.value = "";
    editorEditableTags.value = "";
    editorPlan.value = null;
    editorDraftPayload.value = {};
    editorContext.value = createEditorContext();
    editorAutoGenerateStarted.value = false;
    editorSelectedAccountId.value = null;
    editorImageGenerationStopped.value = false;
  }

  return {
    creatorAccountSwitching,
    creatorContext,
    creatorEditableTags,
    creatorForm,
    creatorGeneratingAll,
    creatorHotspotLoadingMore,
    creatorHotspotPagination,
    creatorLoading,
    creatorPlan,
    creatorPlanning,
    creatorPublishing,
    creatorSelectedAccountId,
    creatorSelectedImageId,
    creatorUploadedImages,
    editorAccountSwitching,
    editorAutoGenerateStarted,
    editorCaptionStreaming,
    editorContext,
    editorCopyRegenerating,
    editorDraftPayload,
    editorEditableTags,
    editorGeneratingAll,
    editorImageGenerationStopped,
    editorLoading,
    editorMissingDraft,
    editorPlan,
    editorPlanning,
    editorPublishing,
    editorSelectedAccountId,
    editorSelectedImageId,
    resetCreatorState,
    resetEditorState,
  };
});
