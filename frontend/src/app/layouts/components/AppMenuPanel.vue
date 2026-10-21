<script setup lang="ts">
import { storeToRefs } from "pinia";
import { computed, ref, watch } from "vue";
import { useRoute } from "vue-router";
import {
  Bot,
  CirclePlus,
  CircleUserRound,
  FileText,
  Image,
  RefreshCw,
  Settings2,
  X,
} from "lucide-vue-next";

import type { NavGroup } from "@/app/config/navigation";
import { StudioNavFallbackIcon } from "@/app/config/icons";
import type { ShellLayoutSession } from "../types";
import { AccountPlatformMenuPanel } from "@/features/account";
import {
  buildAiToolSubmitDialogPath,
  normalizeAiToolRoute,
  normalizeModelSettingType,
  useAiToolsCatalogStore,
} from "@/features/ai";
import type { AiToolMenuItem } from "@/features/ai";
import { useContentLibraryStore } from "@/features/content/library";
import { getDashboardWorks, workPath } from "@/features/operation/dashboard";
import type { DraftWorkItem } from "@/features/operation/dashboard";
import {
  InspirationMenuPanel,
} from "@/features/inspiration";
import { AppButton, AppMenu, AppMenuItem } from "@/shared/ui";
import { appendQuery } from "@/shared/lib/query";

interface AppMenuPanelProps {
  activeNavKey?: string | undefined;
  navGroups?: NavGroup[] | undefined;
  routeQuery?: Record<string, unknown> | undefined;
  session?: ShellLayoutSession | undefined;
}

const props = withDefaults(defineProps<AppMenuPanelProps>(), {
  activeNavKey: "",
  navGroups: () => [],
  routeQuery: () => ({}),
  session: () => ({ authenticated: false, user: null }),
});
const route = useRoute();

const emit = defineEmits<{
  close: [];
  "nav-click": [path: string];
}>();

const aiToolsCatalogStore = useAiToolsCatalogStore();
const contentLibraryStore = useContentLibraryStore();
const { draftsState } = storeToRefs(contentLibraryStore);
const isSocialMediaMenu = computed(() => props.activeNavKey === appendQuery("/settings", { section: "accounts" }));
const isProfileSettingsMenu = computed(() => props.activeNavKey === appendQuery("/settings", { section: "profile" }));
const isDashboardMenu = computed(() => props.activeNavKey === "/dashboard");
const isWorksMenu = computed(() => props.activeNavKey === "/drafts");
const isAiToolsMenu = computed(() => props.activeNavKey === "/ai-tools");
const isIdeasMenu = computed(() => props.activeNavKey === "/ideas");
const activeAiToolRoute = computed(() => normalizeAiToolRoute(props.routeQuery));
const aiToolsSubmitPath = computed(() => buildAiToolSubmitDialogPath(activeAiToolRoute.value));
const aiToolMenuSections = computed(() => aiToolsCatalogStore.menuSections);
const recentWorks = ref<DraftWorkItem[]>([]);
const recentWorksLoading = ref(false);
const recentWorksError = ref("");
let recentWorksRequestId = 0;

const settingsMenuItems = [
  {
    key: appendQuery("/settings", { section: "profile" }),
    label: "我的账户",
    icon: CircleUserRound,
    path: appendQuery("/settings", { section: "profile" }),
  },
  {
    key: appendQuery("/settings", { section: "accounts" }),
    label: "账号配置",
    icon: Settings2,
    path: appendQuery("/settings", { section: "accounts" }),
  },
  {
    key: appendQuery("/settings", { section: "models" }),
    label: "模型配置",
    icon: Bot,
    path: modelSettingsPath("llm"),
  },
];

function modelSettingsPath(modelType: string) {
  return appendQuery("/settings", { section: "models", modelType: normalizeModelSettingType(modelType) });
}

function isAiToolMenuItemActive(item: AiToolMenuItem) {
  const route = activeAiToolRoute.value;
  if (item.view !== route.view) return false;
  if (item.view !== "tools") return true;
  return item.source === route.source && item.category === route.category;
}

function formatRecentWorkTime(value: unknown) {
  if (!value) return "刚刚更新";
  const date = new Date(String(value));
  if (Number.isNaN(date.getTime())) {
    return String(value)
      .replace("T", " ")
      .replace(/\.\d+Z?$/, "")
      .slice(0, 16);
  }
  const pad = (num: number) => String(num).padStart(2, "0");
  return `${date.getMonth() + 1}月${date.getDate()}日 ${pad(date.getHours())}:${pad(date.getMinutes())}`;
}

function recentWorkTitle(item: DraftWorkItem) {
  return String(item.title || "未命名作品");
}

function recentWorkMeta(item: DraftWorkItem) {
  return [item.sourceTypeLabel || "内容", item.statusLabel || item.status || "草稿", formatRecentWorkTime(item.updatedAt)]
    .filter(Boolean)
    .join(" · ");
}

function isStickerRecentWork(item: DraftWorkItem) {
  const kind = String(item.contentKind || item.sourceType || item.sourceTypeLabel || "").toLowerCase();
  return kind.includes("sticker") || kind.includes("贴图");
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return value !== null && typeof value === "object";
}

function favoriteWorkKey(item: DraftWorkItem) {
  if (item.key) return String(item.key);
  const id = item.id || item.draftId || item.articleId || item.stickerDraftId;
  if (!id) return "";
  return `${isStickerRecentWork(item) ? "sticker" : "article"}-${id}`;
}

function favoriteStickerWorks(): DraftWorkItem[] {
  return draftsState.value.stickerDrafts.map((draft) => {
    const plan = isRecord(draft.plan) ? draft.plan : {};
    return {
      id: draft.id,
      key: `sticker-${draft.id}`,
      contentKind: "sticker",
      sourceTypeLabel: "贴图",
      statusLabel: "编辑中",
      title: String(plan["title"] || "未命名贴图"),
      summary: String(plan["caption"] || ""),
      updatedAt: String(draft.updatedAt || draft.createdAt || ""),
    };
  });
}

const favoriteWorks = computed(() => {
  const articleWorks = Array.isArray(draftsState.value.payload?.drafts)
    ? draftsState.value.payload.drafts.map((item) => ({
        ...item,
        key: `article-${item.id}`,
        contentKind: item.contentKind || "article",
      }))
    : [];
  const workIndex = new Map(
    [...favoriteStickerWorks(), ...articleWorks]
      .map((item) => [favoriteWorkKey(item), item] as const)
      .filter(([key]) => Boolean(key))
  );
  return draftsState.value.favoriteWorkKeys
    .map((key) => workIndex.get(String(key)))
    .filter((item): item is DraftWorkItem => Boolean(item));
});
const favoriteWorksLoading = computed(() => draftsState.value.loading);
const favoriteWorksError = computed(() => draftsState.value.error);

async function loadRecentWorks(force = false) {
  if (!isDashboardMenu.value || recentWorksLoading.value) return;
  if (!force && recentWorks.value.length) return;
  const requestId = ++recentWorksRequestId;
  recentWorksLoading.value = true;
  recentWorksError.value = "";
  try {
    const result = await getDashboardWorks({ limit: 8, offset: 0 });
    if (requestId !== recentWorksRequestId) return;
    recentWorks.value = Array.isArray(result.items) ? result.items : [];
  } catch (error) {
    if (requestId !== recentWorksRequestId) return;
    recentWorksError.value = error instanceof Error ? error.message : "最近创作记录加载失败";
  } finally {
    if (requestId === recentWorksRequestId) {
      recentWorksLoading.value = false;
    }
  }
}

watch(
  isDashboardMenu,
  (active) => {
    if (active) {
      loadRecentWorks();
    }
  },
  { immediate: true }
);

watch(
  isAiToolsMenu,
  (active) => {
    if (active) {
      void aiToolsCatalogStore.loadCatalog();
    }
  },
  { immediate: true }
);

</script>

<template>
  <aside class="studio-menu-area" aria-label="展开菜单">
    <div class="studio-menu-area-head">
      <strong class="studio-menu-area-brand">Pip Studio</strong>
      <AppButton class="studio-menu-area-close" type="text" size="icon" aria-label="收起菜单" @click="emit('close')">
        <X />
      </AppButton>
    </div>
    <AppMenu v-if="isProfileSettingsMenu" class="studio-model-menu-panel" aria-label="设置分类">
      <AppMenuItem
        v-for="item in settingsMenuItems"
        :key="item.key"
        class="studio-model-menu-item"
        :class="{ active: activeNavKey === item.key }"
        @click="emit('nav-click', item.path)"
      >
        <span class="studio-model-menu-icon" aria-hidden="true">
          <component :is="item.icon" />
        </span>
        <span class="studio-model-menu-label">{{ item.label }}</span>
      </AppMenuItem>
    </AppMenu>
    <InspirationMenuPanel
      v-else-if="isIdeasMenu"
      :workspace-id="session.activeWorkspaceId"
      @nav-click="emit('nav-click', $event)"
    />
    <div v-else-if="isDashboardMenu" class="studio-dashboard-menu-panel">
      <section class="studio-dashboard-menu-section" aria-label="最近创作记录">
        <div class="studio-dashboard-menu-section-head">
          <strong>最近创作</strong>
          <AppButton
            class="studio-dashboard-menu-refresh"
            type="text"
            size="icon"
            aria-label="刷新最近创作"
            :disabled="recentWorksLoading"
            @click="loadRecentWorks(true)"
          >
            <RefreshCw />
          </AppButton>
        </div>

        <AppMenu v-if="recentWorks.length" class="studio-dashboard-menu-list" aria-label="最近创作记录">
          <AppMenuItem
            v-for="item in recentWorks"
            :key="`${item.contentKind || item.sourceType || 'work'}-${item.id || item.draftId || item.articleId || item.title}`"
            class="studio-dashboard-menu-item"
            @click="emit('nav-click', workPath(item))"
          >
            <span class="studio-dashboard-menu-icon" :class="{ sticker: isStickerRecentWork(item) }" aria-hidden="true">
              <Image v-if="isStickerRecentWork(item)" />
              <FileText v-else />
            </span>
            <span class="studio-dashboard-menu-copy">
              <strong>{{ recentWorkTitle(item) }}</strong>
              <span>{{ recentWorkMeta(item) }}</span>
            </span>
          </AppMenuItem>
        </AppMenu>

        <div v-else class="studio-dashboard-menu-empty" :class="{ loading: recentWorksLoading }">
          <strong>{{ recentWorksLoading ? "正在加载" : "最近创作记录" }}</strong>
          <p v-if="recentWorksLoading || recentWorksError">
            {{
              recentWorksLoading
                ? "正在读取你的最近作品。"
                : recentWorksError || "你最近创建或打开的作品会显示在这里。"
            }}
          </p>
        </div>
      </section>

      <AppButton class="studio-dashboard-menu-all" type="text" @click="emit('nav-click', '/drafts')">
        查看全部作品
      </AppButton>
    </div>
    <div v-else-if="isWorksMenu" class="studio-dashboard-menu-panel studio-works-menu-panel">
      <section class="studio-dashboard-menu-section" aria-label="收藏作品">
        <div class="studio-dashboard-menu-section-head">
          <strong>收藏作品</strong>
        </div>

        <AppMenu v-if="favoriteWorks.length" class="studio-dashboard-menu-list" aria-label="收藏作品列表">
          <AppMenuItem
            v-for="item in favoriteWorks"
            :key="favoriteWorkKey(item)"
            class="studio-dashboard-menu-item"
            @click="emit('nav-click', workPath(item))"
          >
            <span class="studio-dashboard-menu-icon" :class="{ sticker: isStickerRecentWork(item) }" aria-hidden="true">
              <Image v-if="isStickerRecentWork(item)" />
              <FileText v-else />
            </span>
            <span class="studio-dashboard-menu-copy">
              <strong>{{ recentWorkTitle(item) }}</strong>
              <span>{{ recentWorkMeta(item) }}</span>
            </span>
          </AppMenuItem>
        </AppMenu>

        <div v-else class="studio-dashboard-menu-empty" :class="{ loading: favoriteWorksLoading }">
          <strong>{{ favoriteWorksLoading ? "正在加载" : "暂无收藏作品" }}</strong>
          <p v-if="favoriteWorksLoading || favoriteWorksError">
            {{ favoriteWorksLoading ? "正在读取收藏作品。" : favoriteWorksError }}
          </p>
        </div>
      </section>

      <AppButton class="studio-dashboard-menu-all" type="text" @click="emit('nav-click', '/drafts')">
        查看全部作品
      </AppButton>
    </div>
    <AccountPlatformMenuPanel v-else-if="isSocialMediaMenu"
      :workspace-id="session.activeWorkspaceId" :route-query="routeQuery" @nav-click="emit('nav-click', $event)" />
    <div v-else-if="isAiToolsMenu" class="studio-ai-tools-menu-panel" aria-label="AI 工具菜单">
      <AppButton class="studio-ai-tools-submit" type="primary" @click="emit('nav-click', aiToolsSubmitPath)">
        <CirclePlus aria-hidden="true" />
        提交工具
      </AppButton>
      <AppMenu class="studio-ai-tools-menu-list">
        <section v-for="section in aiToolMenuSections" :key="section.key" class="studio-ai-tools-menu-section">
          <div class="studio-menu-area-label">{{ section.label }}</div>
          <AppMenuItem
            v-for="item in section.items"
            :key="item.key"
            class="studio-ai-tools-menu-item"
            :class="{ active: isAiToolMenuItemActive(item) }"
            :aria-current="isAiToolMenuItemActive(item) ? 'page' : undefined"
            @click="emit('nav-click', item.path)"
          >
            <span class="studio-ai-tools-menu-icon" aria-hidden="true">
              <component :is="item.icon" />
            </span>
            <span class="studio-ai-tools-menu-label">{{ item.label }}</span>
          </AppMenuItem>
        </section>
      </AppMenu>
    </div>
    <AppMenu v-else class="studio-menu-area-nav">
      <template v-for="group in navGroups" :key="group.label || 'main'">
        <div v-if="group.label" class="studio-menu-area-label">{{ group.label }}</div>
        <AppMenuItem
          v-for="item in group.items"
          :key="item.key"
          class="studio-menu-area-item"
          :class="{ active: activeNavKey === item.key }"
          :aria-current="activeNavKey === item.key ? 'page' : undefined"
          @click="emit('nav-click', item.path)"
        >
          <span class="studio-menu-area-icon" aria-hidden="true">
            <component
              :is="
                activeNavKey === item.key
                  ? item.activeIcon || item.icon || StudioNavFallbackIcon
                  : item.icon || StudioNavFallbackIcon
              "
            />
          </span>
          <span class="studio-menu-area-copy">
            <strong>{{ item.label }}</strong>
            <span>{{ item.note }}</span>
          </span>
        </AppMenuItem>
      </template>
    </AppMenu>
  </aside>
</template>
