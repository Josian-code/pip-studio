<script setup lang="ts">
import { computed, nextTick, onMounted, ref, watch } from "vue";
import { useRoute, useRouter } from "vue-router";
import { ChevronLeft, ChevronRight, Search, Star, Wrench } from "lucide-vue-next";
import { AppButton, AppInput, AppModal, AppSelect, AppTextarea, AppTooltip, PageSurface } from "@/shared/ui";

import {
  buildAiToolPath,
  normalizeAiToolRoute,
  type AiToolCategory,
  type AiToolItem,
  type AiToolScene,
  type AiToolSource,
} from "../config";
import { useAiToolsCatalogStore } from "../model/state/ai-tools.store";
import "../styles/AiToolsPageView.css";

defineOptions({ name: "AiToolsRouteView" });

type RecentToolFilter = "all" | AiToolSource;
type AiToolSceneTab = {
  count: number;
  key: string;
  label: string;
};
type AiToolGroup = {
  canExpand: boolean;
  category: AiToolCategory;
  scenes: AiToolSceneTab[];
  selectedScene: string;
  tools: AiToolItem[];
  visibleTools: AiToolItem[];
};

const TOOL_TYPE_VISIBLE_LIMIT = 18;

const route = useRoute();
const router = useRouter();
const aiToolsCatalogStore = useAiToolsCatalogStore();

const searchText = ref("");
const recentFilter = ref<RecentToolFilter>("all");
const selectedSceneByGroup = ref<Record<string, string>>({});
const submitForm = ref({
  category: "writing",
  description: "",
  name: "",
  scene: "assistant",
  url: "",
});
const submitMessage = ref("");
const workspaceScrollRef = ref<HTMLElement | null>(null);

const routeState = computed(() => normalizeAiToolRoute(route.query as Record<string, unknown>));
const aiToolCategories = computed(() => aiToolsCatalogStore.categories);
const aiToolScenes = computed(() => aiToolsCatalogStore.scenes);
const aiToolItems = computed(() => aiToolsCatalogStore.tools);
const externalCategories = computed(() =>
  aiToolCategories.value.filter((category) => category.source === "external" && category.key !== "all")
);
const internalCategories = computed(() =>
  aiToolCategories.value.filter((category) => category.source === "internal" && category.key !== "all")
);
const submitToolTypeOptions = computed(() => externalCategories.value.map((category) => ({ label: category.label, value: category.key })));
const submitSceneOptions = computed(() =>
  aiToolScenes.value
    .filter((scene) => scene.source === "external" && sceneMenuKeys(scene).includes(submitForm.value.category))
    .map((scene) => ({ label: scene.label, value: scene.key }))
);
const submitDialogOpen = computed({
  get: () => firstRouteQueryValue(route.query["submitTool"]) === "1" || firstRouteQueryValue(route.query["view"]) === "submit",
  set: (open: boolean) => {
    if (!open) closeSubmitDialog();
  },
});
const recentTabs = [
  { key: "all", label: "全部" },
  { key: "external", label: "三方工具" },
  { key: "internal", label: "站内工具" },
] satisfies Array<{ key: RecentToolFilter; label: string }>;
const isFavoritesView = computed(() => routeState.value.view === "favorites");
const detailCategory = computed(() =>
  isCategoryDetailView.value
    ? aiToolCategories.value.find(
        (category) => category.source === routeState.value.source && category.key === routeState.value.category
      )
    : undefined
);
const isCategoryDetailView = computed(() => routeState.value.view === "tools" && routeState.value.category !== "all");
const pageTitle = computed(() => detailCategory.value?.label || "AI工具");
const pageDescription = computed(() => {
  if (isFavoritesView.value) return "仅显示已收藏工具，按场景大类和具体场景分类展示。";
  if (detailCategory.value) return "";
  return "站外导航和站内工具按场景大类、具体场景分类组织。";
});
const activeAnchor = computed(() => {
  if (isCategoryDetailView.value) return "";
  const routeValue = routeState.value;
  if (routeValue.view === "favorites") return "recent";
  if (routeValue.category === "all") return "recent";
  return `${routeValue.source}-${routeValue.category}`;
});
const approvedTools = computed(() =>
  aiToolItems.value.filter((tool) => tool.reviewStatus !== "pending" && tool.reviewStatus !== "rejected")
);
const recentTools = computed(() =>
  approvedTools.value.filter(
    (tool) =>
      aiToolsCatalogStore.recentToolIds.includes(tool.id) &&
      (recentFilter.value === "all" || tool.source === recentFilter.value) &&
      toolMatchesKeyword(tool)
  )
);
const externalToolGroups = computed(() => buildToolGroups("external", externalCategories.value));
const internalToolGroups = computed(() => buildToolGroups("internal", internalCategories.value));
const sourceSections = computed(
  () =>
    [
      { key: "external", label: "站外工具", groups: externalToolGroups.value },
      { key: "internal", label: "站内工具", groups: internalToolGroups.value },
    ] satisfies Array<{ groups: AiToolGroup[]; key: AiToolSource; label: string }>
);
const visibleSourceSections = computed(() => sourceSections.value.filter((section) => section.groups.length > 0));
const detailCategoryTools = computed(() => {
  const category = detailCategory.value;
  if (!category) return [];
  return toolsByCategory(category.source, category.key);
});
const detailSceneTabs = computed(() => {
  const category = detailCategory.value;
  if (!category) return [];
  return sceneTabsForCategory(category.source, category.key, detailCategoryTools.value);
});
const selectedDetailScene = computed(() =>
  detailSceneTabs.value.some((scene) => scene.key === routeState.value.scene) ? routeState.value.scene : "all"
);
const detailTools = computed(() => {
  if (selectedDetailScene.value === "all") return detailCategoryTools.value;
  return detailCategoryTools.value.filter((tool) => toolSceneKeys(tool).includes(selectedDetailScene.value));
});
const hasVisibleTools = computed(
  () => externalToolGroups.value.some((group) => group.tools.length) || internalToolGroups.value.some((group) => group.tools.length)
);
const emptyDescription = computed(() => {
  if (isFavoritesView.value) {
    return searchText.value.trim() ? "当前收藏里没有匹配的工具。" : "收藏工具后会按工具类型显示在这里。";
  }
  return searchText.value.trim() ? "换一个关键词，或从左侧菜单选择其它工具类型。" : "平台审核通过的工具会显示在这里。";
});

function runTool(tool: AiToolItem) {
  if (tool.source === "external" && tool.url) {
    window.open(tool.url, "_blank", "noopener,noreferrer");
    return;
  }
  router.push(internalToolPath(tool));
}

function internalToolPath(tool: AiToolItem) {
  if (tool.category === "media") return "/materials";
  if (tool.id === "hotspot-radar") return "/ideas";
  if (tool.category === "publish") return "/drafts";
  return "/articles/new";
}

function searchTools() {
  searchText.value = searchText.value.trim();
  if (isCategoryDetailView.value) return;
  nextTick(() => scrollToAnchor(activeAnchor.value || "recent"));
}

function setRecentFilter(filter: RecentToolFilter) {
  recentFilter.value = filter;
  scrollToAnchor("recent");
}

function isFavoriteTool(tool: AiToolItem) {
  return aiToolsCatalogStore.isFavoriteTool(tool.id);
}

function toggleFavoriteTool(tool: AiToolItem) {
  aiToolsCatalogStore.toggleFavoriteTool(tool.id);
}

function handleToolCardKeydown(event: KeyboardEvent, tool: AiToolItem) {
  if (event.key !== "Enter" && event.key !== " ") return;
  event.preventDefault();
  runTool(tool);
}

function submitTool() {
  if (
    !submitForm.value.name.trim() ||
    !submitForm.value.url.trim() ||
    !submitForm.value.description.trim() ||
    !submitForm.value.category ||
    !submitForm.value.scene
  ) {
    submitMessage.value = "请补齐工具名称、工具链接、工具描述、场景大类和适用场景。";
    return;
  }
  submitMessage.value = "已提交审核，审核通过后会上架展示。";
}

function closeSubmitDialog() {
  const nextQuery = { ...route.query };
  delete nextQuery["submitTool"];
  if (firstRouteQueryValue(nextQuery["view"]) === "submit") {
    delete nextQuery["view"];
  }
  router.replace({ path: route.path, query: nextQuery });
}

function firstRouteQueryValue(value: unknown) {
  return Array.isArray(value) ? String(value[0] || "") : String(value || "");
}

function toolMatchesKeyword(tool: AiToolItem) {
  const keyword = searchText.value.trim().toLowerCase();
  if (!keyword) return true;
  return [tool.name, tool.description, tool.meta, tool.domain, ...tool.tags.map((tag) => tag.label)]
    .filter(Boolean)
    .join(" ")
    .toLowerCase()
    .includes(keyword);
}

function toolsByCategory(source: AiToolSource, category: string) {
  return approvedTools.value.filter(
    (tool) =>
      tool.source === source &&
      toolMenuKeys(tool).includes(category) &&
      (!isFavoritesView.value || aiToolsCatalogStore.isFavoriteTool(tool.id)) &&
      toolMatchesKeyword(tool)
  );
}

function groupKey(source: AiToolSource, category: string) {
  return `${source}-${category}`;
}

function setGroupScene(source: AiToolSource, category: string, scene: string) {
  selectedSceneByGroup.value = {
    ...selectedSceneByGroup.value,
    [groupKey(source, category)]: scene,
  };
}

function sceneTabsForCategory(source: AiToolSource, category: string, tools: AiToolItem[]) {
  const configuredScenes = aiToolScenes.value.filter((scene) => scene.source === source && sceneMenuKeys(scene).includes(category));
  const tabs: AiToolSceneTab[] = [
    {
      count: tools.length,
      key: "all",
      label: "全部",
    },
  ];

  configuredScenes.forEach((scene) => {
    tabs.push({
      count: tools.filter((tool) => toolSceneKeys(tool).includes(scene.key)).length,
      key: scene.key,
      label: scene.label,
    });
  });

  return tabs.filter((tab) => tab.key === "all" || tab.count > 0);
}

function selectedSceneForGroup(source: AiToolSource, category: string, tabs: AiToolSceneTab[]) {
  const selectedScene = selectedSceneByGroup.value[groupKey(source, category)] || "all";
  return tabs.some((tab) => tab.key === selectedScene) ? selectedScene : "all";
}

function buildToolGroups(source: AiToolSource, categories: AiToolCategory[]): AiToolGroup[] {
  return categories
    .map((category) => {
      const categoryTools = toolsByCategory(source, category.key);
      const scenes = sceneTabsForCategory(source, category.key, categoryTools);
      const selectedScene = selectedSceneForGroup(source, category.key, scenes);
      const sceneTools = selectedScene === "all" ? categoryTools : categoryTools.filter((tool) => toolSceneKeys(tool).includes(selectedScene));
      const visibleTools = sceneTools.slice(0, TOOL_TYPE_VISIBLE_LIMIT);

      return {
        canExpand: sceneTools.length > TOOL_TYPE_VISIBLE_LIMIT,
        category,
        scenes,
        selectedScene,
        tools: sceneTools,
        visibleTools,
      };
    })
    .filter((group) => group.tools.length > 0);
}

function toolMenuKeys(tool: AiToolItem) {
  if (tool.menuKeys?.length) return tool.menuKeys;
  return tool.categoryKeys.length ? tool.categoryKeys : tool.category ? [tool.category] : [];
}

function toolSceneKeys(tool: AiToolItem) {
  return tool.sceneKeys.length ? tool.sceneKeys : tool.scene ? [tool.scene] : [];
}

function sceneMenuKeys(scene: AiToolScene) {
  return scene.menuKeys?.length ? scene.menuKeys : scene.category ? [scene.category] : [];
}

function openCategoryDetail(source: AiToolSource, category: string, scene = "all") {
  router.push(buildAiToolPath({ source, category, scene }));
}

function openCatalogOverview() {
  router.push(buildAiToolPath({ category: "all", source: "external" }));
}

function setDetailScene(scene: string) {
  const category = detailCategory.value;
  if (!category) return;
  router.replace(buildAiToolPath({ source: category.source, category: category.key, scene }));
}

function scrollToAnchor(anchor: string) {
  if (!anchor) return;
  nextTick(() => {
    const container = workspaceScrollRef.value;
    if (!container) return;
    const target = container.querySelector<HTMLElement>(`[data-ai-tools-anchor="${anchor}"]`);
    if (!target) return;
    container.scrollTo({
      behavior: "smooth",
      top: Math.max(0, target.offsetTop),
    });
  });
}

async function loadToolCatalog() {
  await aiToolsCatalogStore.loadCatalog();
  if (isCategoryDetailView.value) return;
  scrollToAnchor(activeAnchor.value || "recent");
}

watch(
  submitToolTypeOptions,
  (options) => {
    if (!options.length) return;
    if (!options.some((option) => option.value === submitForm.value.category)) {
      submitForm.value.category = String(options[0]?.value || "");
    }
  },
  { immediate: true }
);

watch(
  submitSceneOptions,
  (options) => {
    if (!options.length) {
      submitForm.value.scene = "";
      return;
    }
    if (!options.some((option) => option.value === submitForm.value.scene)) {
      submitForm.value.scene = String(options[0]?.value || "");
    }
  },
  { immediate: true }
);

onMounted(() => {
  void loadToolCatalog();
});

watch(submitDialogOpen, (open) => {
  if (open) submitMessage.value = "";
});

watch(activeAnchor, (anchor) => {
  if (anchor) scrollToAnchor(anchor);
}, { immediate: true });
</script>

<template>
  <PageSurface class="ai-tools-page">
    <section class="ai-tools-page-head">
      <div class="ai-tools-title">
        <div class="ai-tools-title-row">
          <AppButton
            v-if="isCategoryDetailView"
            class="ai-tools-back-button"
            type="text"
            size="small"
            aria-label="返回AI工具总览"
            @click="openCatalogOverview"
          >
            <ChevronLeft aria-hidden="true" />
          </AppButton>
          <h1>{{ pageTitle }}</h1>
        </div>
        <p v-if="pageDescription">{{ pageDescription }}</p>
      </div>
      <div class="ai-tools-toolbar">
        <label class="studio-workspace-search ai-tools-search">
          <Search aria-hidden="true" />
          <AppInput
            v-model:value="searchText"
            type="search"
            placeholder="搜索工具"
            aria-label="搜索工具"
            @keydown.enter.prevent="searchTools"
          />
        </label>
        <AppButton class="ai-tools-toolbar-button studio-workspace-button-4char" type="primary" @click="searchTools">
          搜索
        </AppButton>
      </div>
    </section>

    <div ref="workspaceScrollRef" class="ai-tools-workspace-scroll">
      <section
        v-if="isCategoryDetailView && detailCategory"
        class="ai-tools-collection ai-tools-detail"
        :aria-label="`${detailCategory.label}工具列表`"
      >
        <section
          class="ai-tools-category ai-tools-detail-category"
          :class="[`is-${detailCategory.source}`, `is-${detailCategory.key}`]"
        >
          <div class="ai-tools-scene-tabs" :aria-label="`${detailCategory.label}场景分类`">
            <button
              v-for="scene in detailSceneTabs"
              :key="scene.key"
              type="button"
              class="ai-tools-scene-tab"
              :class="{ active: selectedDetailScene === scene.key }"
              @click="setDetailScene(scene.key)"
            >
              {{ scene.label }}
            </button>
          </div>

          <div v-if="detailTools.length" class="ai-tools-grid ai-tools-detail-grid" :aria-label="`${detailCategory.label}工具列表`">
            <AppTooltip
              v-for="tool in detailTools"
              :key="tool.id"
              :title="tool.description"
              placement="top"
            >
              <span
                class="ai-tool-card studio-card-base studio-card-base--interactive"
                role="button"
                tabindex="0"
                :aria-label="`打开${tool.name}`"
                @click="runTool(tool)"
                @keydown="handleToolCardKeydown($event, tool)"
              >
                <span v-if="tool.source === 'internal'" class="ai-tool-card-icon" aria-hidden="true">
                  <component :is="tool.icon || Wrench" />
                </span>
                <img v-else class="ai-tool-card-logo" :src="tool.logoUrl" :alt="tool.name" />
                <span class="ai-tool-card-main">
                  <strong>{{ tool.name }}</strong>
                  <span>{{ tool.description }}</span>
                </span>
                <button
                  class="ai-tool-favorite-button"
                  :class="{ active: isFavoriteTool(tool) }"
                  type="button"
                  :aria-label="isFavoriteTool(tool) ? `取消收藏${tool.name}` : `收藏${tool.name}`"
                  :aria-pressed="isFavoriteTool(tool)"
                  :title="isFavoriteTool(tool) ? '取消收藏' : '收藏工具'"
                  @click.stop="toggleFavoriteTool(tool)"
                  @keydown.stop
                >
                  <Star aria-hidden="true" />
                </button>
              </span>
            </AppTooltip>
          </div>
          <p v-else class="ai-tools-category-empty">没有匹配的工具。</p>
        </section>
      </section>

      <template v-else>
        <section
          class="ai-tools-collection ai-tools-recent"
          data-ai-tools-anchor="recent"
          aria-label="最近使用"
        >
        <div class="ai-tools-collection-head">
          <h2>最近使用</h2>
        </div>
        <div class="ai-tools-category-tabs" aria-label="最近使用分类">
          <button
            v-for="tab in recentTabs"
            :key="tab.key"
            type="button"
            class="ai-tools-category-tab"
            :class="{ active: recentFilter === tab.key }"
            @click="setRecentFilter(tab.key)"
          >
            {{ tab.label }}
          </button>
        </div>
        <div v-if="recentTools.length" class="ai-tools-recent-list">
          <button
            v-for="tool in recentTools"
            :key="tool.id"
            class="ai-tools-recent-item"
            type="button"
            @click="runTool(tool)"
          >
            <span v-if="tool.source === 'internal'" class="ai-tools-recent-icon" aria-hidden="true">
              <component :is="tool.icon || Wrench" />
            </span>
            <img v-else class="ai-tools-recent-logo" :src="tool.logoUrl" :alt="tool.name" />
            <span class="ai-tools-recent-copy">
              <strong>{{ tool.name }}</strong>
              <span>{{ tool.source === "internal" ? "站内工具" : tool.domain || "三方工具" }}</span>
            </span>
          </button>
        </div>
        <p v-else class="ai-tools-category-empty">暂无最近使用工具。</p>
        </section>

        <section
          v-for="sourceSection in visibleSourceSections"
          :key="sourceSection.key"
          class="ai-tools-collection"
          :data-ai-tools-anchor="sourceSection.key"
          :aria-label="sourceSection.label"
        >
        <div class="ai-tools-source-title">
          <h2>{{ sourceSection.label }}</h2>
        </div>
        <section
          v-for="group in sourceSection.groups"
          :key="`${sourceSection.key}-${group.category.key}`"
          class="ai-tools-category"
          :class="[`is-${sourceSection.key}`, `is-${group.category.key}`]"
          :data-ai-tools-anchor="`${sourceSection.key}-${group.category.key}`"
        >
          <div class="ai-tools-category-title">
            <h3>
              <span class="ai-tools-type-icon" aria-hidden="true">
                <component :is="group.category.icon" />
              </span>
              {{ group.category.label }}
            </h3>
            <AppButton
              v-if="group.canExpand"
              class="ai-tools-more-button"
              type="text"
              size="small"
              @click="openCategoryDetail(sourceSection.key, group.category.key, group.selectedScene)"
            >
              查看更多
              <ChevronRight aria-hidden="true" />
            </AppButton>
          </div>

          <div class="ai-tools-scene-tabs" :aria-label="`${group.category.label}场景分类`">
            <button
              v-for="scene in group.scenes"
              :key="scene.key"
              type="button"
              class="ai-tools-scene-tab"
              :class="{ active: group.selectedScene === scene.key }"
              @click="setGroupScene(sourceSection.key, group.category.key, scene.key)"
            >
              {{ scene.label }}
            </button>
          </div>

          <div v-if="group.visibleTools.length" class="ai-tools-grid" :aria-label="`${group.category.label}工具列表`">
            <AppTooltip
              v-for="tool in group.visibleTools"
              :key="tool.id"
              :title="tool.description"
              placement="top"
            >
              <span
                class="ai-tool-card studio-card-base studio-card-base--interactive"
                role="button"
                tabindex="0"
                :aria-label="`打开${tool.name}`"
                @click="runTool(tool)"
                @keydown="handleToolCardKeydown($event, tool)"
              >
                <span v-if="tool.source === 'internal'" class="ai-tool-card-icon" aria-hidden="true">
                  <component :is="tool.icon || Wrench" />
                </span>
                <img v-else class="ai-tool-card-logo" :src="tool.logoUrl" :alt="tool.name" />
                <span class="ai-tool-card-main">
                  <strong>{{ tool.name }}</strong>
                  <span>{{ tool.description }}</span>
                </span>
                <button
                  class="ai-tool-favorite-button"
                  :class="{ active: isFavoriteTool(tool) }"
                  type="button"
                  :aria-label="isFavoriteTool(tool) ? `取消收藏${tool.name}` : `收藏${tool.name}`"
                  :aria-pressed="isFavoriteTool(tool)"
                  :title="isFavoriteTool(tool) ? '取消收藏' : '收藏工具'"
                  @click.stop="toggleFavoriteTool(tool)"
                  @keydown.stop
                >
                  <Star aria-hidden="true" />
                </button>
              </span>
            </AppTooltip>
          </div>
          <p v-else class="ai-tools-category-empty">没有匹配的工具。</p>
        </section>
        </section>

        <section v-if="!hasVisibleTools" class="ai-tools-empty studio-card-base" aria-live="polite">
          <Star aria-hidden="true" />
          <strong>没有匹配的工具</strong>
          <p>{{ emptyDescription }}</p>
        </section>
      </template>
    </div>

    <AppModal
      v-model:open="submitDialogOpen"
      title="提交工具"
      description="提交你希望上架给其他用户使用的站外工具，平台审核通过后会挂到工具库。"
      size="md"
      cancel-text="取消"
      ok-text="提交审核"
      body-class="ai-tools-submit-modal-body"
      @ok="submitTool"
    >
      <div class="ai-tools-submit-fields">
        <label class="ai-tools-field">
          <span class="ai-tools-field-label">工具名称</span>
          <AppInput v-model:value="submitForm.name" placeholder="例如：某某 AI 写作" />
        </label>
        <label class="ai-tools-field">
          <span class="ai-tools-field-label">工具链接</span>
          <AppInput v-model:value="submitForm.url" placeholder="https://example.com" />
        </label>
        <label class="ai-tools-field">
          <span class="ai-tools-field-label">工具描述</span>
          <AppTextarea
            v-model:value="submitForm.description"
            class="ai-tools-submit-description"
            :rows="3"
            placeholder="简单说明工具能力、适合人群和主要使用场景。"
          />
        </label>
        <label class="ai-tools-field">
          <span class="ai-tools-field-label">场景大类</span>
          <AppSelect
            v-model:value="submitForm.category"
            class="studio-workspace-select ai-tools-submit-select"
            popup-class-name="studio-workspace-select-popover"
            :options="submitToolTypeOptions"
            placeholder="选择场景大类"
            size="middle"
          />
        </label>
        <label class="ai-tools-field">
          <span class="ai-tools-field-label">适用场景</span>
          <AppSelect
            v-model:value="submitForm.scene"
            class="studio-workspace-select ai-tools-submit-select"
            popup-class-name="studio-workspace-select-popover"
            :options="submitSceneOptions"
            :disabled="!submitSceneOptions.length"
            placeholder="选择适用场景"
            size="middle"
          />
        </label>
        <p v-if="submitMessage" class="ai-tools-submit-message">{{ submitMessage }}</p>
      </div>
    </AppModal>
  </PageSurface>
</template>
