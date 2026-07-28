import type { Component } from "vue";
import {
  AudioLines,
  CirclePlus,
  Clapperboard,
  FilePenLine,
  Globe,
  Heading1,
  Image,
  ImagePlus,
  Layers,
  MessageSquareText,
  Palette,
  PenLine,
  Route,
  Search,
  Send,
  ShieldCheck,
  Sparkles,
  Star,
  TextSelect,
  Wrench,
} from "lucide-vue-next";

import { appendQuery } from "@/shared/lib/query";

export type AiToolSource = "external" | "internal";
export type AiToolView = "tools" | "favorites";
export type AiToolTagTone = "default" | "blue" | "green" | "orange" | "purple" | "red";

export type AiToolRouteState = {
  category: string;
  scene: string;
  source: AiToolSource;
  view: AiToolView;
};

export type AiToolMenuItem = {
  category?: string | undefined;
  icon: Component;
  iconKey: string;
  key: string;
  label: string;
  path: string;
  source?: AiToolSource | undefined;
  view: AiToolView;
};

export type AiToolMenuSection = {
  items: AiToolMenuItem[];
  key: string;
  label: string;
};

export type AiToolCategory = {
  description: string;
  icon: Component;
  iconKey: string;
  key: string;
  label: string;
  source: AiToolSource;
};

export type AiToolScene = {
  category: string;
  key: string;
  label: string;
  mediaTypes?: string[] | undefined;
  menuKeys?: string[] | undefined;
  source: AiToolSource;
};

export type AiToolTag = {
  label: string;
  tone?: AiToolTagTone | undefined;
};

export type AiToolItem = {
  actionLabel: string;
  category: string;
  categoryKeys: string[];
  description: string;
  domain?: string | undefined;
  favorite?: boolean | undefined;
  icon?: Component | undefined;
  iconKey?: string | undefined;
  id: string;
  logoUrl?: string | undefined;
  mediaTypes?: string[] | undefined;
  meta: string;
  menuKeys?: string[] | undefined;
  name: string;
  reviewStatus?: "approved" | "pending" | "rejected" | undefined;
  scene: string;
  sceneKeys: string[];
  source: AiToolSource;
  tags: AiToolTag[];
  url?: string | undefined;
};

export type AiToolRouteMeta = {
  description: string;
  tagLabels: AiToolTag[];
  title: string;
};

export type AiToolCatalog = {
  categories: AiToolCategory[];
  menuSections: AiToolMenuSection[];
  recentToolIds: string[];
  routeMeta: Record<string, AiToolRouteMeta>;
  scenes: AiToolScene[];
  tools: AiToolItem[];
};

const AI_TOOLS_PATH = "/ai-tools";

/**
 * AI 工具页默认路由。默认展示内容创作相关三方工具。
 */
export const DEFAULT_AI_TOOL_ROUTE: AiToolRouteState = {
  category: "all",
  scene: "all",
  source: "external",
  view: "tools",
};

/**
 * AI 工具图标映射。后端只返回稳定 iconKey，前端在这里统一映射为 lucide 组件。
 */
export const aiToolIconMap: Record<string, Component> = {
  AudioLines,
  CirclePlus,
  Clapperboard,
  FilePenLine,
  Globe,
  Heading1,
  Image,
  ImagePlus,
  Layers,
  MessageSquareText,
  Palette,
  PenLine,
  Route,
  Search,
  Send,
  ShieldCheck,
  Sparkles,
  Star,
  TextSelect,
  Wrench,
};

const fallbackAiToolRouteMeta: AiToolRouteMeta = {
  title: "创作工具总览",
  description: "三方工具只保留内容创作相关工具，按创作链路快速筛选。",
  tagLabels: [
    { label: "访问官网", tone: "blue" },
    { label: "收藏常用", tone: "green" },
    { label: "内容创作" },
  ],
};

/**
 * 按后端 iconKey 解析工具图标。
 * @param iconKey 后端返回的图标 Key。
 * @returns lucide 图标组件。
 */
export function resolveAiToolIcon(iconKey?: string | null): Component {
  const key = String(iconKey || "").trim();
  return (key ? aiToolIconMap[key] : null) || Wrench;
}

/**
 * 构造 AI 工具路由。
 * @param route 路由状态。
 * @returns 可直接跳转的前端路由路径。
 */
export function buildAiToolPath(route: Partial<AiToolRouteState> = {}): string {
  const view = normalizeAiToolView(route.view);
  if (view === "favorites") {
    return appendQuery(AI_TOOLS_PATH, { view });
  }

  return appendQuery(AI_TOOLS_PATH, {
    source: normalizeAiToolSource(route.source),
    category: normalizeAiToolCategory(route.category),
    ...(normalizeAiToolScene(route.scene) === "all" ? {} : { scene: normalizeAiToolScene(route.scene) }),
  });
}

/**
 * 构造提交工具弹框路由。
 * @param route 当前路由状态。
 * @returns 带 submitTool 标记的 AI 工具页路径。
 */
export function buildAiToolSubmitDialogPath(route: Partial<AiToolRouteState> = {}): string {
  if (normalizeAiToolView(route.view) === "favorites") {
    return appendQuery(AI_TOOLS_PATH, { view: "favorites", submitTool: "1" });
  }

  return appendQuery(AI_TOOLS_PATH, {
    source: normalizeAiToolSource(route.source),
    category: normalizeAiToolCategory(route.category),
    ...(normalizeAiToolScene(route.scene) === "all" ? {} : { scene: normalizeAiToolScene(route.scene) }),
    submitTool: "1",
  });
}

/**
 * 从路由 query 中归一化 AI 工具页状态。
 * @param query 路由 query。
 * @returns 归一化后的工具路由状态。
 */
export function normalizeAiToolRoute(query: Record<string, unknown> = {}): AiToolRouteState {
  const view = normalizeAiToolView(firstQueryValue(query["view"]));
  if (view === "favorites") {
    return {
      ...DEFAULT_AI_TOOL_ROUTE,
      view,
    };
  }

  return {
    category: normalizeAiToolCategory(firstQueryValue(query["category"])),
    scene: normalizeAiToolScene(firstQueryValue(query["scene"])),
    source: normalizeAiToolSource(firstQueryValue(query["source"])),
    view: "tools",
  };
}

/**
 * 根据后端路由元数据解析页面标题和标签。
 * @param route 当前工具路由状态。
 * @param routeMeta 后端返回的路由元数据字典。
 * @returns 匹配的页面元数据。
 */
export function resolveAiToolRouteMeta(
  route: AiToolRouteState,
  routeMeta: Record<string, AiToolRouteMeta> = {}
): AiToolRouteMeta {
  return routeMeta[`${route.source}:${route.category}`] || routeMeta[`${route.source}:all`] || fallbackAiToolRouteMeta;
}

function normalizeAiToolSource(value: unknown): AiToolSource {
  return value === "internal" ? "internal" : "external";
}

function normalizeAiToolView(value: unknown): AiToolView {
  if (value === "favorites") return value;
  return "tools";
}

function normalizeAiToolCategory(value: unknown): string {
  const nextValue = String(value || "all").trim();
  return nextValue || "all";
}

function normalizeAiToolScene(value: unknown): string {
  const nextValue = String(value || "all").trim();
  return nextValue || "all";
}

function firstQueryValue(value: unknown): unknown {
  return Array.isArray(value) ? value[0] : value;
}
