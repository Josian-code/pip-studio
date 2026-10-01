import { computed, onBeforeUnmount, onMounted, ref, unref, watch } from "vue";
import { useRoute, useRouter } from "vue-router";
import { storeToRefs } from "pinia";
import type { RouteLocationRaw } from "vue-router";

import { useLegacyArticleHandoffStore } from "@/features/content/creation";
import type { UserSessionPayload } from "@/features/user";
import type { Ref } from "vue";
import {
  clearPublishCover,
  generatePublishCover,
  getPublishConfirmation,
  getPublishSuggestions,
  getTitleCandidates,
} from "../../api";
import { getTask } from "@/features/execution/task";
import type { RequestError } from "@/shared/api/request";
import { usePublishConfirmationStore } from "../state";
import {
  buildCroppedCoverFileItem,
  buildUploadedCoverFileItem,
  normalizeCroppedCoverFile,
  type CoverFileListItem,
  type CoverUploadFileLike,
} from "../../lib/publishCoverSelection";
import { resolvePublishCoverTaskState, type PublishCoverTaskPayload } from "../../lib/publishCoverTaskState";
import {
  buildPublishHydrationState,
  clearPersistedPublishCoverPayload,
  type PublishHydrationOptions,
  type PublishPayload,
  restorePublishCoverPayload,
  snapshotPublishCoverPayload,
} from "../../lib/publishPayloadState";
import { normalizePublishPreviewDocument } from "../../lib/publishPreviewDocument";
import { applyPublishSuggestionsState, applyTitleCandidatesState } from "../../lib/publishSuggestionState";
import {
  buildTitleSelectOptions,
  defaultPublishRequirements,
  resolveCoverCropSourceUrl,
  resolveCoverPreviewStateLabel,
  resolveCoverPreviewUrl,
} from "../../lib/publishUiState";
import { resolvePublishCoverFile } from "../../lib/publishSubmitPayload";

const noopRefreshSession = async () => {};
const noopNotify = {
  error: () => {},
  info: () => {},
  success: () => {},
  warning: () => {},
};

type ContentItemId = string | number;

type NotifyApi = {
  error: (message: string) => void;
  info: (message: string) => void;
  success: (message: string) => void;
  warning: (message: string) => void;
};

type RuntimeOptions = {
  notify?: NotifyApi | undefined;
  refreshShellSession?: (() => Promise<unknown>) | undefined;
  shellSession?: unknown | undefined;
};

type PublishRequirements = {
  accountId?: string | number | null | undefined;
  accountName?: string | undefined;
  blockers?: unknown[] | undefined;
  message?: string | undefined;
  ready?: boolean | undefined;
};

type PublishState = {
  error: string;
  generatingCover: boolean;
  generatingPublishSuggestions: boolean;
  generatingTitles: boolean;
  loading: boolean;
  payload: PublishPayload | null;
  submitting: boolean;
  titleCandidateError: string;
};

type PublishForm = {
  summary: string;
  title: string;
};

type PublishFormField = keyof PublishForm;

type ResetCoverSelectionOptions = {
  preserveCropSource?: boolean | undefined;
};

type SuggestionLoadOptions = {
  manual?: boolean | undefined;
};

function requestError(error: unknown): RequestError {
  return error as RequestError;
}

function errorMessage(error: unknown): string {
  return error instanceof Error ? error.message : String(error || "");
}

export function usePublishConfirmationRuntime(options: RuntimeOptions = {}) {
  const route = useRoute();
  const router = useRouter();
  const refreshShellSession = options.refreshShellSession || noopRefreshSession;
  const notify = options.notify || noopNotify;
  const shellSession = options.shellSession || null;
  const handoffs = useLegacyArticleHandoffStore();
  const currentSession = computed(() => unref(shellSession as Ref<UserSessionPayload | null> | UserSessionPayload | null));

  const publishConfirmationStore = usePublishConfirmationStore();
  publishConfirmationStore.resetPublishState();
  const { coverCleared, coverPrompt, publishForm, publishState, titleCandidateRows } =
    storeToRefs(publishConfirmationStore);
  const coverFileList = ref<CoverFileListItem[]>([]);
  const localCoverPreviewUrl = ref("");
  const localCoverCropSourceUrl = ref("");
  const state = publishState.value as PublishState;
  const form = publishForm.value as PublishForm;
  let coverTaskDisposed = false;
  let titleCandidatesRequestSeq = 0;
  let publishSuggestionsRequestSeq = 0;
  let loadRequestSeq = 0;
  let loadedIdentity = "";
  const contextIdentity = computed(() => [
    currentSession.value?.authenticated,
    currentSession.value?.activeWorkspaceId,
    currentSession.value?.user?.id,
    route.query["contentItemId"],
  ].join(":"));

  const article = computed(() => state.payload?.article || null);
  const account = computed(() => state.payload?.account || null);
  const isReadOnlyView = computed(
    () => route.query["mode"] === "view" || state.payload?.article?.["status"] === "published"
  );
  const publishCardTitle = computed(() => (isReadOnlyView.value ? "发布详情" : "发布确认"));
  const titleCandidates = computed(() => titleCandidateRows.value || []);
  const titleSelectOptions = computed(() =>
    buildTitleSelectOptions(titleCandidates.value, form.title, article.value?.title)
  );
  const coverPreviewUrl = computed(() =>
    resolveCoverPreviewUrl({
      localCoverPreviewUrl: localCoverPreviewUrl.value,
      coverCleared: coverCleared.value,
      coverUrl: state.payload?.coverUrl,
    })
  );
  const coverCropSourceUrl = computed(() =>
    resolveCoverCropSourceUrl({
      localCoverCropSourceUrl: localCoverCropSourceUrl.value,
      coverUrl: state.payload?.coverUrl,
      coverPreviewUrl: coverPreviewUrl.value,
    })
  );
  const coverPreviewStateLabel = computed(() =>
    resolveCoverPreviewStateLabel({
      localCoverPreviewUrl: localCoverPreviewUrl.value,
      coverCleared: coverCleared.value,
      coverUrl: state.payload?.coverUrl,
    })
  );
  const publishRequirements = computed<PublishRequirements>(
    () => (state.payload?.publishRequirements as PublishRequirements | null) || defaultPublishRequirements()
  );
  const publishPackage = computed(() => state.payload?.publishPackage || null);
  const publishPreviewDoc = computed(() => normalizePublishPreviewDocument(state.payload?.previewDoc || ""));

  function currentContentItemId(): ContentItemId {
    return String(route.query["contentItemId"] || "");
  }

  function replaceRoute(target: RouteLocationRaw) {
    return router.replace(target);
  }

  function hydrate(data: PublishPayload, hydrateOptions: PublishHydrationOptions = {}) {
    const nextState = buildPublishHydrationState(data, hydrateOptions, { titleCandidates: titleCandidateRows.value });
    state.payload = nextState.payload;
    coverCleared.value = nextState.coverCleared;
    state.titleCandidateError = nextState.titleCandidateError;
    titleCandidateRows.value = nextState.titleCandidates;
    if (nextState.form) {
      form.title = nextState.form.title;
      form.summary = nextState.form.summary;
    }
  }

  function updatePublishFormField(field: PublishFormField, value: unknown) {
    form[field] = String(value ?? "");
  }

  function revokeLocalCoverPreview() {
    if (!localCoverPreviewUrl.value) return;
    URL.revokeObjectURL(localCoverPreviewUrl.value);
    localCoverPreviewUrl.value = "";
  }

  function revokeLocalCoverCropSource() {
    if (!localCoverCropSourceUrl.value) return;
    URL.revokeObjectURL(localCoverCropSourceUrl.value);
    localCoverCropSourceUrl.value = "";
  }

  function resetLocalCoverSelection(options: ResetCoverSelectionOptions = {}) {
    const preserveCropSource = Boolean(options.preserveCropSource);
    coverFileList.value = [];
    revokeLocalCoverPreview();
    if (!preserveCropSource) {
      revokeLocalCoverCropSource();
    }
  }

  async function load(loadOptions: PublishHydrationOptions = {}) {
    const requestSeq = ++loadRequestSeq;
    const identity = contextIdentity.value;
    loadedIdentity = "";
    titleCandidatesRequestSeq += 1;
    state.generatingTitles = false;
    state.loading = true;
    state.error = "";
    try {
      const data = await getPublishConfirmation(currentContentItemId());
      if (requestSeq !== loadRequestSeq || identity !== contextIdentity.value || coverTaskDisposed) return;
      hydrate(data, loadOptions);
      loadedIdentity = identity;
      await refreshShellSession();
    } catch (error) {
      if (requestSeq !== loadRequestSeq || identity !== contextIdentity.value || coverTaskDisposed) return;
      const err = requestError(error);
      if (err.redirectTo) {
        replaceRoute(err.redirectTo);
        return;
      }
      state.error = errorMessage(error) || "发布页加载失败";
    } finally {
      if (requestSeq === loadRequestSeq && identity === contextIdentity.value && !coverTaskDisposed) {
        state.loading = false;
      }
      if (requestSeq === loadRequestSeq && loadedIdentity === contextIdentity.value
        && !coverTaskDisposed && !state.error && state.payload && !isReadOnlyView.value) {
        void loadPublishSuggestions();
      }
    }
  }

  async function loadPublishSuggestions(loadOptions: SuggestionLoadOptions = {}) {
    if (!article.value || isReadOnlyView.value) return;
    if (state.generatingPublishSuggestions) return;
    const requestSeq = (publishSuggestionsRequestSeq += 1);
    const manual = Boolean(loadOptions.manual);
    const titleBeforeRequest = String(form.title || "");
    const summaryBeforeRequest = String(form.summary || "");
    state.generatingPublishSuggestions = true;
    state.generatingTitles = true;
    state.titleCandidateError = "";
    try {
      const result = await getPublishSuggestions(currentContentItemId(), { force: manual });
      if (requestSeq !== publishSuggestionsRequestSeq) return;
      const nextState = applyPublishSuggestionsState({
        currentSummary: form.summary,
        currentTitle: form.title,
        manual,
        result,
        summaryBeforeRequest,
        titleBeforeRequest,
      });
      titleCandidateRows.value = nextState.titleCandidates;
      if (nextState.shouldApplyTitle) {
        form.title = nextState.nextTitle;
      }
      if (nextState.shouldApplySummary) {
        form.summary = nextState.nextSummary;
      }
      if (manual) {
        notify.success(
          nextState.titleCandidates.length || nextState.nextSummary
            ? "爆款标题和摘要已重新生成"
            : "暂时没有生成新的发布建议"
        );
      }
    } catch (error) {
      const err = requestError(error);
      if (err.redirectTo) {
        replaceRoute(err.redirectTo);
        return;
      }
      if (requestSeq !== publishSuggestionsRequestSeq) return;
      state.titleCandidateError = errorMessage(error) || "发布建议生成失败";
      if (manual) {
        notify.error(state.titleCandidateError);
      }
    } finally {
      if (requestSeq === publishSuggestionsRequestSeq) {
        state.generatingPublishSuggestions = false;
        state.generatingTitles = false;
      }
    }
  }

  async function loadTitleCandidates(loadOptions: SuggestionLoadOptions = {}) {
    if (loadOptions.manual) {
      await loadPublishSuggestions(loadOptions);
      return;
    }
    if (!article.value || isReadOnlyView.value) return;
    if (state.generatingTitles) return;
    const requestSeq = (titleCandidatesRequestSeq += 1);
    const manual = Boolean(loadOptions.manual);
    state.generatingTitles = true;
    state.titleCandidateError = "";
    try {
      const result = await getTitleCandidates(currentContentItemId(), { force: manual });
      if (requestSeq !== titleCandidatesRequestSeq) return;
      const nextState = applyTitleCandidatesState({ manual, result });
      titleCandidateRows.value = nextState.titleCandidates;
      if (nextState.shouldApplyTitle) {
        form.title = nextState.nextTitle;
      }
      if (manual) {
        notify.success(titleCandidateRows.value.length ? "爆款标题已重新生成" : "暂时没有生成新的标题候选");
      }
    } catch (error) {
      const err = requestError(error);
      if (err.redirectTo) {
        replaceRoute(err.redirectTo);
        return;
      }
      if (requestSeq !== titleCandidatesRequestSeq) return;
      state.titleCandidateError = errorMessage(error) || "标题候选生成失败";
      if (manual) {
        notify.error(state.titleCandidateError);
      }
    } finally {
      if (requestSeq === titleCandidatesRequestSeq) {
        state.generatingTitles = false;
      }
    }
  }

  function goBackFromPublish() {
    if (isReadOnlyView.value) {
      router.push({ path: "/publish", query: { section: "records" } });
      return;
    }
    router.push({ path: "/creation", query: { itemId: String(currentContentItemId()) } });
  }

  function beforeUploadCover(file: CoverUploadFileLike) {
    resetLocalCoverSelection();
    coverCleared.value = false;
    coverFileList.value = [buildUploadedCoverFileItem(file, file.uid || String(Date.now()))];
    localCoverCropSourceUrl.value = URL.createObjectURL(file);
    localCoverPreviewUrl.value = URL.createObjectURL(file);
    return false;
  }

  function applyCroppedCover(fileLike: Blob | File | null | undefined) {
    if (isReadOnlyView.value || !fileLike) return;
    resetLocalCoverSelection({ preserveCropSource: true });
    coverCleared.value = false;
    const file = normalizeCroppedCoverFile(fileLike, { getLastModified: Date.now });
    coverFileList.value = [buildCroppedCoverFileItem(file, `cover-crop-${Date.now()}`)];
    localCoverPreviewUrl.value = URL.createObjectURL(file);
    notify.success("封面已裁切为 900 × 383");
  }

  async function clearCover() {
    if (isReadOnlyView.value) return;
    if (!coverPreviewUrl.value) return;
    const hadPersistedCover = Boolean(state.payload?.coverUrl);
    const cachedPayload = snapshotPublishCoverPayload(state.payload);

    resetLocalCoverSelection();
    coverCleared.value = true;

    if (!hadPersistedCover) return;

    try {
      await clearPublishCover(currentContentItemId());
      clearPersistedPublishCoverPayload(state.payload);
      notify.success("封面已删除");
    } catch (error) {
      coverCleared.value = false;
      restorePublishCoverPayload(state.payload, cachedPayload);
      notify.error(errorMessage(error) || "删除封面失败");
    }
  }

  function openPublishSettings() {
    const accountId = publishRequirements.value.accountId;
    router.push(accountId ? { path: "/settings", query: { accountId: String(accountId) } } : { path: "/settings" });
  }

  async function submitPublish() {
    if (state.submitting || state.loading) return;
    if (isReadOnlyView.value) {
      notify.info("发布记录只支持查看，不能在这里再次提交。");
      return;
    }
    const session = currentSession.value;
    if (!session?.authenticated || !session.activeWorkspaceId || !session.user?.id
      || !loadedIdentity || loadedIdentity !== contextIdentity.value || !state.payload) {
      notify.warning("请刷新当前登录和工作空间状态后重试");
      return;
    }
    state.submitting = true;
    let handoffId = "";
    try {
      const selected = resolvePublishCoverFile(coverFileList.value);
      const file = selected instanceof File ? selected
        : selected instanceof Blob ? new File([selected], selected.type === "image/jpeg" ? "cover.jpg" : "cover.png",
          { type: selected.type }) : null;
      handoffId = handoffs.stage({
        workspaceId: String(session.activeWorkspaceId), operatorUserId: String(session.user.id),
        sourceContentItemId: String(currentContentItemId()), title: form.title, summary: form.summary,
        coverCleared: coverCleared.value, coverFile: file,
      });
      const failure = await router.push({ path: "/creation/migrate", query: {
        workspaceId: String(session.activeWorkspaceId), contentItemId: String(currentContentItemId()),
        editorHandoffId: handoffId,
      } });
      if (failure) throw new Error("未能进入作品审阅，当前输入仍保留在原页面");
      notify.success("已进入作品审阅");
    } catch (error) {
      const err = requestError(error);
      if (err.redirectTo) {
        notify.warning(errorMessage(error) || "请先补全当前公众号配置");
        router.push(err.redirectTo);
        return;
      }
      if (handoffId) handoffs.discard(handoffId);
      notify.error(errorMessage(error) || "进入统一发布准备失败");
    } finally {
      state.submitting = false;
    }
  }

  async function generateCover() {
    if (isReadOnlyView.value) {
      notify.info("发布记录只支持查看，不能在这里重新生成封面。");
      return;
    }
    const effectiveTitle = String(form.title || "").trim();
    if (!effectiveTitle) {
      notify.warning("请先确定标题，再生成封面。");
      return;
    }
    if (!coverPrompt.value.trim() && coverPreviewUrl.value) {
      notify.info("当前已经有封面了，想换一张的话可以补一句风格提示再生成。");
    }
    state.generatingCover = true;
    try {
      const result = await generatePublishCover(currentContentItemId(), {
        title: effectiveTitle,
        promptHint: coverPrompt.value,
      });
      notify.success(result.message || "封面生成任务已提交，正在当前页生成。");
      if (!result.taskId) {
        throw new Error("封面生成任务未返回任务 ID。");
      }
      const startedAt = Date.now();
      while (!coverTaskDisposed && Date.now() - startedAt < 180000) {
        const taskPayload = await getTask(result.taskId as string | number);
        const taskState = resolvePublishCoverTaskState(taskPayload as PublishCoverTaskPayload);
        if (taskState.completed) {
          resetLocalCoverSelection();
          coverCleared.value = false;
          await load({ preserveForm: true });
          notify.success("AI 封面已生成并回填到当前页面。");
          return;
        }
        if (taskState.failed) {
          throw new Error(taskState.failureMessage);
        }
        await new Promise((resolve) => window.setTimeout(resolve, 1500));
      }
      if (!coverTaskDisposed) {
        notify.info("AI 封面还在生成中，你可以稍后刷新当前页继续查看。");
      }
    } catch (error) {
      const err = requestError(error);
      if (err.redirectTo) {
        replaceRoute(err.redirectTo);
        return;
      }
      notify.error(errorMessage(error) || "提交封面生成任务失败");
    } finally {
      state.generatingCover = false;
    }
  }

  watch(
    () => route.query["contentItemId"],
    () => {
      load();
    }
  );
  watch(() => [currentSession.value?.authenticated, currentSession.value?.activeWorkspaceId, currentSession.value?.user?.id],
    () => {
      handoffs.discardForeign(currentSession.value?.authenticated ? String(currentSession.value.activeWorkspaceId ?? "") : "",
        currentSession.value?.authenticated ? String(currentSession.value.user?.id ?? "") : "");
      loadedIdentity = "";
      ++loadRequestSeq;
      ++titleCandidatesRequestSeq;
      ++publishSuggestionsRequestSeq;
      state.payload = null;
      resetLocalCoverSelection();
      if (currentSession.value?.authenticated) void load();
    }, { flush: "sync" });

  onMounted(load);
  onBeforeUnmount(() => {
    coverTaskDisposed = true;
    resetLocalCoverSelection();
  });

  return {
    account,
    applyCroppedCover,
    article,
    beforeUploadCover,
    clearCover,
    coverCropSourceUrl,
    coverFileList,
    coverPreviewStateLabel,
    coverPreviewUrl,
    coverPrompt,
    form,
    generateCover,
    goBackFromPublish,
    isReadOnlyView,
    loadTitleCandidates,
    openPublishSettings,
    publishCardTitle,
    publishPackage,
    publishPreviewDoc,
    publishRequirements,
    state,
    submitPublish,
    titleSelectOptions,
    updatePublishFormField,
  };
}
