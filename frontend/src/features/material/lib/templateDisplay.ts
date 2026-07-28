import { appendQuery } from "@/shared/lib/query";

import { ARTICLE_TEMPLATE_ENGINES } from "../config";
import type { TemplateRecord } from "../types";

type AssetPackLike = {
  template_meta?: {
    extraction_mode?: unknown | undefined;
    engine_version?: unknown | undefined;
  };
};

type AssetPreviewHintOptions = {
  pack?: AssetPackLike | null | undefined;
  loading?: unknown | undefined;
  error?: unknown | undefined;
};

export function previewUrl(item: TemplateRecord | null | undefined): string {
  if (!item?.["previewKind"] || !item?.["previewKey"]) return "";
  return appendQuery("/material/template/preview", {
    key: String(item["previewKey"]),
    kind: String(item["previewKind"]),
  });
}

export function isArticleTemplateEngine(engine: unknown): boolean {
  return ARTICLE_TEMPLATE_ENGINES.includes(String(engine || "").trim());
}

export function canRebuildTemplateAssets(item: TemplateRecord | null | undefined, isAdmin: unknown): boolean {
  const previewKind = String(item?.["previewKind"] || "").trim();
  return Boolean(isAdmin && assetPackKey(item) && ARTICLE_TEMPLATE_ENGINES.includes(previewKind));
}

export function assetPackKey(item: TemplateRecord | null | undefined): string {
  return String(item?.["previewKey"] || "").trim();
}

export function isAiAssetPack(pack: AssetPackLike | null | undefined): boolean {
  const mode = String(pack?.template_meta?.extraction_mode || "")
    .trim()
    .toLowerCase();
  const version = String(pack?.template_meta?.engine_version || "")
    .trim()
    .toLowerCase();
  return mode.includes("ai") || version.startsWith("template-asset-ai");
}

export function assetPreviewHint({ pack, loading, error }: AssetPreviewHintOptions): unknown {
  if (pack && !isAiAssetPack(pack)) {
    return "当前组件包建议执行 AI 提取。";
  }
  return loading ? "组件清单加载中" : error || "组件包暂时不可用";
}

export function buildSystemCategories(
  articleTemplates: { categories?: Array<{ name: string; count?: number | undefined }> | undefined } | undefined,
  builtInThemes: unknown[],
  systemTemplates: unknown[]
) {
  return [
    { name: "全部分类", count: systemTemplates.length },
    { name: "排版模板", count: builtInThemes.length },
    ...(articleTemplates?.categories || []).map((item) => ({ name: item.name, count: item.count || 0 })),
  ];
}

function includesKeyword(item: TemplateRecord | null | undefined, keyword: string, fields: string[]): boolean {
  if (!keyword) return true;
  return fields.some((field) =>
    String(item?.[field] || "")
      .toLowerCase()
      .includes(keyword)
  );
}

export function filterBuiltInThemes(items: TemplateRecord[] = [], keyword = "") {
  const normalizedKeyword = keyword.trim().toLowerCase();
  return items.filter((item) => includesKeyword(item, normalizedKeyword, ["label", "name", "description"]));
}

export function filterLearnedStyles(items: TemplateRecord[] = [], keyword = "") {
  const normalizedKeyword = keyword.trim().toLowerCase();
  return items.filter((item) => includesKeyword(item, normalizedKeyword, ["name", "themeKey", "notes", "sourceValue"]));
}

export function filterSystemTemplates(
  items: TemplateRecord[] = [],
  { keyword = "", selectedCategory = "全部分类" } = {}
) {
  const normalizedKeyword = keyword.trim().toLowerCase();
  return items.filter((item) => {
    if (selectedCategory === "排版模板" && isArticleTemplateEngine(item["engine"])) return false;
    if (
      !["全部分类", "排版模板"].includes(selectedCategory) &&
      (!isArticleTemplateEngine(item["engine"]) || item["category"] !== selectedCategory)
    ) {
      return false;
    }
    return includesKeyword(item, normalizedKeyword, ["label", "name", "description", "category"]);
  });
}
