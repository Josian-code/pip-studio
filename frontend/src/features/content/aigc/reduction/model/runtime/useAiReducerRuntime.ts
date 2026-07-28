import { computed, onMounted, reactive } from "vue";
import { useRouter } from "vue-router";
import type { Router } from "vue-router";

import { getReducibleDrafts, reduceArticleAi } from "../../api";
import type { AigcRewriteResult, ReducibleDraftItem, ReducibleDraftsPayload } from "../../api";
import { createConfirmedAigcCommand } from "@/features/content/aigc";
import { delay } from "@/shared/lib/timing";

type ArticleId = string | number;

type NotifyApi = {
  success?: ((message: string) => void) | undefined;
  error?: ((message: string) => void) | undefined;
};

type RuntimeOptions = {
  router?: Router | undefined;
  refreshShellSession?: (() => Promise<unknown>) | undefined;
  notify?: NotifyApi | undefined;
};

type LoadOptions = {
  silent?: boolean | undefined;
};

export type AiReducerState = {
  loading: boolean;
  error: string;
  payload: ReducibleDraftsPayload | null;
  reducingId: ArticleId | null;
  finishedId: ArticleId | null;
  lastMessage: string;
  aiTasteMode: string;
  refreshingQualityIds: Record<string, boolean>;
};

type RedirectError = {
  message?: string | undefined;
  redirectTo?: string | undefined;
};

const aiTasteModeOptions = [
  { label: "快速", value: "fast" },
  { label: "深度", value: "deep" },
];

function isRedirectError(error: unknown): error is RedirectError {
  return Boolean(error) && typeof error === "object";
}

function errorMessage(error: unknown, fallback: string) {
  return isRedirectError(error) && error.message ? error.message : fallback;
}

export function useAiReducerRuntime(options: RuntimeOptions = {}) {
  const router = options.router || useRouter();
  const refreshShellSession = options.refreshShellSession || (async () => {});
  const notify = options.notify || {};

  const state = reactive<AiReducerState>({
    loading: true,
    error: "",
    payload: null,
    reducingId: null,
    finishedId: null,
    lastMessage: "",
    aiTasteMode: "fast",
    refreshingQualityIds: {},
  });

  const drafts = computed(() => state.payload?.drafts || []);
  const isReducing = computed(() => Boolean(state.reducingId));

  async function load(options: LoadOptions = {}) {
    if (!options.silent) {
      state.loading = true;
    }
    state.error = "";
    try {
      state.payload = await getReducibleDrafts();
      await refreshShellSession();
    } catch (error) {
      if (isRedirectError(error) && error.redirectTo) {
        router.replace(error.redirectTo);
        return;
      }
      state.error = errorMessage(error, "草稿列表加载失败");
    } finally {
      state.loading = false;
    }
  }

  function openDraft(articleId: ArticleId) {
    router.push({ path: "/articles/edit", query: { contentItemId: String(articleId) } });
  }

  function draftHasQualityScore(item: ReducibleDraftItem | undefined) {
    const raw = item?.compositeScore;
    if (raw === null || raw === undefined) return false;
    if (typeof raw === "string" && !raw.trim()) return false;
    return Number.isFinite(Number(raw));
  }

  async function pollDraftQuality(articleId: ArticleId) {
    state.refreshingQualityIds = { ...state.refreshingQualityIds, [articleId]: true };
    try {
      for (let attempt = 0; attempt < 14; attempt += 1) {
        await delay(attempt === 0 ? 1600 : 2600);
        await load({ silent: true });
        const draft = drafts.value.find((item) => Number(item.id) === Number(articleId));
        if (draftHasQualityScore(draft)) return true;
      }
      return false;
    } finally {
      const next = { ...state.refreshingQualityIds };
      delete next[articleId];
      state.refreshingQualityIds = next;
    }
  }

  async function reduceDraftAi(articleId: ArticleId) {
    state.reducingId = articleId;
    state.lastMessage = "";
    try {
      const requestPayload = {
        strength: "strong",
        target: "wechat",
        source: "aiReducerPage",
        aiTasteMode: state.aiTasteMode,
      };
      const commandId = await createConfirmedAigcCommand(
        state.payload?.["session"],
        "content.reduce_ai",
        "aigc-reducer-page-reduce-ai",
        {
          articleId,
          ...requestPayload,
        },
        {
          commandEntry: "aiReducer.page.reduceAi",
        }
      );
      const result: AigcRewriteResult = await reduceArticleAi(articleId, {
        ...requestPayload,
        commandId,
      });
      state.finishedId = result.article?.id || articleId;
      state.lastMessage = result.needsFinalQualityCheck
        ? "降低 AI 味道已完成，AI 味评分正在后台刷新。"
        : result.message || "降低 AI 味道已完成。";
      notify.success?.(state.lastMessage);
      await load({ silent: true });
      if (result.needsFinalQualityCheck || result.qualityRefreshPending) {
        void pollDraftQuality(articleId);
      }
    } catch (error) {
      notify.error?.(errorMessage(error, "降低 AI 味道失败"));
    } finally {
      state.reducingId = null;
    }
  }

  onMounted(load);

  return {
    aiTasteModeOptions,
    drafts,
    isReducing,
    load,
    openDraft,
    reduceDraftAi,
    state,
  };
}
