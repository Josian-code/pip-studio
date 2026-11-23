import { computed, reactive, ref, unref, watch } from "vue";

import { switchAccount as switchActiveAccount } from "@/features/account";
import {
  buildCommandIdempotencyKey,
  commandJson,
  createCommand,
  resolveCommandContext,
} from "@/features/execution/command";
import { getArticleEditorPayload } from "@/features/content/editor";
import { getHotspots as fetchHotspots } from "@/features/inspiration/hotspot";
import { cancelTask } from "@/features/execution/task";

import { renderHostedWorkbenchPreview, useWriterWorkbenchHost } from "./writerWorkbenchHost";

import { ARTICLE_GENERATION_TASK_TYPE, HOTSPOT_PAGE_SIZE, WORD_COUNT_OPTIONS } from "../../config";
import { getArticleNewContext, streamArticleGeneration } from "../../api";
import { buildStickerCreatorQuery } from "../../lib/creatorNavigation";
import { extractHtmlTitle, separateLeadingTitleFromContent } from "../../lib/contentTitle";
import { blankDraftTitle, normalizeManualDraftTitle } from "../../lib/draftTitle";
import {
  appendHotspotExpansionCreationFormData,
  applyHotspotExpansionCreationContext,
  normalizeHotspotExpansionCreationContext,
} from "../../lib/hotspotExpansionCreationContext";
import {
  appendUniqueHotspots,
  buildHotspotSelectOptions,
  findHotspotByIdentity as findHotspotByIdentityFromList,
  normalizeHotspotPagination,
} from "../../lib/hotspotOptions";
import { normalizeTailBoolean, normalizeTailRiskMode, tailConfigFromAccount } from "../../lib/tailConfig";
import type {
  AccountLike,
  ArticleComposerActionsOptions,
  ArticleComposerFormField,
  ArticleCreationDerivedStateOptions,
  ArticleCreationFlowOptions,
  ArticleCreationStateOptions,
  ArticleDraftData,
  ArticleDraftLoaderOptions,
  ArticleFormState,
  ArticlePayloadState,
  ArticleRuntimeRecord,
  ArticleSourcePayload,
  ArticleStreamState,
  HotspotIdentity,
  HotspotLike,
  HotspotListPayload,
  HotspotPaginationInput,
  HotspotSelectorOptions,
  NotifyApi,
  SyncCompletedStreamOptions,
  UploadFileLike,
} from "./articleCreationRuntimeTypes";

function errorMessage(error: unknown, fallback: string): string {
  const message = error && typeof error === "object" ? (error as { message?: unknown }).message : "";
  return String(message || fallback);
}

function redirectTo(error: unknown): string {
  const value = error && typeof error === "object" ? (error as { redirectTo?: unknown }).redirectTo : "";
  return String(value || "");
}

function isAbortError(error: unknown): boolean {
  const name = error && typeof error === "object" ? (error as { name?: unknown }).name : "";
  return name === "AbortError";
}

function asRecord(value: unknown): ArticleRuntimeRecord {
  return value && typeof value === "object" ? (value as ArticleRuntimeRecord) : {};
}

function asArticleDraftData(value: unknown): ArticleDraftData {
  return asRecord(value) as ArticleDraftData;
}

type RequiredDefined<T> = {
  [Key in keyof T]-?: NonNullable<T[Key]>;
};

function currentHotspotTitle(hotspot: HotspotLike | null | undefined, fallback = ""): string {
  return String(hotspot?.displayTitle || hotspot?.translatedTitle || hotspot?.title || fallback);
}

function appendHotspotFormData(
  formData: FormData,
  hotspot: HotspotLike | null | undefined,
  form: ArticleFormState
) {
  formData.append("hotspotId", String(hotspot?.id || form.hotspotId || ""));
  formData.append("hotspotSource", String(hotspot?.source || ""));
  formData.append("hotspotUrl", String(hotspot?.url || ""));
  formData.append("hotspotSummary", String(hotspot?.summary || ""));
  formData.append("hotspotPublishedAt", String(hotspot?.timeLabel || ""));
  formData.append("hotspotTags", (hotspot?.tags || []).join(","));
}

function initialPayloadState(): ArticlePayloadState {
  return {
    account: null,
    accounts: [],
    hotspots: [],
    themes: [],
    styles: [],
    systemTemplates: [],
    learnedTemplates: [],
    draftQuota: null,
  };
}

function initialArticleFormState(): ArticleFormState {
  return {
    sourceType: "hotspot",
    hotspotId: "",
    hotspotTitle: "",
    customTitle: "",
    contentForm: "",
    coreViewpoint: "",
    outline: "",
    referenceLinks: "",
    riskTips: "",
    targetAccountId: "",
    targetPlatformKey: "",
    sourceUrl: "",
    sourceExcerptManual: "",
    keywords: "",
    themeName: "professional-clean",
    templateKind: "system_theme",
    templateKey: "professional-clean",
    templateLabel: "",
    contentFormat: "html",
    wordCountRange: "2000-3000",
    runQualityCheck: true,
    followEnabled: false,
    riskMode: "auto",
    followText: "",
    riskText: "",
  };
}

function initialStreamState(contentFormat: unknown = "html"): ArticleStreamState {
  const normalizedContentFormat = (contentFormat || "html") as string;
  return {
    active: false,
    completed: false,
    failed: false,
    commandId: null,
    commandError: "",
    taskId: null,
    articleId: null,
    articleTitle: "",
    contentFormat: normalizedContentFormat,
    status: "idle",
    stage: "queued",
    message: "",
    markdown: "",
    previewDoc: "",
    previewLoading: false,
    qualityLabel: "",
    qualitySource: "",
    qualityMode: "",
    compositeScore: null,
    qualitySections: [],
    qualityParagraphs: [],
    qualityDistribution: null,
    qualityHumanizer: null,
    contentPlan: null,
    inlineImages: null,
    inlineImagesTaskId: null,
    persistedMarkdown: "",
    persistedTitle: "",
    persistedContentFormat: normalizedContentFormat,
    rawContent: "",
    firstTextReceived: false,
    controller: null,
  };
}

function routeScalar(value: unknown): string {
  if (Array.isArray(value)) return String(value[0] || "").trim();
  return String(value || "").trim();
}

export function resetArticleStreamState(stream: ArticleRuntimeRecord | null | undefined, contentFormat = "html") {
  if (!stream) return;
  Object.assign(stream, initialStreamState(contentFormat));
}

export function useArticleCreationState(options: ArticleCreationStateOptions = {}) {
  const hotspotPageSize = Math.max(1, Number(options.hotspotPageSize) || HOTSPOT_PAGE_SIZE);
  return {
    form: reactive(initialArticleFormState()),
    hotspotLoadingMore: ref(false),
    hotspotPageSize,
    hotspotPagination: reactive({
      limit: hotspotPageSize,
      offset: 0,
      total: 0,
      nextOffset: 0,
      hasMore: false,
    }),
    payload: reactive(initialPayloadState()),
    selectedAccountId: ref(null),
    stream: reactive(initialStreamState(options.contentFormat || "html")),
  };
}

export function useArticleCreationDerivedState(options: ArticleCreationDerivedStateOptions = {}) {
  const payload = options.payload;
  const form = options.form;
  const shellSession = options.shellSession;
  const wordCountOptions = options.wordCountOptions || WORD_COUNT_OPTIONS;

  const selectedWordCountLabel = computed(
    () => wordCountOptions.find((item) => item.value === form?.wordCountRange)?.label || "2000-3000"
  );
  const accountOptions = computed(() => {
    const sessionValue = shellSession ? unref(shellSession) : null;
    const rows =
      Array.isArray(sessionValue?.accounts) && sessionValue.accounts.length
        ? sessionValue.accounts
        : payload?.accounts || [];
    if (rows.length) {
      return rows.map((item) => ({
        label: item.name || "未命名账号",
        value: item.id,
      }));
    }
    return payload?.account?.id ? [{ label: payload.account.name || "当前账号", value: payload.account.id }] : [];
  });

  function applyTailChoicesFromAccount(
    account: AccountLike | null | undefined,
    sourcePayload: ArticleSourcePayload | null = null
  ) {
    if (!form) return;
    const config = tailConfigFromAccount(account || null);
    form.followEnabled = sourcePayload
      ? normalizeTailBoolean(sourcePayload.followEnabled, config.followEnabled)
      : Boolean(config.followEnabled);
    form.riskMode = sourcePayload
      ? normalizeTailRiskMode(sourcePayload.riskMode, config.riskMode)
      : normalizeTailRiskMode(config.riskMode, "auto");
    form.followText = sourcePayload?.followText || "";
    form.riskText = sourcePayload?.riskText || "";
  }

  return {
    accountOptions,
    applyTailChoicesFromAccount,
    selectedWordCountLabel,
  };
}

export function useHotspotSelector(options: HotspotSelectorOptions = {}) {
  const payload = options.payload;
  const form = options.form;
  const pagination = options.pagination;
  const loadingMore = options.loadingMore;
  const getHotspots = options.getHotspots || fetchHotspots;
  const notify: NotifyApi = options.notify || {};
  const pageSize = Math.max(1, Number(options.pageSize) || 10);

  const selectedHotspot = computed(() =>
    findHotspotByIdentityFromList(payload?.hotspots || [], {
      id: form?.hotspotId,
      title: form?.hotspotTitle,
    })
  );
  const hotspotSelectOptions = computed(() => buildHotspotSelectOptions(payload?.hotspots || []));

  function findHotspotByIdentity({ id = "", title = "" }: HotspotIdentity = {}) {
    return findHotspotByIdentityFromList(payload?.hotspots || [], { id, title });
  }

  function applyHotspotSelection({ id = "", title = "" }: HotspotIdentity = {}) {
    if (!form) return;
    const matched = findHotspotByIdentity({ id, title });
    if (matched) {
      form.hotspotId = String(matched.id || "");
      form.hotspotTitle = String(matched.title || matched.displayTitle || matched.translatedTitle || "");
      return;
    }
    form.hotspotId = String(id || "");
    form.hotspotTitle = String(title || "");
  }

  function handleHotspotChange(value: unknown) {
    applyHotspotSelection({ id: value });
  }

  function normalizePagination(raw: HotspotPaginationInput, loadedCount = 0) {
    return normalizeHotspotPagination(raw, loadedCount, pageSize);
  }

  function applyHotspotPagination(raw: HotspotPaginationInput, loadedCount = payload?.hotspots?.length || 0) {
    if (!pagination) return;
    Object.assign(pagination, normalizePagination(raw, loadedCount));
  }

  function appendHotspots(items: HotspotLike[] = []) {
    appendUniqueHotspots(payload?.hotspots || [], items);
  }

  async function loadInitialHotspots() {
    if (!payload || !pagination) return null;
    const data = await getHotspots({
      limit: pageSize,
      offset: 0,
    });
    if (payload) {
      payload.hotspots = data.items || [];
    }
    applyHotspotPagination(data.pagination || {}, payload?.hotspots?.length || 0);
    return data;
  }

  async function loadMoreHotspots() {
    if (!payload || !pagination || !loadingMore || loadingMore.value || !pagination.hasMore) return;
    loadingMore.value = true;
    try {
      const data = await getHotspots({
        limit: pageSize,
        offset: pagination.nextOffset || payload?.hotspots?.length || 0,
      });
      appendHotspots(data.items || []);
      applyHotspotPagination(data.pagination || {}, payload?.hotspots?.length || 0);
    } catch (error) {
      notify.error?.(errorMessage(error, "热点加载失败"));
    } finally {
      loadingMore.value = false;
    }
  }

  function handleHotspotDropdownScroll(
    event: { target?: { clientHeight: number; scrollHeight: number; scrollTop: number } } | null | undefined
  ) {
    const target = event?.target;
    if (!target || !pagination?.hasMore) return;
    if (target.scrollTop + target.clientHeight >= target.scrollHeight - 24) {
      loadMoreHotspots();
    }
  }

  return {
    applyHotspotPagination,
    applyHotspotSelection,
    appendHotspots,
    findHotspotByIdentity,
    handleHotspotChange,
    handleHotspotDropdownScroll,
    loadInitialHotspots,
    hotspotSelectOptions,
    loadMoreHotspots,
    normalizePagination,
    selectedHotspot,
  };
}

export function useArticleDraftLoader(options: ArticleDraftLoaderOptions = {}) {
  const host = useWriterWorkbenchHost();
  const {
    route,
    router,
    payload,
    form,
    stream,
    loading,
    selectedAccountId,
    editingArticleId,
    resetStream,
    normalizeHtmlSource,
    applyQualityPayload,
    resetPreviewHistory,
    clearPreviewSelectionState,
    incrementStreamEditorRenderVersion,
    applyHotspotPagination,
    applyHotspotSelection,
    loadInitialHotspots,
    applyTailChoicesFromAccount,
    ensureTemplateSelection,
    updateInlineImagesState,
    startInlineImagesPolling,
    refreshShellSession,
    notify,
  } = options as RequiredDefined<ArticleDraftLoaderOptions>;

  function hydrateExistingDraft(data: ArticleDraftData, options: { forceEditorRefresh?: boolean } = {}) {
    const article = data.article || {};
    const sourcePayload = article.sourcePayload || {};
    const sourceType = article.sourceType || "title";
    const displayArticleTitle = sourceType === "manual" ? normalizeManualDraftTitle(article) : article.title || "";
    const inlineImageTask = [...(data.articleTasks || [])]
      .reverse()
      .find((item) => item.type === ARTICLE_GENERATION_TASK_TYPE.inlineImages);
    const inlineImages = inlineImageTask?.output?.inlineImages || null;
    const contentFormat =
      sourcePayload.contentFormat || (String(article.htmlContent || "").trim() ? "html" : "markdown");
    const normalizedDraft =
      contentFormat === "html"
        ? {
            title: displayArticleTitle || extractHtmlTitle(article.htmlContent || "", "") || "",
            body: normalizeHtmlSource(article.htmlContent || "", displayArticleTitle || ""),
          }
        : separateLeadingTitleFromContent(article.markdownContent || "", contentFormat, displayArticleTitle || "");
    payload.account = data.account || null;
    payload.hotspots = [];
    payload.themes = [];
    payload.styles = [];
    payload.systemTemplates = data.systemTemplates || [];
    payload.learnedTemplates = data.learnedTemplates || [];
    payload.draftQuota = null;
    form.sourceType = sourceType;
    form.hotspotId = "";
    form.hotspotTitle = "";
    form.customTitle = "";
    form.contentForm = "";
    form.coreViewpoint = "";
    form.outline = "";
    form.referenceLinks = "";
    form.riskTips = "";
    form.targetAccountId = "";
    form.targetPlatformKey = "";
    form.sourceUrl = "";
    form.sourceExcerptManual = "";
    form.keywords = "";
    form.themeName = article.themeName || data.account?.defaultTheme || "professional-clean";
    form.templateKind = sourcePayload.templateKind || "system_theme";
    form.templateKey = sourcePayload.templateKey || form.themeName;
    form.templateLabel = sourcePayload.templateLabel || "";
    form.contentFormat = contentFormat;
    form.wordCountRange = sourcePayload.wordCountRange || "2000-3000";
    form.runQualityCheck = sourcePayload.runQualityCheck === true || sourcePayload.runQualityCheck === "1";
    applyTailChoicesFromAccount(data.account, sourcePayload || {});
    ensureTemplateSelection();

    stream.active = false;
    stream.completed = true;
    stream.failed = false;
    stream.taskId = article.lastTaskId || null;
    stream.articleId = article.id || editingArticleId.value || null;
    stream.articleTitle = displayArticleTitle || normalizedDraft.title || "";
    stream.contentFormat = contentFormat;
    stream.status = article.status || "draft";
    stream.stage = "completed";
    stream.message = "这是已保存的草稿，你可以继续编辑、预览和保存。";
    const previousBody = stream.markdown || "";
    stream.markdown = normalizedDraft.body;
    stream.previewDoc = data.previewDoc || "";
    stream.previewLoading = false;
    applyQualityPayload(article.quality || {}, article);
    stream.contentPlan = article.contentPlan || sourcePayload.contentPlan || null;
    stream.inlineImages = inlineImages || stream.inlineImages || null;
    stream.inlineImagesTaskId = inlineImageTask?.id || stream.inlineImages?.taskId || stream.inlineImagesTaskId || null;
    stream.persistedMarkdown = normalizedDraft.body;
    stream.persistedTitle = displayArticleTitle || normalizedDraft.title || "未命名标题";
    stream.persistedContentFormat = contentFormat;
    stream.rawContent = contentFormat === "html" ? article.htmlContent || "" : article.markdownContent || "";
    stream.firstTextReceived = Boolean(normalizedDraft.body?.trim());
    stream.controller = null;
    resetPreviewHistory();
    clearPreviewSelectionState();
    if (options.forceEditorRefresh && normalizedDraft.body !== previousBody) {
      incrementStreamEditorRenderVersion();
    }
  }

  function hydrateHostedDraft() {
    if (!host) return;
    const draft = host.document.value;
    const changed = stream.markdown !== draft.html || String(stream.articleId || "") !== draft.itemId;
    form.sourceType = draft.contentPlan ? "title" : "manual";
    form.contentFormat = "html";
    stream.articleId = draft.itemId;
    stream.articleTitle = draft.title;
    stream.contentFormat = "html";
    stream.markdown = draft.html;
    stream.rawContent = draft.html;
    stream.persistedMarkdown = draft.html;
    stream.persistedTitle = draft.title;
    stream.persistedContentFormat = "html";
    stream.active = Boolean(draft.active);
    stream.completed = !draft.active;
    stream.failed = false;
    stream.status = draft.status || "draft";
    stream.stage = draft.stage || (draft.active ? "plan_outline" : "completed");
    stream.message = draft.message || "";
    stream.contentPlan = draft.contentPlan || null;
    stream.firstTextReceived = Boolean(draft.html.trim());
    stream.previewDoc = renderHostedWorkbenchPreview(draft.html, draft.title);
    stream.previewLoading = false;
    applyQualityPayload(draft.quality || {}, {});
    if (changed) {
      resetPreviewHistory();
      clearPreviewSelectionState();
    }
  }

  if (host) {
    watch(() => host.document.value.revision, hydrateHostedDraft);
    watch(() => host.document.value.title, (title) => { stream.articleTitle = title; });
    watch(() => host.document.value.quality, (quality) => { applyQualityPayload(quality || {}, {}); });
    watch(() => [host.document.value.active, host.document.value.stage, host.document.value.status, host.document.value.message, host.document.value.contentPlan], () => {
      stream.active = Boolean(host.document.value.active);
      stream.completed = !stream.active;
      stream.status = host.document.value.status || "draft";
      stream.stage = host.document.value.stage || (stream.active ? "plan_outline" : "completed");
      stream.contentPlan = host.document.value.contentPlan || null;
      form.sourceType = stream.contentPlan ? "title" : "manual";
      stream.message = host.document.value.message || "";
    });
  }

  async function syncCompletedStreamFromServer(options: SyncCompletedStreamOptions = {}) {
    if (host) { hydrateHostedDraft(); return true; }
    const articleId = options.articleId || stream.articleId;
    if (!articleId) return false;
    const preservedTaskId = stream.taskId;
    const preservedMessage = options.message || stream.message || "草稿已生成";
    try {
      const data = asArticleDraftData(await getArticleEditorPayload(articleId));
      hydrateExistingDraft(data);
      stream.taskId = preservedTaskId || stream.taskId;
      stream.message = preservedMessage;
      stream.active = false;
      stream.completed = true;
      stream.failed = false;
      stream.stage = "completed";
      stream.previewLoading = false;
      startInlineImagesPolling(stream.inlineImages, { articleId });
      return true;
    } catch {
      return false;
    }
  }

  async function load() {
    if (host) {
      loading.value = true;
      try {
        hydrateHostedDraft();
        const library = await host.loadTemplates();
        payload.systemTemplates = library.articleTemplates?.items || library.builtInThemes || [];
        payload.learnedTemplates = library.learnedStyles || [];
        ensureTemplateSelection();
      } catch (error) {
        notify.error(errorMessage(error, "模板加载失败"));
      } finally {
        loading.value = false;
      }
      return;
    }
    loading.value = true;
    try {
      resetStream();
      if (editingArticleId.value) {
        const data = asArticleDraftData(await getArticleEditorPayload(editingArticleId.value));
        payload.account = data.account || null;
        payload.accounts = data.accounts || data.session?.accounts || [];
        hydrateExistingDraft(data);
        selectedAccountId.value = payload.account?.id || null;
      } else {
        const hotspotExpansionContext = normalizeHotspotExpansionCreationContext(route.query);
        const [contextPayload] = await Promise.all([
          getArticleNewContext({
            sourceType: hotspotExpansionContext?.sourceType || String(route.query["sourceType"] || "hotspot"),
            hotspotId: hotspotExpansionContext?.hotspotId || String(route.query["hotspotId"] || ""),
            hotspot: hotspotExpansionContext?.title || String(route.query["hotspot"] || ""),
          }),
          loadInitialHotspots?.(),
        ]);
        const data = asArticleDraftData(contextPayload);
        payload.account = data.account || null;
        payload.accounts = data.accounts || data.session?.accounts || [];
        payload.themes = data.themes || [];
        payload.styles = data.styles || [];
        payload.systemTemplates = data.systemTemplates || [];
        payload.learnedTemplates = data.learnedTemplates || [];
        payload.draftQuota = data.draftQuota || null;
        form.sourceType = data.prefillSourceType || "hotspot";
        applyHotspotSelection({
          id: data.prefillHotspotId || route.query["hotspotId"] || "",
          title: data.prefillHotspot || route.query["hotspot"] || "",
        });
        form.customTitle = String(route.query["title"] || "").trim();
        form.contentForm = "";
        form.coreViewpoint = "";
        form.outline = "";
        form.referenceLinks = "";
        form.riskTips = "";
        form.targetAccountId = "";
        form.targetPlatformKey = "";
        form.sourceUrl = form.sourceType === "link"
          ? String(route.query["sourceUrl"] || "").trim()
          : "";
        form.sourceExcerptManual = form.sourceType === "link"
          ? String(route.query["summary"] || "").trim()
          : "";
        form.keywords = "";
        form.themeName = data.account?.defaultTheme || payload.themes[0]?.name || "professional-clean";
        form.templateKind = "system_theme";
        form.templateKey = form.themeName;
        form.templateLabel = "";
        form.contentFormat = "html";
        form.wordCountRange = "2000-3000";
        form.runQualityCheck = true;
        applyTailChoicesFromAccount(data.account);
        if (hotspotExpansionContext) {
          applyHotspotSelection({
            id: hotspotExpansionContext.hotspotId,
            title: hotspotExpansionContext.title,
          });
          applyHotspotExpansionCreationContext(form, hotspotExpansionContext);
        }
        selectedAccountId.value = hotspotExpansionContext?.targetAccountId || data.account?.id || null;
        ensureTemplateSelection();
        stream.contentFormat = form.contentFormat;
        if (String(route.query["sourceType"] || "") === "manual") {
          form.sourceType = "manual";
          stream.active = false;
          stream.completed = true;
          stream.failed = false;
          stream.taskId = null;
          stream.articleId = null;
          stream.articleTitle = blankDraftTitle();
          stream.contentFormat = "html";
          stream.status = "draft";
          stream.stage = "completed";
          stream.message = "空白文章已打开，点击保存草稿后才会创建记录。";
          stream.markdown = "";
          stream.persistedMarkdown = "";
          stream.persistedTitle = "";
          stream.persistedContentFormat = "html";
          stream.rawContent = "";
          stream.previewDoc = "";
          stream.firstTextReceived = false;
        }
      }
      await refreshShellSession();
    } catch (error) {
      const target = redirectTo(error);
      if (target) {
        router.replace(target);
        return;
      }
      notify.error(errorMessage(error, "新建文章页加载失败"));
    } finally {
      loading.value = false;
    }
  }

  return {
    hydrateExistingDraft,
    load,
    syncCompletedStreamFromServer,
  };
}

export function useArticleComposerActions(options: ArticleComposerActionsOptions = {}) {
  const host = useWriterWorkbenchHost();
  const {
    route,
    router,
    form,
    fileList,
    selectedHotspot,
    payload,
    accountSwitching,
    refreshShellSession,
    load,
    notify,
  } = options as RequiredDefined<ArticleComposerActionsOptions>;

  function pickMode(value: string) {
    form.sourceType = value;
    if (value !== "file") {
      fileList.value = [];
    }
  }

  function updateComposerFormField<K extends ArticleComposerFormField>(field: K, value: ArticleFormState[K]) {
    form[field] = value;
  }

  function openStickerCreator() {
    router.push({
      path: "/stickers/new",
      query: buildStickerCreatorQuery(route.query, form, selectedHotspot.value),
    });
  }

  function beforeUpload(file: Blob & UploadFileLike) {
    fileList.value = [
      {
        ...file,
        uid: file.uid || String(Date.now()),
        name: file.name,
        status: "done",
        originFileObj: file,
      },
    ];
    return false;
  }

  function clearFiles() {
    fileList.value = [];
  }

  async function switchAccount(accountId: string | number | null | undefined) {
    if (!accountId || Number(accountId) === Number(payload.account?.id || 0)) return;
    accountSwitching.value = true;
    try {
      if (host) return;
      await switchActiveAccount(accountId);
      await refreshShellSession();
      await load();
      notify.success("已切换当前账号");
    } catch (error) {
      notify.error(errorMessage(error, "切换账号失败"));
    } finally {
      accountSwitching.value = false;
    }
  }

  return {
    beforeUpload,
    clearFiles,
    openStickerCreator,
    pickMode,
    switchAccount,
    updateComposerFormField,
  };
}

export function useArticleCreationFlow(options: ArticleCreationFlowOptions = {}) {
  const host = useWriterWorkbenchHost();
  const {
    form,
    stream,
    fileList,
    selectedHotspot,
    selectedTemplateOption,
    submitting,
    creatingBlankDraft,
    getBlankPreviewDoc,
    resetStream,
    ensureTemplateAssetPack,
    replaceRouteForBlankDraft,
    scrollToTop,
    handleStreamEvent,
    waitForStreamTypingToFinish,
    reconcileStreamState,
    syncCompletedStreamFromServer,
    saveStreamDraft,
    route,
    shellSession,
    notify,
  } = options as RequiredDefined<ArticleCreationFlowOptions>;

  async function createBlankDraft() {
    if (host) { await host.back(); return; }
    creatingBlankDraft.value = true;
    try {
      form.sourceType = "manual";
      resetStream();
      stream.active = false;
      stream.completed = true;
      stream.failed = false;
      stream.taskId = null;
      stream.articleId = null;
      stream.articleTitle = blankDraftTitle();
      stream.contentFormat = "html";
      stream.status = "draft";
      stream.stage = "completed";
      stream.message = "空白文章已打开，点击保存草稿后才会创建记录。";
      stream.markdown = "";
      stream.persistedMarkdown = "";
      stream.persistedTitle = "";
      stream.persistedContentFormat = "html";
      stream.rawContent = "";
      stream.previewDoc = getBlankPreviewDoc();
      stream.firstTextReceived = false;
      await replaceRouteForBlankDraft();
      await ensureTemplateAssetPack();
    } catch (error) {
      notify.error(errorMessage(error, "打开空白编辑失败"));
    } finally {
      creatingBlankDraft.value = false;
    }
  }

  async function submit() {
    if (host) { await host.generate(); return; }
    const hotspot = selectedHotspot.value;
    const hotspotTitle = currentHotspotTitle(hotspot, form.hotspotTitle);
    if (form.sourceType === "hotspot" && !hotspotTitle) {
      notify.warning("先选一条热点");
      return;
    }
    if (form.sourceType === "title" && !form.customTitle.trim()) {
      notify.warning("请填写自定义标题");
      return;
    }
    if (form.sourceType === "link" && !form.sourceUrl.trim()) {
      notify.warning("请填写阅读链接");
      return;
    }
    if (form.sourceType === "file" && !fileList.value.length) {
      notify.warning("请先上传文件");
      return;
    }

    const formData = new FormData();
    formData.append("sourceType", form.sourceType);
    formData.append("customTitle", form.customTitle);
    formData.append("hotspotTitle", hotspotTitle || "");
    appendHotspotFormData(formData, hotspot, form);
    appendHotspotExpansionCreationFormData(formData, form);
    formData.append("sourceUrl", form.sourceUrl);
    formData.append("sourceExcerptManual", form.sourceExcerptManual);
    formData.append("keywords", form.keywords);
    formData.append("themeName", form.themeName);
    formData.append("templateScope", selectedTemplateOption.value?.scope || "system");
    formData.append("templateKind", form.templateKind);
    formData.append("templateKey", form.templateKey);
    formData.append("templateLabel", form.templateLabel);
    formData.append("contentFormat", form.contentFormat);
    formData.append("wordCountRange", form.wordCountRange);
    formData.append("runQualityCheck", form.runQualityCheck ? "1" : "0");
    formData.append("followEnabled", form.followEnabled ? "1" : "0");
    formData.append("riskMode", form.riskMode || "auto");
    formData.append("followText", form.followText || "");
    formData.append("riskText", form.riskText || "");
    if (fileList.value.length) {
      const uploadFile = fileList.value[0];
      const fileSource = uploadFile?.originFileObj || (uploadFile instanceof Blob ? uploadFile : null);
      if (fileSource) {
        formData.append("file", fileSource);
      }
    }

    resetStream();
    stream.contentFormat = form.contentFormat || "html";
    stream.active = true;
    stream.status = "queued";
    stream.stage = "queued";
    stream.message = "正在准备写作素材。";
    scrollToTop();
    await ensureTemplateAssetPack();

    submitting.value = true;
    const controller = new AbortController();
    stream.controller = controller;
    try {
      const commandContext = resolveCommandContext(shellSession);
      const routeCommandId = routeScalar(route.query["commandId"]);
      if (routeCommandId) {
        stream.commandId = routeCommandId;
        stream.commandError = "";
        formData.append("commandId", routeCommandId);
      } else if (commandContext) {
        try {
          const command = await createCommand({
            ...commandContext,
            commandType: "content.generate_article",
            commandSource: "web",
            idempotencyKey: buildCommandIdempotencyKey("article-generate"),
            requestJson: commandJson({
              contentFormat: form.contentFormat,
              customTitle: form.customTitle,
              hasFile: Boolean(fileList.value.length),
              hotspotId: form.hotspotId || null,
              hotspotTitle,
              contentForm: form.contentForm || null,
              coreViewpoint: form.coreViewpoint || null,
              referenceLinks: form.referenceLinks || null,
              riskTips: form.riskTips || null,
              targetAccountId: form.targetAccountId || null,
              targetPlatformKey: form.targetPlatformKey || null,
              keywords: form.keywords,
              sourceType: form.sourceType,
              sourceUrl: form.sourceUrl,
              templateKey: form.templateKey,
              templateKind: form.templateKind,
              wordCountRange: form.wordCountRange,
            }),
            riskLevel: "normal",
            requiresConfirmation: false,
            metaJson: commandJson({
              commandEntry: "article.creation.stream",
            }),
          });
          stream.commandId = command.commandId;
          stream.commandError = "";
          formData.append("commandId", String(command.commandId));
        } catch (error) {
          stream.commandId = null;
          stream.commandError = errorMessage(error, "Command 创建失败");
        }
      }
      await streamArticleGeneration(formData, {
        signal: controller.signal,
        onEvent: handleStreamEvent,
      });
      await waitForStreamTypingToFinish();
      if (!stream.completed && !stream.failed) {
        await reconcileStreamState();
      }
      if (stream.completed && !stream.articleId) {
        await reconcileStreamState({ attempts: 4, intervalMs: 200 });
      }
      if (stream.completed && stream.articleId) {
        await syncCompletedStreamFromServer({
          articleId: stream.articleId,
          message: stream.message || "草稿已生成",
        });
      }
      if (stream.completed) {
        notify.success(stream.message || "初稿已生成");
      }
    } catch (error) {
      if (isAbortError(error)) {
        return;
      }
      stream.active = false;
      stream.failed = true;
      stream.status = "failed";
      stream.message = errorMessage(error, "发起写作失败");
      notify.error(stream.message);
    } finally {
      submitting.value = false;
      if (stream.controller === controller) {
        stream.controller = null;
      }
    }
  }

  async function cancelStream() {
    if (host) { await host.cancelGeneration(); return; }
    const taskId = stream.taskId;
    if (stream.controller) {
      stream.controller.abort();
      stream.controller = null;
    }
    if (taskId) {
      try {
        await cancelTask(taskId);
      } catch {
        // Cancel is best-effort; local stream state is cleared below either way.
      }
    }
    stream.active = false;

    if (!stream.articleId && stream.markdown.trim()) {
      const ok = await saveStreamDraft({ silent: true });
      if (ok) {
        stream.completed = true;
        stream.failed = false;
        stream.status = "draft";
        stream.stage = "completed";
        stream.message = "这次生成已经停止，当前内容已保存为草稿，可以继续编辑和使用 AI。";
        notify.success("已停止生成，并已转成草稿");
        return;
      }
    }
    if (!stream.articleId && !stream.markdown.trim()) {
      await replaceRouteForBlankDraft();
    }

    stream.failed = true;
    stream.status = "canceled";
    stream.stage = "canceled";
    stream.message = "这次生成已经停止。";
    notify.success("已停止本次生成");
  }

  return {
    cancelStream,
    createBlankDraft,
    submit,
  };
}
