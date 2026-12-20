import { computed, nextTick, onBeforeUnmount, onMounted } from "vue";
import { storeToRefs } from "pinia";
import type { ComponentPublicInstance } from "vue";
import type { RouteLocationRaw } from "vue-router";

import { listStickerDrafts } from "@/features/content/creation";
import { getDashboard, getDashboardIdeas } from "../../api";
import { useHomeStore } from "../state";
import type { DraftWorkItem, HomeIdea, HomeRecord } from "../state";
import { useDashboardContentFeed } from "./useDashboardContentFeed";
import {
  CONTENT_MODES as contentModes,
  IDEAS_PAGE_SIZE,
  PROMPT_SUGGESTIONS as promptSuggestions,
  WORKS_PAGE_SIZE,
} from "../../config";
import {
  ideaCardClass,
  ideaCreatePath,
  ideaImage,
  ideaKind,
  ideaMark,
  ideaPath,
  ideaTags,
  ideaTime,
  ideaTypeLabel,
  mergeDashboardIdeas,
  normalizePagination,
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
  owner?: string;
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
  owner = "",
  route,
  router,
  refreshShellSession = async () => {},
  refreshDashboardAlerts = async () => {},
  notify = fallbackNotify,
}: DashboardPageRuntimeOptions = {}) {
  let ideasFillPollTimer = 0;
  const homeStore = useHomeStore();
  let disposed = false;
  let ideasOffset = 0;
  const resume = owner && homeStore.visit?.owner === owner && !route?.query?.["focus"] &&
    !route?.query?.["newChat"] ? homeStore.visit : null;
  homeStore.visit = null;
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

  const additionalWorks = computed(() => [
    ...arrayOfRecords(state.payload?.["recentWorks"]).filter(row => row["contentItemId"]).map(row => ({
      ...row, id: row["contentItemId"], key: `work:${row["contentItemId"]}`, isCurrentWork: true,
    })),
    ...state.stickerDrafts.map((draft) => {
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
    }),
  ]);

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
    if (disposed) return;
    if (!append) ideasOffset = offset;
    if (!state.fillingIdeas) return;
    ideasFillPollTimer = window.setTimeout(async () => {
      ideasFillPollTimer = 0;
      try {
        const result = await getDashboardIdeas({ limit: IDEAS_PAGE_SIZE, offset });
        if (disposed) return;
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
    additionalWorks,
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
      if (disposed) return;
      applyDashboardPayload(payload);
      scheduleIdeasFillPoll(false, 0);
      refreshStickerDrafts();
      await refreshShellSession();
      if (!disposed) await refreshDashboardAlerts();
    } catch (error) {
      if (disposed) return;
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

  function scrollHost() {
    return contentFeed.contentSectionRef.value?.closest<HTMLElement>(".studio-content");
  }
  if (resume) contentFeed.contentMode.value = resume.mode;
  onMounted(async () => {
    await load();
    if (disposed) return;
    if (resume && !state.error && !route?.query?.["focus"] && resume.mode === contentFeed.contentMode.value) {
      if (resume.mode === "ideas" && resume.offset) await contentFeed.shuffleIdeas(resume.offset);
      await nextTick();
      const host = scrollHost();
      if (host) {
        // 按需补齐已经浏览过的页，用户主动移动时停止恢复。
        const initial = host.scrollTop;
        while (!disposed && host.scrollTop === initial && host.scrollHeight - host.clientHeight < resume.top &&
            contentFeed.activeItems.value.length < resume.count && contentFeed.activePagination.value.hasMore &&
            contentFeed.contentMode.value === resume.mode) {
          const before = contentFeed.activeItems.value.length;
          await contentFeed.loadMoreActiveContent();
          await nextTick();
          if (before >= contentFeed.activeItems.value.length) break;
        }
        if (!disposed && host.scrollTop === initial && contentFeed.contentMode.value === resume.mode) host.scrollTop = resume.top;
      }
    }
    if (disposed) return;
    contentFeed.setupContentObserver();
    contentFeed.scrollToFocus();
  });

  onBeforeUnmount(() => {
    disposed = true;
    const host = scrollHost();
    if (owner && host) homeStore.visit = { owner, mode: contentFeed.contentMode.value, top: host.scrollTop,
      count: contentFeed.activeItems.value.length, offset: ideasOffset };
    if (homeStore.dashboardState === state) homeStore.resetDashboardState();
    clearIdeasFillPoll();
    contentFeed.dispose();
  });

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
    contentLoaderRef: contentFeed.contentLoaderRef,
    contentMode: contentFeed.contentMode,
    contentModes,
    contentSectionRef: contentFeed.contentSectionRef,
    ideaCardClass,
    ideaCreatePath,
    ideaImage,
    ideaKind,
    ideaMark,
    ideaPath,
    ideaTags,
    ideaTime,
    ideaTypeLabel,
    loadMoreActiveContent: contentFeed.loadMoreActiveContent,
    openPath,
    promptSuggestions,
    setContentLoaderRef,
    setContentSectionRef,
    shuffleIdeas: contentFeed.shuffleIdeas,
    state,
    workCardClass,
    workPath,
  };
}
