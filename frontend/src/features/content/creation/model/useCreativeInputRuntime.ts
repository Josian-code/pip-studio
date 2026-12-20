import { computed, inject, onBeforeUnmount, ref, unref, watch, type MaybeRef } from "vue";
import { useRoute } from "vue-router";
import { useTimeoutPoll } from "@vueuse/core";
import {
  getAccountProfileSnapshot,
  getPlatformAccountIdentity,
  pagePlatformAccounts,
  pageWorkspacePlatforms,
  saveAccountProfile,
} from "@/features/account";
import type { AccountProfileSnapshot, PlatformAccountIdentity, PlatformAccountSummary, WorkspacePlatformSummary } from "@/features/account";
import { getPublishCapability } from "@/features/publish";
import type { PublishCapabilityDetail } from "@/features/publish";
import {
  getHotspotFilters,
  listCreationHotspots,
  listCreationSubscriptions,
  recommendCreationAccounts,
  readCreationHotspot,
  getHotspotExpansionSession,
  normalizeHotspotExpansion,
  useSubscriptionExpansionRuntime,
} from "@/features/inspiration";
import type {
  CreationAccountSuggestion, CreationHotspotItem, CreationHotspotPage,
  HotspotFilterPayload, HotspotExpansion, InspirationCreationSubscriptionPage, InspirationRouteState,
} from "@/features/inspiration";
import { uploadCreationFile } from "@/features/material";
import { appMessage } from "@/shared/lib/notification";
import { getCreativeImageCanvases } from "../api/creative-brief.api";
import type { CreativeBriefPreviewPayload, CreativeImageCanvas, CreativeRequirements, CreativeSourceInput, CreationMethod } from "../api/creative-brief.api";
import type { CreationContentType } from "@/entities/content";
import { findPlatformEntry, normalizePlatformKey } from "@/entities/platform";
import {
  CREATIVE_PAGE_SIZE,
  CREATIVE_PLATFORM_PAGE_SIZE,
  CREATIVE_CAPABILITY_PAGE_SIZE,
  CREATIVE_IMAGE_REFERENCE_BYTES,
  CREATIVE_DOCUMENT_EXTENSIONS,
  CREATIVE_DOCUMENT_FILE_BYTES,
  CREATIVE_MEDIA_EXTENSIONS,
  CREATIVE_MEDIA_FILE_BYTES,
  CREATIVE_SOURCE_LIMIT,
  CREATIVE_TEXT_FILE_BYTES,
  creativeClone,
  creativePreparationContentTypes,
  creativeSceneSelectable,
  useCreativeWorkspaceStore,
} from "./creative-workspace.store";
import { readCreationLaunchPreset } from "./creation-launch";
import { isCreativeSourceRole } from "./creative-source-roles";
import { accountPreferenceChanges, applyAccountPreferenceChanges,
  type AccountPreferenceChange, type AccountPreferenceField } from "./account-preference-changes";

/** 临时方向最多主动刷新两分钟，之后由用户手动继续查询，不重复提交生成。 */
const EXPANSION_POLL_LIMIT = 30;

/** 输入目录只读分页与资料上传，选择账号不改变 shell 激活账号。 */
export function useCreativeInputRuntime(options: {
  workspaceId: () => string;
  identity: () => string;
  locked: () => boolean;
  beforePrepare?: (() => Promise<boolean>) | undefined;
}) {
  const store = useCreativeWorkspaceStore();
  const platforms = ref<WorkspacePlatformSummary[]>([]);
  const platformPage = ref(1);
  const platformTotal = ref(0);
  const platformQuery = ref("");
  const platformKey = ref("");
  const platformError = ref("");
  const accounts = ref<PlatformAccountSummary[]>([]);
  const accountPage = ref(1);
  const accountRequestedPage = ref(1);
  const accountTotal = ref(0);
  const accountQuery = ref("");
  const accountError = ref("");
  const platformLoading = ref(false);
  const accountLoading = ref(false);
  const selectedAccount = ref<PlatformAccountIdentity | null>(null);
  const selectedName = computed(() => selectedAccount.value?.name || "");
  const accountSelectionError = ref("");
  const legacyDirectionSource = computed(() => store.brief?.preview.input.sources?.find((source) =>
    source.kind === "inspiration" && Boolean(source.direction?.trim()) && !source.adoptionRequestId
      && Boolean(source.hotspotItemId || source.channelItemId)
  ));
  const canRechooseLegacyDirection = computed(() => Boolean(legacyDirectionSource.value)
    && store.input.creationMethod === "inspiration" && !store.inputDirty);
  const capability = ref<PublishCapabilityDetail | null>(null);
  const scenePage = ref(1);
  const imageCanvases = ref<CreativeImageCanvas[]>([]);
  const imageCanvasLoading = ref(false);
  const imageCanvasError = ref("");
  const imageCanvasRefresh = ref(0);
  let imageRequirements: Pick<CreativeRequirements, "widthPx" | "heightPx" | "imageCount" | "galleryPlan"> = {};
  let articleRequirements: Pick<CreativeRequirements, 'targetWords' | 'paragraphCount' | 'writingStyle' | 'articleImageCount'> = {};
  const inspirationQuery = ref("");
  const inspirationNavigation = ref<InspirationRouteState>({ type: "hotlist", view: "hotlist" });
  const hotspotFilters = ref<HotspotFilterPayload>({ channels: [], industries: [] });
  const hotspotFilterError = ref("");
  const hotspotIndustry = ref("");
  const hotspotChannel = ref("");
  async function loadHotspotFilters() {
    const original = epoch;
    hotspotFilterError.value = "";
    try {
      const result = await getHotspotFilters();
      if (original === epoch) hotspotFilters.value = result;
    } catch (error) {
      if (original === epoch) hotspotFilterError.value = error instanceof Error ? error.message : "热榜分类读取失败";
    }
  }
  function filterHotspots(field: "industry" | "channel", value: string) {
    if (field === "industry") hotspotIndustry.value = value;
    else hotspotChannel.value = value;
    return loadHotspots();
  }
  const inspirationError = ref("");
  const inspirationTab = ref<"subscription" | "hotspot">("hotspot");
  const inspiration = ref<InspirationCreationSubscriptionPage>({ items: [], hasMore: false });
  const hotspots = ref<CreationHotspotPage>({ items: [], hasMore: false, nextOffset: 0 });
  const accountSuggestions = ref<CreationAccountSuggestion[]>([]);
  const accountSuggestionError = ref("");
  const inspirationOpen = ref(false);
  const selectedHotspot = ref<CreationHotspotItem | null>(null);
  const hasMediaSource = computed(() => (store.input.sources ?? []).some((source) => {
    if (source.kind !== "material") return false;
    const label = source.label?.toLowerCase() ?? "";
    return CREATIVE_MEDIA_EXTENSIONS.some((extension) => label.endsWith(extension));
  }));
  const launchHotspotLoading = ref(false);
  const launchHotspotError = ref("");
  const expansion = ref<HotspotExpansion | null>(null);
  const expansionBusy = ref(false);
  const expansionError = ref("");
  const selectedCandidateId = ref("");
  const userAngle = ref("");
  const expansionContext = ref<{
    creationMode: string;
    accountId: string | null;
    contentType: CreationContentType | null;
    profileVersion: number | null;
  } | null>(null);
  const expansionContextChanged = computed(() => {
    const managed = hotspotManagedExpansion.snapshot.value;
    if (managed) return hotspotManagedExpansion.contextChanged.value || managed.creationMode !== store.input.creationMode ||
      (managed.accountId || "") !== (store.input.creationMode === "social" ? store.input.accountId || "" : "") ||
      managed.contentType !== store.input.contentType;
    return Boolean(expansion.value && expansionContext.value &&
      (expansionContext.value.creationMode !== store.input.creationMode ||
        expansionContext.value.accountId !== store.input.accountId ||
        expansionContext.value.contentType !== store.input.contentType ||
        expansionContext.value.profileVersion !== (store.profile?.profileVersion ?? null)));
  });
  const inputBusy = ref("");
  const querying = ref(false);
  const inspirationLoading = ref(false);
  const route = useRoute();
  const shellSessionSource = inject<MaybeRef<{
    authenticated?: boolean;
    permissions?: string[];
  } | null> | null>("shellSession", null);
  const shellSession = computed(() => unref(shellSessionSource));
  const canSaveAccountPreferences = computed(() => Boolean(shellSession?.value?.permissions?.includes("account.manage")));
  const accountPreferencePreview = ref<{
    snapshot: AccountProfileSnapshot;
    changes: AccountPreferenceChange[];
    inputSignature: string;
    epoch: number;
    identity: string;
    resetVersion: number;
  } | null>(null);
  const selectedSubscription = ref<{ itemId: string; title: string } | null>(null);
  const subscriptionRequirements = ref("");
  const subscriptionAngle = ref("");
  const inspirationCreationContext = computed<CreativeBriefPreviewPayload | null>(() => {
    if (store.input.creationMode === "social" && (!store.input.accountId || !store.profile
        || store.profile.accountId !== store.input.accountId || store.profile.workspaceId !== options.workspaceId())) return null;
    return {
      workspaceId: options.workspaceId(),
      // 发散只共享创作因子；所选来源另由灵感 Owner 读取，不重复上传其他资料正文。
      input: creativeClone({ ...store.input, sources: [], factDecisions: [], replicaMethod: null }),
      ...(store.input.creationMode === "social" ? {
        expectedIdentityVersion: store.profile!.identityVersion,
        expectedProfileVersion: store.profile!.profileVersion,
      } : {}),
    };
  });
  const subscriptionExpansion = useSubscriptionExpansionRuntime({
    workspaceId: computed(() => options.workspaceId()),
    identity: computed(() => options.identity()),
    authenticated: computed(() => Boolean(shellSession?.value?.authenticated)),
    writable: computed(() => Boolean(shellSession?.value?.permissions?.includes("content.write"))),
    sourceId: computed(() => selectedSubscription.value?.itemId ?? ""),
    creationMode: computed(() => store.input.creationMode),
    accountId: computed(() => store.input.accountId ?? ""),
    contentType: computed(() => store.input.contentType ?? "article"),
    userRequirements: subscriptionRequirements,
    creationContext: inspirationCreationContext,
    beforePrepare: options.beforePrepare,
    onRestoreSource: (itemId, title) => {
      if (!selectedSubscription.value || selectedSubscription.value.itemId === itemId)
        selectedSubscription.value = { itemId, title };
    },
  });
  watch(subscriptionExpansion.candidate, (candidate) => {
    if (candidate) subscriptionAngle.value = candidate.coreViewpoint;
  });
  const hotspotManagedExpansion = useSubscriptionExpansionRuntime({
    sourceKind: "hotspot",
    workspaceId: computed(() => options.workspaceId()),
    identity: computed(() => options.identity()),
    authenticated: computed(() => Boolean(shellSession?.value?.authenticated)),
    writable: computed(() => Boolean(shellSession?.value?.permissions?.includes("content.write"))),
    sourceId: computed(() => selectedHotspot.value?.hotspotItemId ?? ""),
    creationMode: computed(() => store.input.creationMode),
    accountId: computed(() => store.input.accountId ?? ""),
    contentType: computed(() => store.input.contentType ?? "article"),
    userRequirements: computed(() => ""),
    creationContext: inspirationCreationContext,
    beforePrepare: options.beforePrepare,
    onRestoreSource: (itemId, title) => {
      if (!selectedHotspot.value || selectedHotspot.value.hotspotItemId === itemId)
        selectedHotspot.value = { hotspotItemId: itemId, title: title || selectedHotspot.value?.title || "恢复原热点", source: "" };
    },
  });
  watch(hotspotManagedExpansion.snapshot, (value) => {
    if (!value || selectedHotspot.value?.hotspotItemId !== value.hotspotItemId) return;
    expansionPoll.pause();
    expansion.value = {
      sessionId: value.sessionId,
      generationStatus: value.status,
      status: value.status,
      items: value.candidates.map((item) => ({
        sessionItemId: item.candidateId,
        topicTitle: item.angleTitle,
        coreViewpoint: item.coreViewpoint,
        targetAudience: item.audienceHint,
        angleType: item.approach,
        outline: item.outline,
        referenceLinks: item.evidenceRefs,
        riskTips: item.riskNotes,
      })),
    };
    if (value.status === "completed" && !value.candidates.some(
      (item) => String(item.candidateId) === selectedCandidateId.value,
    )) selectedCandidateId.value = String(value.candidates[0]?.candidateId ?? "");
    if (value.status !== "completed") selectedCandidateId.value = "";
    expansionContext.value = {
      creationMode: value.creationMode,
      accountId: value.accountId,
      contentType: value.contentType as CreationContentType,
      profileVersion: null,
    };
  });
  let epoch = 0;
  const directoryQuery = { sequence: 0, controller: new AbortController(), loading: querying };
  const inspirationQueryState = { sequence: 0, controller: new AbortController(), loading: inspirationLoading };
  let accountSuggestionSequence = 0;
  let accountSelection = 0;
  let accountController = new AbortController();
  let platformLoadSequence = 0;
  let accountLoadSequence = 0;
  let expansionPollAttempts = 0;
  function cancelAccountSelection() {
    accountSelection++;
    accountController.abort();
    accountSelectionError.value = "";
    if (inputBusy.value === "读取账号") inputBusy.value = "";
  }
  watch(() => route.query["launchAccountId"], cancelAccountSelection, { flush: "sync" });
  const expansionPoll = useTimeoutPoll(async () => {
    if (hotspotManagedExpansion.snapshot.value) return;
    const sessionId = expansion.value?.sessionId;
    const hotspotId = selectedHotspot.value?.hotspotItemId;
    const original = epoch;
    if (!sessionId || !inspirationOpen.value) return;
    if (++expansionPollAttempts > EXPANSION_POLL_LIMIT) {
      expansionError.value = "方向生成耗时较长，可稍后刷新本轮方向";
      expansionPoll.pause();
      return;
    }
    try {
      const value = normalizeHotspotExpansion(await getHotspotExpansionSession({ sessionId }));
      if (original !== epoch || selectedHotspot.value?.hotspotItemId !== hotspotId || expansion.value?.sessionId !== sessionId) return;
      expansion.value = value;
      if (value.generationStatus === "completed") {
        selectedCandidateId.value = String(value.items[0]?.sessionItemId ?? "");
        expansionPoll.pause();
      } else if (["failed", "canceled", "cancelled", "error", "rate_limited"].includes(value.generationStatus ?? "")) {
        expansionError.value = value.errorMessage || "方向生成未完成，请重新选择热点";
        expansionPoll.pause();
      }
    } catch (error) {
      if (original === epoch) {
        expansionError.value = error instanceof Error ? error.message : "方向读取失败，可稍后刷新";
        expansionPoll.pause();
      }
    }
  }, 4000, { immediate: false });
  watch(inspirationOpen, (open) => {
    if (!open) expansionPoll.pause();
    else if (!hotspotManagedExpansion.snapshot.value && expansion.value?.sessionId &&
      !["completed", "failed", "canceled", "cancelled", "error", "rate_limited"].includes(expansion.value.generationStatus ?? ""))
      expansionPoll.resume();
  });
  async function query(
    action: (signal: AbortSignal, apply: (fn: () => void) => void) => Promise<void>,
    onError?: (message: string) => void,
    state = directoryQuery,
  ) {
    const original = epoch;
    const seq = ++state.sequence;
    state.controller.abort();
    const controller = state.controller = new AbortController();
    state.loading.value = true;
    const current = () => original === epoch && seq === state.sequence;
    try {
      await action(controller.signal, (fn) => {
        if (current()) fn();
      });
    } catch (error) {
      if (current() && !controller.signal.aborted) {
        const message = error instanceof Error ? error.message : "目录读取失败";
        onError?.(message);
        appMessage.error(message);
      }
    } finally {
      if (current()) state.loading.value = false;
    }
  }
  function loadPlatforms(page = 1) {
    const workspaceId = options.workspaceId();
    const request = ++platformLoadSequence;
    platformLoading.value = true;
    platformError.value = "";
    return query(async (signal, apply) => {
      const value = await pageWorkspacePlatforms(
        { workspaceId, page, size: CREATIVE_PLATFORM_PAGE_SIZE, onlyMine: false, query: platformQuery.value },
        signal
      );
      apply(() => {
        platforms.value = value.records;
        platformTotal.value = value.totalCount;
        platformPage.value = page;
      });
    }, (message) => { platformError.value = message; }).finally(() => {
      if (request === platformLoadSequence) platformLoading.value = false;
    });
  }
  function loadAccounts(page = 1, platform = platformKey.value) {
    accountRequestedPage.value = page;
    const workspaceId = options.workspaceId();
    if (!platform) {
      accountLoadSequence++;
      accountLoading.value = false;
      accounts.value = [];
      accountPage.value = 1;
      accountTotal.value = 0;
      accountError.value = "";
      return;
    }
    const request = ++accountLoadSequence;
    accountLoading.value = true;
    accountError.value = "";
    return query(async (signal, apply) => {
      const value = await pagePlatformAccounts(
        { workspaceId, ...(platform ? { platformKey: platform } : {}),
          page, size: CREATIVE_PAGE_SIZE, query: accountQuery.value },
        signal
      );
      apply(() => {
        accounts.value = page > 1
          ? [...accounts.value, ...value.records.filter((item) => !accounts.value.some((old) => old.id === item.id))]
          : value.records;
        accountTotal.value = value.totalCount;
        accountPage.value = page;
        platformKey.value = platform;
      });
    }, (message) => { accountError.value = message; }).finally(() => {
      if (request === accountLoadSequence) accountLoading.value = false;
    });
  }
  function platformKeyFrom(value: unknown): string {
    if (typeof value === "string") return value.trim();
    if (!value || typeof value !== "object") return "";
    const record = value as { platformKey?: unknown; key?: unknown };
    return String(record.platformKey ?? record.key ?? "").trim();
  }
  const selectedPlatformEntry = ref<ReturnType<typeof findPlatformEntry>>(null);
  function resolvePlatformKey(value: unknown): string {
    const key = platformKeyFrom(value);
    const requested = findPlatformEntry(key)?.platformKey ?? key;
    if (!requested) return "";
    const match = platforms.value.find((item) =>
      normalizePlatformKey(item.platformKey) === normalizePlatformKey(requested));
    return match?.platformKey?.trim() || requested;
  }
  function clearSelectedAccount() {
    cancelAccountSelection();
    const hadSelection = Boolean(store.input.accountId || store.input.sceneKey || store.input.contentType
      || store.input.presentationSubtype || store.profile || capability.value);
    if (hadSelection) {
      store.changeInput({ accountId: null, contentType: null, sceneKey: null, presentationSubtype: null });
    }
    store.profile = null;
    capability.value = null;
    selectedAccount.value = null;
    scenePage.value = 1;
  }
  function choosePlatform(value: unknown, preserveSelection = false) {
    if (options.locked() || store.head) return;
    directoryQuery.sequence++;
    directoryQuery.controller.abort();
    querying.value = false;
    platformLoadSequence++;
    platformLoading.value = false;
    accountLoadSequence++;
    accountLoading.value = false;
    accountQuery.value = "";
    const selected = resolvePlatformKey(value);
    selectedPlatformEntry.value = findPlatformEntry(platformKeyFrom(value));
    if (!preserveSelection) clearSelectedAccount();
    if (!selected) {
      platformKey.value = "";
      accounts.value = [];
      accountPage.value = 1;
      accountTotal.value = 0;
      return;
    }
    platformKey.value = selected;
    accounts.value = [];
    accountPage.value = 1;
    accountTotal.value = 0;
    return loadAccounts(1, selected);
  }
  async function chooseAccount(
    value: Pick<PlatformAccountSummary, "id" | "platformName" | "externalIdentityHint">
      & Partial<Pick<PlatformAccountSummary, "platformKey">>,
    launchAccountId?: string
  ): Promise<boolean> {
    // 账号卡片已经来自当前平台目录；选择它不应被平台目录的其他查询状态拦截。
    if (options.locked() || inputBusy.value || store.head) return false;
    const original = epoch;
    const workspaceId = options.workspaceId();
    const identityKey = options.identity();
    const resetVersion = store.resetVersion;
    const currentPlatform = platformKey.value;
    const requestedPlatform = resolvePlatformKey(value.platformKey || currentPlatform);
    if (requestedPlatform) {
      platformKey.value = requestedPlatform;
      if (normalizePlatformKey(currentPlatform) !== normalizePlatformKey(requestedPlatform)) {
        accounts.value = [];
        accountPage.value = 1;
        accountTotal.value = 0;
      }
    }
    accountController.abort();
    accountController = new AbortController();
    const signal = accountController.signal;
    const request = ++accountSelection;
    const isCurrent = () => original === epoch && request === accountSelection && !signal.aborted
      && workspaceId === options.workspaceId() && identityKey === options.identity()
      && resetVersion === store.resetVersion && !options.locked() && !store.head
      && (!launchAccountId || (route.query["launchAccountId"] === launchAccountId
        && store.input.creationMode === "social" && !store.brief && !store.input.accountId));
    inputBusy.value = "读取账号";
    accountSelectionError.value = "";
    try {
      const identity = await getPlatformAccountIdentity({ workspaceId, accountId: value.id }, signal);
      if (!isCurrent()) return false;
      const profile = await getAccountProfileSnapshot({ workspaceId, accountId: value.id }, signal);
      if (!isCurrent()) return false;
      if (identity.id !== value.id || identity.workspaceId !== workspaceId
          || profile.accountId !== value.id || profile.workspaceId !== workspaceId
          || identity.identityVersion !== profile.identityVersion) {
        throw new Error("账号已更新，请重新选择");
      }
      const current = await getPublishCapability({
        workspaceId,
        accountId: value.id,
        page: 1,
        size: CREATIVE_CAPABILITY_PAGE_SIZE,
      }, signal);
      if (!isCurrent()) return false;
      const identityPlatform = resolvePlatformKey(identity.platformKey);
      if (identityPlatform) platformKey.value = identityPlatform;
      selectedAccount.value = identity;
      store.profile = profile;
      const switched = store.input.accountId != null && store.input.accountId !== value.id;
      if (switched) { articleRequirements = {}; imageRequirements = {}; }
      store.changeInput({ accountId: value.id, sceneKey: null, presentationSubtype: null,
        ...(switched ? { requirements: store.input.requirements?.requestTranscript == null ? {} : { requestTranscript: store.input.requirements.requestTranscript } } : {}) });
      capability.value = current;
      normalizeSocialCapability(current);
      inputBusy.value = "";
      const entry = selectedPlatformEntry.value;
      if (entry?.contentType && resolvePlatformKey(entry.key) === identityPlatform) {
        changeContentType(entry.contentType);
        if (entry.sceneKey) chooseScene(entry.sceneKey);
      }
      scenePage.value = 1;
      return true;
    } catch (error) {
      if (isCurrent()) {
        accountSelectionError.value = error instanceof Error ? error.message : "账号读取失败";
        appMessage.error(accountSelectionError.value);
      }
      return false;
    } finally {
      if (request === accountSelection) inputBusy.value = "";
    }
  }
  async function chooseRecommendedAccount(value: CreationAccountSuggestion) {
    if (options.locked() || inputBusy.value || store.head) return false;
    return chooseAccount({ id: value.accountId, platformKey: value.platformKey,
      platformName: value.platformName, externalIdentityHint: "" });
  }
  /** 启动器账号 ID 仅为待核验预选；沿用手动选择的身份、画像与场景读取。 */
  async function prefillLaunchAccount(accountId: string) {
    if (options.locked() || inputBusy.value || store.head || store.brief
        || store.input.creationMode !== "social" || store.input.accountId
        || route.query["launchAccountId"] !== accountId) return false;
    return chooseAccount({ id: accountId, platformName: "", externalIdentityHint: "" }, accountId);
  }
  function loadScenes(page = 1) {
    const accountId = store.input.accountId;
    if (!accountId) return;
    return query(async (signal, apply) => {
      const current = await getPublishCapability(
        { workspaceId: options.workspaceId(), accountId, page, size: CREATIVE_CAPABILITY_PAGE_SIZE },
        signal
      );
      apply(() => {
        capability.value = current;
        normalizeSocialCapability(current);
        scenePage.value = page;
      });
    });
  }

  /** 生产形式与发送场景分开；只清理失效的显式场景，不替用户选择发送目标。 */
  function normalizeSocialCapability(directory: PublishCapabilityDetail) {
    if (store.input.creationMode !== "social") return;
    const availableTypes = creativePreparationContentTypes(directory);
    const currentType = store.input.contentType ?? null;
    const validType = currentType && availableTypes.includes(currentType) ? currentType : null;
    const currentScene = directory.records.find((scene) => scene.sceneKey === store.input.sceneKey);
    const validScene = validType && currentScene && validType === currentScene.contentType
        && creativeSceneSelectable(currentScene, directory)
      ? currentScene : null;
    if (validType !== currentType || (validScene?.sceneKey ?? null) !== (store.input.sceneKey ?? null)) {
      store.changeInput({
        contentType: validType,
        sceneKey: validScene?.sceneKey ?? null,
        presentationSubtype: validScene?.presentationSubtype
          ?? (validType === "image" ? "imageGallery" : null),
      });
    }
  }
  function chooseScene(value: unknown) {
    if (options.locked() || inputBusy.value || store.head) return;
    if (value == null || value === "") {
      store.changeInput({ sceneKey: null, presentationSubtype: store.input.contentType === "image" ? "imageGallery" : null });
      return;
    }
    const scene = capability.value?.records.find((item) => item.sceneKey === value);
    if (!scene || scene.contentType !== store.input.contentType
        || !creativeSceneSelectable(scene, capability.value)) return;
    store.changeInput({
      sceneKey: scene.sceneKey,
      presentationSubtype: scene.presentationSubtype,
      ...(scene.contentType === "article" ? { requirements: withoutImageRequirements() } : {}),
    });
  }
  function withoutImageRequirements(): CreativeRequirements {
    const { widthPx: _widthPx, heightPx: _heightPx, imageCount: _imageCount, galleryPlan: _galleryPlan, ...shared } =
      store.input.requirements ?? {};
    return shared;
  }
  function changeContentType(value: unknown) {
    if (options.locked() || inputBusy.value || store.head || (value !== "article" && value !== "image")) return;
    if (store.input.creationMode === "social"
      && !creativePreparationContentTypes(capability.value).includes(value as CreationContentType)) return;
    if (store.input.contentType === "image" && value === "article") {
      const current = store.input.requirements;
      imageRequirements = { widthPx: current?.widthPx ?? null, heightPx: current?.heightPx ?? null,
        imageCount: current?.imageCount ?? null, galleryPlan: current?.galleryPlan ?? null };
    }
    if (store.input.contentType === 'article' && value === 'image') {
      const current = store.input.requirements;
      articleRequirements = { targetWords: current?.targetWords ?? null, paragraphCount: current?.paragraphCount ?? null, writingStyle: current?.writingStyle ?? null, articleImageCount: current?.articleImageCount ?? null };
    }
    const imageInput = { ...store.input.requirements, ...imageRequirements };
    delete imageInput.targetWords;
    delete imageInput.articleImageCount;
    delete imageInput.paragraphCount;
    delete imageInput.writingStyle;
    store.changeInput({
      contentType: value as CreationContentType,
      sceneKey: null,
      presentationSubtype: value === "image" ? "imageGallery" : null,
      ...(value === "article" ? { requirements: { ...withoutImageRequirements(), ...(store.input.contentType === 'image' ? articleRequirements : {}) } } : {}),
      ...(value === "image" && store.input.contentType !== "image"
        ? { requirements: imageInput } : {}),
    });
  }
  function changeMode(value: unknown) {
    if (options.locked() || inputBusy.value || store.head || (value !== "general" && value !== "social")) return;
    const creationMode = value as "general" | "social";
    store.changeInput({
      creationMode,
      accountId: null,
      sceneKey: null,
      creationMethod: creationMode === "social" ? null : store.input.creationMethod ?? "independent",
      contentType: creationMode === "social" ? null : store.input.contentType ?? "article",
      presentationSubtype: creationMode === "social"
        ? null
        : (store.input.contentType ?? "article") === "image" ? "imageGallery" : null,
    });
    store.profile = null;
    capability.value = null;
    selectedAccount.value = null;
    accountSelectionError.value = "";
  }
  watch(
    () => [options.identity(), options.workspaceId(), store.resetVersion,
      store.input.creationMode, options.locked(), store.head?.contentItemId] as const,
    ([identityKey, workspaceId, , mode, locked, itemId]) => {
      if (identityKey && workspaceId && mode === "social" && !locked && !itemId)
        void loadPlatforms(1);
    },
    { immediate: true, flush: "post" }
  );
  function changeMethod(value: unknown) {
    if (options.locked() || inputBusy.value || store.input.entry === "inspiration") return;
    const methods: CreationMethod[] = ["inspiration", "replica", "material", "independent"];
    if (methods.includes(value as CreationMethod)) store.changeInput({ creationMethod: value as CreationMethod });
  }
  function changeRequirement(field: keyof CreativeRequirements, value: string | null) {
    if (options.locked() || inputBusy.value) return;
    store.changeInput({ requirements: { ...store.input.requirements, [field]: value } });
  }
  function changeBooleanRequirement(field: "requestTranscript", value: boolean) {
    if (options.locked() || inputBusy.value) return;
    store.changeInput({ requirements: { ...store.input.requirements, [field]: value } });
  }
  function changeRequirementList(
    field: "topics" | "avoidTerms" | "mustPreserve",
    value: string | null,
  ) {
    if (options.locked() || inputBusy.value) return;
    const items = value == null
      ? null
      : value.split(/\r?\n|[,，]/).map((item) => item.trim()).filter(Boolean);
    store.changeInput({ requirements: { ...store.input.requirements, [field]: items } });
  }
  function changeSourceRole(index: number, value: unknown) {
    if (options.locked() || inputBusy.value || value !== "" && !isCreativeSourceRole(value)) return;
    const source = store.input.sources?.[index];
    if (!source || !["material", "text"].includes(source.kind)) return;
    const role = value === "" ? null : value;
    if ((source.role ?? null) === role) return;
    store.changeInput({ sources: store.input.sources!.map((item, position) =>
      position === index ? { ...item, role } : item) });
  }
  /** 查询长期画像的当前版本并展示差异；不写入、不替换 Brief 已采用的画像。 */
  async function prepareAccountPreferences() {
    const adopted = store.profile;
    const accountId = store.input.accountId;
    if (options.locked() || inputBusy.value || !canSaveAccountPreferences.value || !adopted || !accountId
        || adopted.accountId !== accountId || adopted.workspaceId !== options.workspaceId()) return false;
    const original = epoch;
    const identity = options.identity();
    const resetVersion = store.resetVersion;
    const inputSignature = JSON.stringify(store.input);
    const current = () => original === epoch && options.identity() === identity
      && store.resetVersion === resetVersion && options.workspaceId() === adopted.workspaceId
      && JSON.stringify(store.input) === inputSignature && !options.locked();
    inputBusy.value = "查看账号偏好";
    try {
      const snapshot = await getAccountProfileSnapshot({ workspaceId: adopted.workspaceId, accountId });
      if (!current()) return false;
      if (snapshot.accountId !== accountId || snapshot.workspaceId !== adopted.workspaceId
          || snapshot.identityVersion !== adopted.identityVersion) {
        throw new Error("账号身份已变化，请重新选择账号");
      }
      const changes = accountPreferenceChanges(snapshot.profile, store.input.requirements ?? {});
      if (!changes.length) {
        appMessage.info("没有可保存的账号偏好变化");
        return false;
      }
      accountPreferencePreview.value = { snapshot, changes, inputSignature, epoch: original, identity, resetVersion };
      return true;
    } catch (error) {
      if (current()) appMessage.error(error instanceof Error ? error.message : "账号偏好读取失败");
      return false;
    } finally {
      if (original === epoch && inputBusy.value === "查看账号偏好") inputBusy.value = "";
    }
  }
  function closeAccountPreferences() {
    if (inputBusy.value !== "保存账号偏好") accountPreferencePreview.value = null;
  }
  /** 仅保存用户在变更预览中选择的字段，原身份/画像 CAS 不自动换成最新版本重试。 */
  async function saveAccountPreferences(selected: AccountPreferenceField[]) {
    const preview = accountPreferencePreview.value;
    if (!preview || options.locked() || inputBusy.value || !canSaveAccountPreferences.value || !selected.length
        || selected.some((field) => !preview.changes.some((change) => change.field === field))) return false;
    const { snapshot, inputSignature, identity, resetVersion } = preview;
    const current = () => preview.epoch === epoch && identity === options.identity()
      && resetVersion === store.resetVersion && snapshot.workspaceId === options.workspaceId()
      && snapshot.accountId === store.input.accountId && inputSignature === JSON.stringify(store.input);
    if (!current()) { accountPreferencePreview.value = null; return false; }
    inputBusy.value = "保存账号偏好";
    try {
      const result = await saveAccountProfile({
        workspaceId: snapshot.workspaceId,
        accountId: snapshot.accountId,
        expectedIdentityVersion: snapshot.identityVersion,
        expectedProfileVersion: snapshot.profileVersion,
        schemaVersion: snapshot.schemaVersion,
        profile: applyAccountPreferenceChanges(snapshot.profile, preview.changes, selected),
      });
      if (!current()) return false;
      if (result.workspaceId !== snapshot.workspaceId || result.accountId !== snapshot.accountId
          || result.identityVersion !== snapshot.identityVersion) throw new Error("账号身份已变化，请重新读取偏好");
      // 当前编辑缓存供下次明确保存条件使用；已存 Brief/冻结任务中的画像保持原样。
      store.profile = result;
      accountPreferencePreview.value = null;
      appMessage.success("已保存为账号偏好");
      return true;
    } catch (error) {
      if (current()) appMessage.error(error instanceof Error ? error.message : "账号偏好保存失败，请重新查看变更");
      return false;
    } finally {
      if (preview.epoch === epoch && inputBusy.value === "保存账号偏好") inputBusy.value = "";
    }
  }
  watch(() => [options.identity(), options.workspaceId(), store.resetVersion, JSON.stringify(store.input)],
    () => { accountPreferencePreview.value = null; }, { flush: "sync" });
  function chooseImageCanvas(value: unknown) {
    if (options.locked() || inputBusy.value || store.input.contentType !== "image") return;
    if (value === "") {
      store.changeInput({ requirements: { ...store.input.requirements, widthPx: null, heightPx: null } });
      return;
    }
    const selected = imageCanvases.value.find((canvas) => `${canvas.widthPx}x${canvas.heightPx}` === value);
    if (!selected) return;
    store.changeInput({ requirements: {
      ...store.input.requirements, widthPx: selected.widthPx, heightPx: selected.heightPx,
    } });
  }
  watch(
    () => [options.identity(), options.workspaceId(), store.resetVersion, store.input.creationMode,
      store.input.contentType, store.input.accountId, store.input.sceneKey,
      store.brief?.briefId, options.locked(), imageCanvasRefresh.value] as const,
    async ([identityKey, workspaceId, , mode, contentType, accountId, sceneKey, , locked], _previous, onCleanup) => {
      imageCanvases.value = [];
      imageCanvasError.value = "";
      imageCanvasLoading.value = false;
      if (locked || !workspaceId || !identityKey || contentType !== "image"
          || mode === "social" && !accountId) return;
      const request = new AbortController();
      onCleanup(() => request.abort());
      imageCanvasLoading.value = true;
      try {
        const result = await getCreativeImageCanvases({
          workspaceId,
          ...(mode === "social" ? { accountId: accountId!, ...(sceneKey ? { sceneKey } : {}) } : {}),
        }, request.signal);
        if (request.signal.aborted || options.identity() !== identityKey
            || options.workspaceId() !== workspaceId) return;
        imageCanvases.value = result.options;
        if (!result.options.length) imageCanvasError.value =
          mode === "social" && sceneKey ? "当前模型与账号场景没有可直接匹配的生图规格" : "当前没有可用的托管生图规格";
      } catch (error) {
        if (!request.signal.aborted) imageCanvasError.value =
          error instanceof Error ? error.message : "生图规格读取失败，请稍后重试";
      } finally {
        if (!request.signal.aborted) imageCanvasLoading.value = false;
      }
    },
    { immediate: true }
  );
  function refreshImageCanvases() {
    imageCanvasRefresh.value++;
  }
  function addSource(source: CreativeSourceInput) {
    if (options.locked() || inputBusy.value) return false;
    return appendSource(source);
  }
  function appendSource(source: CreativeSourceInput) {
    if ((store.input.sources?.length ?? 0) >= CREATIVE_SOURCE_LIMIT) {
      appMessage.warning("最多选择 20 条来源");
      return false;
    }
    const isMediaSource = source.kind === "material" && Boolean(source.label)
      && CREATIVE_MEDIA_EXTENSIONS.some((extension) => source.label!.toLowerCase().endsWith(extension));
    store.changeInput({
      sources: [...(store.input.sources ?? []), source],
      ...(isMediaSource && store.input.requirements?.requestTranscript == null
        ? { requirements: { ...store.input.requirements, requestTranscript: false } }
        : {}),
    });
    return true;
  }
  function removeSource(index: number) {
    if (options.locked() || inputBusy.value) return;
    store.changeInput({ sources: store.input.sources?.filter((_, position) => position !== index) ?? [] });
  }
  function loadInspiration(next = false) {
    inspirationError.value = "";
    const cursor = next ? inspiration.value : null;
    if (!next) inspiration.value = { items: [], hasMore: false };
    return query(async (signal, apply) => {
      const value = await listCreationSubscriptions(
        {
          workspaceId: options.workspaceId(),
          keyword: inspirationQuery.value,
          inspirationType: inspirationNavigation.value.type === "hotlist"
            ? inspirationNavigation.value.subscriptionType : inspirationNavigation.value.type,
          channelId: inspirationNavigation.value.channelId,
          platformId: inspirationNavigation.value.platformId,
          limit: CREATIVE_PAGE_SIZE,
          cursorFeedTime: cursor?.nextCursorFeedTime,
          cursorItemId: cursor?.nextCursorItemId,
        },
        signal
      );
      apply(() => {
        inspiration.value = next ? { ...value, items: [...inspiration.value.items,
          ...value.items.filter((item) => !inspiration.value.items.some((old) => old.itemId === item.itemId))] } : value;
      });
    }, (message) => { inspirationError.value = message; }, inspirationQueryState);
  }
  function loadHotspots(next = false) {
    inspirationError.value = "";
    const offset = next ? hotspots.value.nextOffset : 0;
    if (!next) hotspots.value = { items: [], hasMore: false, nextOffset: 0 };
    return query(async (_signal, apply) => {
      const value = await listCreationHotspots({
        keyword: inspirationQuery.value,
        industryKey: hotspotIndustry.value,
        channelKey: hotspotChannel.value,
        platformId: inspirationNavigation.value.view === "hotlist" ? inspirationNavigation.value.platformId : undefined,
        offset,
        limit: CREATIVE_PAGE_SIZE,
      });
      apply(() => {
        hotspots.value = next ? { ...value, items: [...hotspots.value.items,
          ...value.items.filter((item) => !hotspots.value.items.some((old) => old.hotspotItemId === item.hotspotItemId))] } : value;
      });
    }, (message) => { inspirationError.value = message; }, inspirationQueryState);
  }
  function navigateInspiration(navigation: InspirationRouteState) {
    if (legacyDirectionSource.value || options.locked() || inputBusy.value) return;
    inspirationNavigation.value = navigation;
    inspirationTab.value = navigation.view === "hotlist" ? "hotspot" : "subscription";
    inspirationQuery.value = "";
    hotspotIndustry.value = "";
    hotspotChannel.value = "";
    selectedHotspot.value = null;
    selectedSubscription.value = null;
    return searchInspiration();
  }
  function chooseInspirationTab(value: "subscription" | "hotspot") {
    if (canRechooseLegacyDirection.value &&
        !(value === "subscription" ? legacyDirectionSource.value?.channelItemId
          : legacyDirectionSource.value?.hotspotItemId)) return;
    if (inspirationTab.value === value) return;
    inspirationTab.value = value;
    if (value === "subscription") void loadInspiration();
    else void loadHotspots();
  }
  function searchInspiration() {
    if (inspirationTab.value === "subscription") return loadInspiration();
    return loadHotspots();
  }
  function openInspiration() {
    if (options.locked() || inputBusy.value || (legacyDirectionSource.value && !canRechooseLegacyDirection.value)
        || (store.head && !canRechooseLegacyDirection.value)) return;
    const legacy = canRechooseLegacyDirection.value ? legacyDirectionSource.value : null;
    if (legacy?.hotspotItemId) {
      selectedHotspot.value = {
        hotspotItemId: legacy.hotspotItemId, title: legacy.label || "原热点", source: "",
      };
    }
    if (legacy?.channelItemId) {
      selectedSubscription.value = { itemId: legacy.channelItemId, title: legacy.label || "原订阅灵感" };
    }
    if (legacy) inspirationTab.value = legacy.channelItemId ? "subscription" : "hotspot";
    else inspirationTab.value = inspirationNavigation.value.view === "hotlist" ? "hotspot" : "subscription";
    inspirationOpen.value = true;
    if (!legacy) {
      void searchInspiration();
      void loadHotspotFilters();
    }
  }
  function chooseHotspot(item: CreationHotspotItem) {
    if (options.locked() || inputBusy.value) return;
    if (canRechooseLegacyDirection.value && item.hotspotItemId !== legacyDirectionSource.value?.hotspotItemId) return;
    expansionPoll.pause();
    selectedHotspot.value = item;
    launchHotspotError.value = "";
    expansion.value = null;
    expansionContext.value = null;
    expansionPollAttempts = 0;
    expansionError.value = "";
    selectedCandidateId.value = "";
    userAngle.value = "";
  }
  async function expandHotspot() {
    const item = selectedHotspot.value;
    if (!item || options.locked() || (store.head && !canRechooseLegacyDirection.value)) return;
    expansionPoll.pause();
    await hotspotManagedExpansion.prepare();
  }
  function refreshExpansion() {
    if (hotspotManagedExpansion.requestId.value) {
      void hotspotManagedExpansion.recover();
      return;
    }
    if (expansion.value?.sessionId && !expansionBusy.value) {
      expansionPollAttempts = 0;
      expansionError.value = "";
      expansionPoll.resume();
    }
  }
  async function uploadFile(event: Event) {
    const element = event.target as HTMLInputElement;
    const file = element.files?.[0];
    element.value = "";
    if (!file || options.locked() || inputBusy.value) return;
    const suffix = file.name.slice(file.name.lastIndexOf(".")).toLowerCase();
    const image = [".png", ".jpg", ".jpeg"].includes(suffix);
    const text = [".txt", ".md", ".markdown", ".csv"].includes(suffix);
    const document = (CREATIVE_DOCUMENT_EXTENSIONS as readonly string[]).includes(suffix);
    const media = (CREATIVE_MEDIA_EXTENSIONS as readonly string[]).includes(suffix);
    const allowed = image || text || document || media;
    const limit = image ? CREATIVE_IMAGE_REFERENCE_BYTES
      : document ? CREATIVE_DOCUMENT_FILE_BYTES
      : media ? CREATIVE_MEDIA_FILE_BYTES
      : CREATIVE_TEXT_FILE_BYTES;
    const imageTypeValid = !image || ["image/png", "image/jpeg"].includes(file.type);
    if (!allowed || file.size <= 0 || file.size > limit || !imageTypeValid) {
      appMessage.warning(
        "请选择可读取的 TXT、Markdown、CSV、PDF、Office、音频或视频资料；图片仅支持 10 MB 以内的 PNG/JPEG",
      );
      return;
    }
    if ((store.input.sources?.length ?? 0) >= CREATIVE_SOURCE_LIMIT) {
      appMessage.warning("最多选择 20 条来源");
      return;
    }
    if (image && store.input.sources?.some((source) =>
      source.kind === "material" && /\.(png|jpg|jpeg)$/i.test(source.label || ""))) {
      appMessage.warning("本次最多使用一张参考图，请先移除已有图片再上传");
      return;
    }
    const original = epoch;
    inputBusy.value = "上传资料";
    try {
      const value = await uploadCreationFile(options.workspaceId(), file);
      if (epoch !== original) return;
      appendSource({ kind: "material", materialStorageKey: value.storageKey, label: file.name,
        role: image ? "visualReference" : null });
    } catch (error) {
      if (epoch === original) appMessage.error(error instanceof Error ? error.message : "上传未完成，请核对后再上传");
    } finally {
      if (epoch === original) inputBusy.value = "";
    }
  }
  let handledLaunchHotspot = "";
  watch(
    () => [route.query["launchHotspotItemId"], route.query["launchHotspotAngle"],
      store.resetVersion, store.input.creationMethod,
      store.brief?.briefId, store.head?.contentItemId, options.identity(), options.locked()] as const,
    async ([, , , method, briefId, itemId, , locked], _previous, onCleanup) => {
      const preset = readCreationLaunchPreset(route.query);
      const hotspotItemId = preset?.hotspotItemId;
      if (!hotspotItemId || method !== "inspiration" || briefId || itemId || locked) return;
      const launchKey = `${options.identity()}:${store.resetVersion}:${hotspotItemId}:${preset?.hotspotAngle ?? ""}`;
      if (handledLaunchHotspot === launchKey) return;
      handledLaunchHotspot = launchKey;
      let canceled = false;
      onCleanup(() => {
        canceled = true;
        if (handledLaunchHotspot === launchKey && !selectedHotspot.value) handledLaunchHotspot = "";
      });
      inspirationTab.value = "hotspot";
      inspirationOpen.value = true;
      launchHotspotLoading.value = true;
      launchHotspotError.value = "";
      try {
        const item = await readCreationHotspot(hotspotItemId);
        if (canceled || options.locked() || store.brief || store.head
            || selectedHotspot.value && selectedHotspot.value.hotspotItemId !== hotspotItemId) return;
        if (!item) throw new Error("原热点身份不匹配");
        selectedHotspot.value = item;
        if (!userAngle.value && preset?.hotspotAngle) userAngle.value = preset.hotspotAngle;
      } catch {
        if (!canceled && !selectedHotspot.value) launchHotspotError.value = "原热点暂不可读取，请搜索选择其他热点";
      } finally {
        if (!canceled) launchHotspotLoading.value = false;
      }
    },
    { immediate: true, flush: "post" }
  );
  watch(
    () => [options.identity(), options.workspaceId(), store.resetVersion],
    () => {
      imageRequirements = {};
      articleRequirements = {};
      cancelAccountSelection();
      epoch++;
      for (const state of [directoryQuery, inspirationQueryState]) {
        state.sequence++;
        state.controller.abort();
        state.loading.value = false;
      }
      platforms.value = [];
      platformError.value = "";
      accounts.value = [];
      accountError.value = "";
      capability.value = null;
      imageCanvases.value = [];
      imageCanvasError.value = "";
      imageCanvasLoading.value = false;
      selectedAccount.value = null;
      inspiration.value = { items: [], hasMore: false };
      hotspots.value = { items: [], hasMore: false, nextOffset: 0 };
      inspirationTab.value = "hotspot";
      inspirationNavigation.value = { type: "hotlist", view: "hotlist" };
      inspirationQuery.value = "";
      hotspotIndustry.value = "";
      hotspotChannel.value = "";
      expansionPoll.pause();
      selectedHotspot.value = null;
      launchHotspotLoading.value = false;
      launchHotspotError.value = "";
      selectedSubscription.value = null;
      subscriptionRequirements.value = "";
      subscriptionAngle.value = "";
      expansion.value = null;
      expansionContext.value = null;
      expansionPollAttempts = 0;
      selectedCandidateId.value = "";
      userAngle.value = "";
      expansionError.value = "";
      expansionBusy.value = false;
      accountSuggestions.value = [];
      accountSuggestionError.value = "";
      accountSuggestionSequence++;
      inspirationOpen.value = false;
      const originalItem = String(route.query["subscriptionExpansionItemId"] ?? "");
      if (String(route.query["subscriptionExpansionWorkspaceId"] ?? "") === options.workspaceId()
          && route.query["subscriptionExpansionRequestId"] && /^[1-9]\d*$/.test(originalItem)
          && !store.head && store.input.creationMethod === "inspiration") {
        selectedSubscription.value = { itemId: originalItem, title: "恢复原订阅灵感" };
        inspirationTab.value = "subscription";
        inspirationOpen.value = true;
      }
      const originalHotspot = String(route.query["hotspotManagedExpansionItemId"] ?? "");
      if (String(route.query["hotspotManagedExpansionWorkspaceId"] ?? "") === options.workspaceId()
          && route.query["hotspotManagedExpansionRequestId"] && /^[1-9]\d*$/.test(originalHotspot)
          && !store.head && store.input.creationMethod === "inspiration") {
        selectedHotspot.value = { hotspotItemId: originalHotspot, title: "恢复原热点", source: "" };
        inspirationTab.value = "hotspot";
        inspirationOpen.value = true;
      }
      inputBusy.value = "";
      querying.value = false;
      platformKey.value = "";
      selectedPlatformEntry.value = null;
      platformLoadSequence++;
      platformLoading.value = false;
      platformPage.value = 1;
      platformTotal.value = 0;
      accountPage.value = 1;
      accountTotal.value = 0;
      accountLoadSequence++;
      accountLoading.value = false;
      scenePage.value = 1;
      platformQuery.value = "";
      accountQuery.value = "";
      inspirationQuery.value = "";
      inspirationError.value = "";
    },
    { flush: "sync" }
  );
  watch(
    () => [options.workspaceId(), options.identity(), store.resetVersion, store.input.accountId] as const,
    async ([workspaceId, identityKey, , accountId], _previous, onCleanup) => {
      if (selectedAccount.value?.id === accountId && selectedAccount.value?.workspaceId === workspaceId) return;
      selectedAccount.value = null;
      if (!accountId) return;
      capability.value = null;
      platformKey.value = "";
      const lookup = new AbortController();
      onCleanup(() => lookup.abort());
      const original = epoch;
      const isCurrent = () => original === epoch && !lookup.signal.aborted
        && workspaceId === options.workspaceId() && identityKey === options.identity()
        && accountId === store.input.accountId;
      try {
        const value = await getPlatformAccountIdentity(
          { workspaceId, accountId },
          lookup.signal
        );
        if (!isCurrent() || value.id !== accountId || value.workspaceId !== workspaceId) return;
        selectedAccount.value = value;
        platformKey.value = resolvePlatformKey(value.platformKey);
        const current = await getPublishCapability(
          { workspaceId, accountId, page: 1, size: CREATIVE_CAPABILITY_PAGE_SIZE },
          lookup.signal
        );
        if (!isCurrent()) return;
        // 恢复只补当前可选能力，已保存的输入、场景和画像仍按原快照回显。
        capability.value = current;
        scenePage.value = 1;
      } catch {
        // 目录读取失败不重取或替换已保存的输入和画像。
      }
    },
    { immediate: true }
  );
  watch(
    () => [options.identity(), store.input.creationMode, store.input.accountId,
      JSON.stringify(store.input.sources ?? [])] as const,
    async () => {
      const request = ++accountSuggestionSequence;
      const original = epoch;
      accountSuggestions.value = [];
      accountSuggestionError.value = "";
      if (store.input.creationMode !== "social" || store.input.accountId || store.head) return;
      const source = store.input.sources?.find((item) => item.kind === "inspiration"
        && (item.channelItemId || item.hotspotItemId));
      if (!source) return;
      const sourceId = source.channelItemId || source.hotspotItemId;
      if (!sourceId) return;
      try {
        const values = await recommendCreationAccounts({
          workspaceId: options.workspaceId(),
          ...(source.channelItemId ? { channelItemId: sourceId } : { hotspotItemId: sourceId }),
        });
        if (original === epoch && request === accountSuggestionSequence) accountSuggestions.value = values;
      } catch (error) {
        if (original === epoch && request === accountSuggestionSequence) {
          accountSuggestionError.value = error instanceof Error ? error.message : "账号推荐暂不可用";
        }
      }
    },
    { immediate: true }
  );
  onBeforeUnmount(() => {
    expansionPoll.pause();
    cancelAccountSelection();
    epoch++;
    accountSuggestionSequence++;
    for (const state of [directoryQuery, inspirationQueryState]) {
      state.sequence++;
      state.controller.abort();
    }
    platformLoadSequence++;
    accountLoadSequence++;
    platformLoading.value = false;
    accountLoading.value = false;
  });
  return {
    accountRequestedPage,
    inspirationError,
    inspirationLoading,
    hasMediaSource,
    legacyDirectionSource,
    canRechooseLegacyDirection,
    platforms,
    platformPage,
    platformTotal,
    platformQuery,
    platformKey,
    platformError,
    accounts,
    accountPage,
    accountTotal,
    accountQuery,
    accountError,
    selectedName,
    selectedAccount,
    accountSelectionError,
    capability,
    scenePage,
    imageCanvases,
    imageCanvasLoading,
    imageCanvasError,
    refreshImageCanvases,
    inspirationQuery,
    inspirationNavigation,
    navigateInspiration,
    hotspotFilters,
    hotspotFilterError,
    hotspotIndustry,
    hotspotChannel,
    loadHotspotFilters,
    filterHotspots,
    inspirationTab,
    inspiration,
    hotspots,
    accountSuggestions,
    accountSuggestionError,
    inspirationOpen,
    selectedHotspot,
    launchHotspotLoading,
    launchHotspotError,
    selectedSubscription,
    subscriptionRequirements,
    subscriptionAngle,
    subscriptionExpansion,
    hotspotManagedExpansion,
    expansion,
    expansionContextChanged,
    expansionBusy,
    expansionError,
    selectedCandidateId,
    userAngle,
    inputBusy,
    querying,
    platformLoading,
    accountLoading,
    loadPlatforms,
    loadAccounts,
    choosePlatform,
    chooseAccount,
    prefillLaunchAccount,
    chooseRecommendedAccount,
    loadScenes,
    chooseScene,
    changeContentType,
    changeMode,
    changeMethod,
    changeRequirement,
    changeBooleanRequirement,
    changeRequirementList,
    saveAccountPreferences,
    prepareAccountPreferences,
    closeAccountPreferences,
    accountPreferencePreview,
    canSaveAccountPreferences,
    changeSourceRole,
    chooseImageCanvas,
    addSource,
    removeSource,
    loadInspiration,
    loadHotspots,
    chooseInspirationTab,
    searchInspiration,
    openInspiration,
    chooseHotspot,
    expandHotspot,
    refreshExpansion,
    uploadFile,
  };
}
