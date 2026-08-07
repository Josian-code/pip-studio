import { createApp, h, nextTick, type App } from "vue";
import { afterEach, describe, expect, it, vi } from "vitest";

import type { DraftsState } from "../model/state";
import type { WorksLibraryEntry } from "../types";
import DraftsPageView from "./DraftsPageView.vue";

describe("DraftsPageView work card drag preview", () => {
  afterEach(() => {
    document.body.innerHTML = "";
  });

  it("uses the whole card as the drag image when dragging from its cover", () => {
    const { app, host } = mountView();

    try {
      const card = host.querySelector<HTMLElement>(".works-library-card");
      const cover = card?.querySelector<HTMLImageElement>(".works-library-cover img");
      expect(card).not.toBeNull();
      expect(cover?.getAttribute("draggable")).toBe("false");

      vi.spyOn(card!, "getBoundingClientRect").mockReturnValue({
        bottom: 320,
        height: 280,
        left: 20,
        right: 280,
        top: 40,
        width: 260,
        x: 20,
        y: 40,
        toJSON: () => ({}),
      });
      const setDragImage = vi.fn();
      const dragEvent = new Event("dragstart", { bubbles: true });
      Object.defineProperties(dragEvent, {
        clientX: { value: 72 },
        clientY: { value: 98 },
        dataTransfer: {
          value: {
            setDragImage,
          },
        },
      });

      cover?.dispatchEvent(dragEvent);

      expect(setDragImage).toHaveBeenCalledWith(card, 52, 58);
    } finally {
      app.unmount();
    }
  });

  it("removes the extra top spacing from the move work modal body", async () => {
    const { app, host } = mountView();

    try {
      const moveButton = host.querySelector<HTMLButtonElement>('button[aria-label="移动作品"]');
      expect(moveButton).not.toBeNull();
      moveButton?.dispatchEvent(new MouseEvent("click", { bubbles: true }));
      await nextTick();

      const modalBody = document.querySelector<HTMLElement>(".works-move-modal-body");
      expect(modalBody).not.toBeNull();
      expect(Number.parseFloat(window.getComputedStyle(modalBody!).paddingTop)).toBe(0);
    } finally {
      app.unmount();
    }
  });

  it("renders the page controls while library data is still loading", () => {
    const state = createState();
    state.loading = true;
    state.payload = null;
    const { app, host } = mountView({ state, worksLibraryEntries: [] });

    try {
      expect(host.querySelector(".works-library-toolbar")).not.toBeNull();
      expect(host.querySelector('input[aria-label="搜索作品"]')).not.toBeNull();
      expect(host.querySelector('[role="status"]')).toBeNull();
      expect(host.querySelector(".app-empty")).toBeNull();
      expect(host.querySelector(".works-folder-empty")).toBeNull();
    } finally {
      app.unmount();
    }
  });
});

function mountView(
  options: {
    state?: DraftsState;
    worksLibraryEntries?: WorksLibraryEntry[];
  } = {}
): { app: App; host: HTMLDivElement } {
  const host = document.createElement("div");
  document.body.appendChild(host);
  const app = createApp({
    render() {
      return h(DraftsPageView, {
        activeFolder: null,
        activeFolderPath: [],
        deleteBusy: false,
        deleteConfirmDescription: "",
        deleteConfirmMeta: "",
        deleteConfirmTitle: "",
        formatWorkTime: () => "2026-07-16 10:00:00",
        state: options.state || createState(),
        worksCategoryTabs: [{ key: "all", label: "全部", count: 1 }],
        worksLibraryEmptyDescription: "暂无作品",
        worksLibraryEntries: options.worksLibraryEntries || [createWorkEntry()],
      });
    },
  });
  app.mount(host);
  return { app, host };
}

function createState(): DraftsState {
  return {
    loading: false,
    error: "",
    payload: {},
    stickerDrafts: [],
    platformAccounts: [],
    platformAccountsLoading: false,
    platformAccountsError: "",
    deletingId: null,
    deletingAll: false,
    deleteConfirm: {
      open: false,
      mode: "",
      item: null,
    },
    activeCategory: "all",
    activeSocialContentType: "all",
    activeSocialPlatform: "all",
    activeFolderId: "",
    folders: [],
    folderOrderIds: [],
    favoriteWorkKeys: [],
    workOrderKeys: [],
    workFolderMap: {},
    searchText: "",
    sortBy: "updated",
    sortDirection: "desc",
    viewMode: "card",
    dragFolderId: "",
    dragWorkKey: "",
    dragOverFolderId: "",
    dragOverFolderPosition: "",
    dragOverFolderSortId: "",
    dragOverWorkKey: "",
    folderComposer: {
      open: false,
      mode: "",
      name: "",
      pendingWorkKeys: [],
    },
    publishTargetPicker: {
      open: false,
      workKey: "",
      contentItemId: "",
      title: "",
      mode: "",
      lockedPlatform: false,
      lockedCreationType: false,
      platformKey: "",
      creationType: "",
      accountId: "",
      candidates: [],
    },
    publishTargetSubmitting: false,
  };
}

function createWorkEntry(): WorksLibraryEntry {
  return {
    id: "work-1",
    key: "article-1",
    kind: "work",
    item: {
      id: 1,
      key: "article-1",
      contentKind: "article",
      coverUrl: "/cover.png",
      statusLabel: "草稿",
      title: "测试作品",
      updatedAt: "2026-07-16T10:00:00",
    },
    title: "测试作品",
    summary: "测试摘要",
    categoryLabel: "文章",
    statusLabel: "草稿",
    updatedAt: "2026-07-16T10:00:00",
  };
}
