import { computed, nextTick, onBeforeUnmount, onMounted, watch } from "vue";
import { storeToRefs } from "pinia";
import type { ComponentPublicInstance } from "vue";
import type { RouteLocationRaw } from "vue-router";

import { listStickerDrafts } from "@/features/content/creation";
import { getDashboard, getDashboardIdeas } from "../../api";
import { useHomeStore } from "../state";
import type { DraftWorkItem, HomeIdea, HomeRecord } from "../state";
import { useDashboardAssistant } from "./useDashboardAssistant";
import { useDashboardContentFeed } from "./useDashboardContentFeed";
import {
  CONTENT_MODES as contentModes,
  IDEAS_PAGE_SIZE,
  PROMPT_SUGGESTIONS as promptSuggestions,
  WORKS_PAGE_SIZE,
} from "../../config";
import {
  hasRowActions,
  ideaCardClass,
  ideaCreatePath,
  ideaImage,
  ideaKind,
  ideaMark,
  ideaPath,
  ideaTags,
  ideaTime,
  ideaTypeLabel,
  latestStatus,
  mergeDashboardIdeas,
  normalizePagination,
  tagClass,
  workCardClass,
  workPath,
} from "../../lib/dashboardDisplay";

type DashboardRuntimeRecord = HomeRecord;
type HomeRouteQuery = HomeRecord;

interface RouteLike {
  path?: string | undefined;
  query?: HomeRouteQuery | undefined;
}

interface RouterLike {
  push?: ((to: RouteLocationRaw) => unknown) | undefined;
  replace?: ((to: RouteLocationRaw) => unknown) | undefined;
}

interface NotifyLike {
  error?: ((message: string) => void) | undefined;
  info: (message: string) => void;
}

interface DashboardPageRuntimeOptions {
  route?: RouteLike | undefined;
  router?: RouterLike | undefined;
  refreshShellSession?: (() => Promise<unknown> | unknown) | undefined;
  refreshDashboardAlerts?: (() => Promise<unknown> | unknown) | undefined;
  notify?: NotifyLike | undefined;
}

interface StickerPlan {
  images?: unknown | undefined;
  title?: unknown | undefined;
  caption?: unknown | undefined;
}

const fallbackNotify = {
  error: () => {},
  info: () => {},
};

function isRecord(value: unknown): value is DashboardRuntimeRecord {
  return value !== null && typeof value === "object";
}

function asRecord(value: unknown): HomeRecord {
  return isRecord(value) ? value : {};
}

function arrayOfRecords(value: unknown): HomeRecord[] {
  return Array.isArray(value) ? (value as HomeRecord[]) : [];
}

function getRedirectTo(error: unknown) {
  return isRecord(error) ? error["redirectTo"] : "";
}

function getErrorMessage(error: unknown, fallback: string) {
  if (!isRecord(error)) return fallback;
  return String(error["message"] || fallback);
}

export function useDashboardPageRuntime({
  route,
  router,
  refreshShellSession = async () => {},
  refreshDashboardAlerts = async () => {},
  notify = fallbackNotify,
}: DashboardPageRuntimeOptions = {}) {
  let ideasFillPollTimer = 0;
  const homeStore = useHomeStore();
  homeStore.resetDashboardState();
  const { dashboardState } = storeToRefs(homeStore);
  const state = dashboardState.value;

  function openPath(path: unknown) {
    if (!path) {
      notify.info("这个灵感暂时没有原文链接");
      return;
    }
    const targetPath = String(path);
    if (/^https?:\/\//i.test(targetPath)) {
      window.open(targetPath, "_blank", "noopener,noreferrer");
      return;
    }
    router?.push?.(targetPath);
  }

  const dashboardAssistant = useDashboardAssistant({
    route,
    router,
    notify,
    openPath,
  });
  const stickerWorks = computed(() =>
    state.stickerDrafts.map((draft) => {
      const plan = asRecord(draft.plan) as StickerPlan;
      const images = arrayOfRecords(plan.images);
      const generatedCount = images.filter((item) => item?.["url"]).length;
      return {
        id: draft.id,
        key: `sticker-${draft.id}`,
        contentKind: "sticker",
        title: plan.title || "未命名公众号贴图",
        summary: plan.caption || `${images.length || 1} 张图片规划，已生成 ${generatedCount} 张。`,
        sourceTypeLabel: "公众号贴图",
        statusLabel: generatedCount >= images.length && images.length ? "待发布" : "编辑中",
        updatedAt: draft.updatedAt || draft.createdAt || "",
      };
    })
  );

  function applyDashboardPayload(payload: HomeRecord) {
    const pagination = asRecord(payload["pagination"]);
    const hotspotInventory = asRecord(payload["hotspotInventory"]);
    state.payload = payload;
    state["works"] = arrayOfRecords(payload["works"]) as DraftWorkItem[];
    state.ideas = (
      Array.isArray(payload["ideas"]) ? arrayOfRecords(payload["ideas"]) : arrayOfRecords(payload["hotspots"])
    ) as HomeIdea[];
    state.pagination["works"] = normalizePagination(
      asRecord(pagination["works"]),
      state["works"].length,
      WORKS_PAGE_SIZE
    );
    state.pagination["ideas"] = normalizePagination(
      asRecord(pagination["ideas"]),
      state["ideas"].length,
      IDEAS_PAGE_SIZE
    );
    state.fillingIdeas = Boolean(hotspotInventory["filling"]);
  }

  function applyIdeasPayload(payload: HomeRecord, append = false) {
    const items = Array.isArray(payload["items"]) ? arrayOfRecords(payload["items"]) : arrayOfRecords(payload["ideas"]);
    const hotspotInventory = asRecord(payload["hotspotInventory"]);
    state.ideas = (append ? mergeDashboardIdeas(state.ideas, items) : items) as HomeIdea[];
    state["pagination"].ideas = normalizePagination(
      asRecord(payload["pagination"]),
      state.ideas.length,
      IDEAS_PAGE_SIZE
    );
    state.fillingIdeas = Boolean(hotspotInventory["filling"]);
  }

  function clearIdeasFillPoll() {
    if (!ideasFillPollTimer) return;
    window.clearTimeout(ideasFillPollTimer);
    ideasFillPollTimer = 0;
  }

  function scheduleIdeasFillPoll(append = false, offset = 0) {
    clearIdeasFillPoll();
    if (!state.fillingIdeas) return;
    ideasFillPollTimer = window.setTimeout(async () => {
      ideasFillPollTimer = 0;
      try {
        const result = await getDashboardIdeas({ limit: IDEAS_PAGE_SIZE, offset });
        applyIdeasPayload(result, append);
        if (state.fillingIdeas) {
          scheduleIdeasFillPoll(append, offset);
        }
      } catch {
        state.fillingIdeas = false;
      }
    }, 1400);
  }

  const contentFeed = useDashboardContentFeed({
    state,
    route,
    router,
    stickerWorks,
    notify,
    applyIdeasPayload,
    scheduleIdeasFillPoll,
  });

  function refreshStickerDrafts() {
    state.stickerDrafts = listStickerDrafts();
  }

  async function load() {
    state.loading = true;
    state.error = "";
    try {
      const payload = await getDashboard();
      applyDashboardPayload(payload);
      scheduleIdeasFillPoll(false, 0);
      refreshStickerDrafts();
      await dashboardAssistant.loadAssistantHistory();
      await refreshShellSession();
      await refreshDashboardAlerts();
    } catch (error) {
      const redirect = getRedirectTo(error);
      if (redirect) {
        router?.replace?.(redirect);
        return;
      }
      state.error = getErrorMessage(error, "工作台加载失败");
    } finally {
      state.loading = false;
    }
  }

  watch(
    () => route?.query?.["newChat"],
    (value, oldValue) => {
      if (value && value !== oldValue) {
        dashboardAssistant.consumeNewChatRoute();
      }
    }
  );

  watch(contentFeed.contentMode, () => contentFeed.observeContentLoader());

  watch(dashboardAssistant.chatStarted, () => nextTick(() => dashboardAssistant.resizeComposer()));

  onMounted(async () => {
    await load();
    if (route?.query?.["newChat"]) {
      await dashboardAssistant.consumeNewChatRoute();
    }
    contentFeed.setupContentObserver();
    contentFeed.scrollToFocus();
  });

  onBeforeUnmount(() => {
    dashboardAssistant.dispose();
    clearIdeasFillPoll();
    contentFeed.dispose();
  });

  function setAssistantBodyRef(element: Element | ComponentPublicInstance | null) {
    dashboardAssistant.assistantBodyRef.value = element instanceof HTMLElement ? element : null;
  }

  function setComposerInputRef(element: Element | ComponentPublicInstance | null) {
    dashboardAssistant.composerInputRef.value = element instanceof HTMLTextAreaElement ? element : null;
  }

  function setContentLoaderRef(element: Element | ComponentPublicInstance | null) {
    contentFeed.contentLoaderRef.value = element instanceof HTMLElement ? element : null;
  }

  function setContentSectionRef(element: Element | ComponentPublicInstance | null) {
    contentFeed.contentSectionRef.value = element instanceof HTMLElement ? element : null;
  }

  return {
    activeEmptyDesc: contentFeed.activeEmptyDesc,
    activeEmptyTitle: contentFeed.activeEmptyTitle,
    activeItems: contentFeed.activeItems,
    activeLoading: contentFeed.activeLoading,
    activePagination: contentFeed.activePagination,
    assistantBodyRef: dashboardAssistant.assistantBodyRef,
    assistantStreaming: dashboardAssistant.assistantStreaming,
    chatStarted: dashboardAssistant.chatStarted,
    commandText: dashboardAssistant.commandText,
    composerInputRef: dashboardAssistant.composerInputRef,
    contentLoaderRef: contentFeed.contentLoaderRef,
    contentMode: contentFeed.contentMode,
    contentModes,
    contentSectionRef: contentFeed.contentSectionRef,
    conversation: dashboardAssistant.conversation,
    fillCommand: dashboardAssistant.fillCommand,
    hasRowActions,
    ideaCardClass,
    ideaCreatePath,
    ideaImage,
    ideaKind,
    ideaMark,
    ideaPath,
    ideaTags,
    ideaTime,
    ideaTypeLabel,
    latestStatus,
    loadMoreActiveContent: contentFeed.loadMoreActiveContent,
    openPath,
    promptSuggestions,
    resizeComposer: dashboardAssistant.resizeComposer,
    runIntentAction: dashboardAssistant.runIntentAction,
    sendCommand: dashboardAssistant.sendCommand,
    setAssistantBodyRef,
    setComposerInputRef,
    setContentLoaderRef,
    setContentSectionRef,
    shuffleIdeas: contentFeed.shuffleIdeas,
    state,
    tagClass,
    workCardClass,
    workPath,
  };
}
