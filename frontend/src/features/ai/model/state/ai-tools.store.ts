import { computed, ref } from "vue";
import { defineStore } from "pinia";

import { fetchAiToolCatalog } from "../../api";
import { resolveAiToolIcon, type AiToolCatalog, type AiToolMenuSection } from "../../config";
import type {
  AiToolCatalogPayload,
  AiToolCategoryPayload,
  AiToolItemPayload,
  AiToolMenuSectionPayload,
} from "../../api";
import type { AiToolCategory, AiToolItem, AiToolScene } from "../../config";

function createEmptyCatalog(): AiToolCatalog {
  return {
    categories: [],
    menuSections: [],
    recentToolIds: [],
    routeMeta: {},
    scenes: [],
    tools: [],
  };
}

function hydrateCategory(category: AiToolCategoryPayload): AiToolCategory {
  const iconKey = String(category.iconKey || "");
  return {
    description: String(category.description || ""),
    icon: resolveAiToolIcon(iconKey),
    iconKey,
    key: String(category.key || ""),
    label: String(category.label || ""),
    source: category.source === "internal" ? "internal" : "external",
  };
}

function hydrateMenuSection(section: AiToolMenuSectionPayload): AiToolMenuSection {
  return {
    key: String(section.key || ""),
    label: String(section.label || ""),
    items: (section.items || []).map((item) => {
      const iconKey = String(item.iconKey || "");
      return {
        category: item.category,
        icon: resolveAiToolIcon(iconKey),
        iconKey,
        key: String(item.key || ""),
        label: String(item.label || ""),
        path: String(item.path || ""),
        source: item.source === "internal" || item.source === "external" ? item.source : undefined,
        view: item.view === "favorites" ? "favorites" : "tools",
      };
    }),
  };
}

function hydrateScene(scene: AiToolScene): AiToolScene {
  const category = String(scene.category || "");
  return {
    category,
    key: String(scene.key || ""),
    label: String(scene.label || ""),
    mediaTypes: normalizeStringList(scene.mediaTypes),
    menuKeys: normalizeStringList(scene.menuKeys, category),
    source: scene.source === "internal" ? "internal" : "external",
  };
}

function hydrateTool(tool: AiToolItemPayload): AiToolItem {
  const iconKey = String(tool.iconKey || "");
  const category = String(tool.category || "");
  const scene = String(tool.scene || "");
  const fallbackCategoryKeys = normalizeStringList(tool.categoryKeys, category);
  const menuKeys = normalizeStringList(tool.menuKeys);
  const categoryKeys = menuKeys.length ? menuKeys : fallbackCategoryKeys;
  return {
    actionLabel: String(tool.actionLabel || ""),
    category,
    categoryKeys,
    description: String(tool.description || ""),
    domain: tool.domain,
    favorite: Boolean(tool.favorite),
    icon: iconKey ? resolveAiToolIcon(iconKey) : undefined,
    iconKey,
    id: String(tool.id || ""),
    logoUrl: normalizeLogoUrl(tool.logoUrl),
    mediaTypes: normalizeStringList(tool.mediaTypes),
    meta: String(tool.meta || ""),
    menuKeys: categoryKeys,
    name: String(tool.name || ""),
    reviewStatus: normalizeReviewStatus(tool.reviewStatus),
    scene,
    sceneKeys: normalizeStringList(tool.sceneKeys, scene),
    source: tool.source === "internal" ? "internal" : "external",
    tags: Array.isArray(tool.tags) ? tool.tags : [],
    url: tool.url,
  };
}

function hydrateCatalog(payload: AiToolCatalogPayload = {}): AiToolCatalog {
  return {
    categories: (payload.categories || []).map(hydrateCategory),
    menuSections: (payload.menuSections || []).map(hydrateMenuSection),
    recentToolIds: (payload.recentToolIds || []).map(String),
    routeMeta: payload.routeMeta || {},
    scenes: (payload.scenes || []).map(hydrateScene),
    tools: (payload.tools || []).map(hydrateTool),
  };
}

function normalizeReviewStatus(value: unknown): AiToolItem["reviewStatus"] {
  if (value === "approved" || value === "pending" || value === "rejected") {
    return value;
  }
  return undefined;
}

function normalizeStringList(value: unknown, fallback = "") {
  const values = Array.isArray(value) ? value : [];
  const result = values.map((item) => String(item || "").trim()).filter(Boolean);
  const fallbackValue = fallback.trim();
  return result.length || !fallbackValue ? result : [fallbackValue];
}

function normalizeLogoUrl(value: unknown) {
  const text = String(value || "").trim();
  if (!text) return undefined;
  if (/^(?:https?:)?\/\//i.test(text) || /^(?:data|blob):/i.test(text)) return text;

  const appBase = String(import.meta.env.BASE_URL || "/").replace(/\/?$/, "/");
  if (text.startsWith("assets/")) {
    return `${appBase}${text}`;
  }
  if (text.startsWith("/assets/")) {
    return `${appBase}${text.slice(1)}`;
  }
  return text;
}

export const useAiToolsCatalogStore = defineStore("aiToolsCatalog", () => {
  const catalog = ref<AiToolCatalog>(createEmptyCatalog());
  const loading = ref(false);
  const loaded = ref(false);
  const error = ref("");
  const favoriteIds = ref(new Set<string>());
  const defaultsApplied = ref(false);

  const categories = computed(() => catalog.value.categories);
  const menuSections = computed(() => catalog.value.menuSections);
  const recentToolIds = computed(() => catalog.value.recentToolIds);
  const routeMeta = computed(() => catalog.value.routeMeta);
  const scenes = computed(() => catalog.value.scenes);
  const tools = computed(() => catalog.value.tools);

  async function loadCatalog(force = false) {
    if (loading.value) return;
    if (loaded.value && !force) return;

    loading.value = true;
    error.value = "";
    try {
      catalog.value = hydrateCatalog(await fetchAiToolCatalog());
      applyDefaultFavorites();
      loaded.value = true;
    } catch (err) {
      error.value = err instanceof Error ? err.message : "AI 工具目录加载失败";
      catalog.value = createEmptyCatalog();
    } finally {
      loading.value = false;
    }
  }

  function applyDefaultFavorites() {
    if (defaultsApplied.value) return;
    favoriteIds.value = new Set(catalog.value.tools.filter((item) => item.favorite).map((item) => item.id));
    defaultsApplied.value = true;
  }

  function isFavoriteTool(toolId: string) {
    return favoriteIds.value.has(toolId);
  }

  function toggleFavoriteTool(toolId: string) {
    const nextIds = new Set(favoriteIds.value);
    if (nextIds.has(toolId)) {
      nextIds.delete(toolId);
    } else {
      nextIds.add(toolId);
    }
    favoriteIds.value = nextIds;
  }

  return {
    categories,
    error,
    favoriteIds,
    loadCatalog,
    loaded,
    loading,
    menuSections,
    recentToolIds,
    routeMeta,
    scenes,
    tools,
    isFavoriteTool,
    toggleFavoriteTool,
  };
});
