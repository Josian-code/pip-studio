import { apiGet } from "@/shared/api/request";

import type {
  AiToolCategory,
  AiToolItem,
  AiToolMenuSection,
  AiToolRouteMeta,
  AiToolScene,
} from "../config";

export type AiToolCategoryPayload = Omit<AiToolCategory, "icon">;
export type AiToolMenuItemPayload = Omit<AiToolMenuSection["items"][number], "icon">;

export type AiToolMenuSectionPayload = {
  items?: AiToolMenuItemPayload[] | undefined;
  key?: string | undefined;
  label?: string | undefined;
};

export type AiToolItemPayload = Omit<AiToolItem, "icon">;

export type AiToolCatalogPayload = {
  categories?: AiToolCategoryPayload[] | undefined;
  menuSections?: AiToolMenuSectionPayload[] | undefined;
  recentToolIds?: string[] | undefined;
  routeMeta?: Record<string, AiToolRouteMeta> | undefined;
  scenes?: AiToolScene[] | undefined;
  tools?: AiToolItemPayload[] | undefined;
};

/**
 * 查询后端驱动的 AI 工具目录。
 * @returns AI 工具分类、场景、左侧菜单和工具卡片数据，不改变后端业务状态。
 */
export function fetchAiToolCatalog() {
  return apiGet<AiToolCatalogPayload>("/ai/tools/catalog");
}
