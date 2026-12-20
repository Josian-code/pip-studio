import { ref } from "vue";
import { defineStore } from "pinia";

import type {
  InspirationChannel,
  InspirationIdea,
  InspirationPagination,
  InspirationRecord,
} from "@/entities/inspiration";
import { defaultPagination } from "@/entities/inspiration";

import { IDEAS_PAGE_SIZE } from "../../config";

export type HomeRecord = InspirationRecord;
export type HomePagination = InspirationPagination;
export type HomeIdea = InspirationIdea;
export type HomeChannel = InspirationChannel;

export interface DraftWorkItem extends HomeRecord {
  id?: string | number | undefined;
  articleId?: string | number | undefined;
  compositeScore?: unknown | undefined;
  contentKind?: string | undefined;
  coverUrl?: string | undefined;
  draftId?: string | number | undefined;
  key?: string | undefined;
  lastTaskId?: string | number | null | undefined;
  publishedMediaId?: string | undefined;
  qualityHumanizerLabels?: string[] | undefined;
  qualityHumanizerSummary?: string | undefined;
  qualityLabel?: string | undefined;
  sourceType?: string | undefined;
  sourceTypeLabel?: string | undefined;
  status?: string | undefined;
  statusLabel?: string | undefined;
  stickerDraftId?: string | number | undefined;
  summary?: string | undefined;
  themeName?: string | undefined;
  title?: string | undefined;
  updatedAt?: string | undefined;
}

export interface StickerDraft extends HomeRecord {
  id?: string | number | undefined;
  plan?: HomeRecord | null | undefined;
  createdAt?: string | undefined;
  updatedAt?: string | undefined;
}

export interface DashboardState {
  loading: boolean;
  error: string;
  payload: HomeRecord | null;
  loadingWorks: boolean;
  loadingIdeas: boolean;
  fillingIdeas: boolean;
  works: DraftWorkItem[];
  stickerDrafts: StickerDraft[];
  ideas: HomeIdea[];
  pagination: {
    works: HomePagination;
    ideas: HomePagination;
  };
}

function createDashboardState(): DashboardState {
  return {
    loading: true,
    error: "",
    payload: null,
    loadingWorks: false,
    loadingIdeas: false,
    fillingIdeas: false,
    works: [],
    stickerDrafts: [],
    ideas: [],
    pagination: {
      works: defaultPagination(),
      ideas: defaultPagination(IDEAS_PAGE_SIZE),
    },
  };
}

export const useHomeStore = defineStore("home", () => {
  const dashboardState = ref<DashboardState>(createDashboardState());
  // 仅在页面间保留本次登录的浏览位置。作品、选区、标题和对话均不写入浏览器存储。
  const visit = ref<{ owner: string; mode: "works" | "ideas"; top: number; count: number; offset: number } | null>(null);

  function resetDashboardState() {
    dashboardState.value = createDashboardState();
  }

  return {
    dashboardState,
    visit,
    resetDashboardState,
  };
});
