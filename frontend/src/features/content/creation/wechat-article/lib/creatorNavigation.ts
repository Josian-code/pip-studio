import type { LocationQueryRaw } from "vue-router";

interface QueryRecord {
  [key: string]: unknown;
}

interface ArticleCreatorForm {
  customTitle?: unknown | undefined;
  hotspotId?: unknown | undefined;
  hotspotTitle?: unknown | undefined;
  keywords?: unknown | undefined;
  sourceExcerptManual?: unknown | undefined;
  sourceType?: unknown | undefined;
  sourceUrl?: unknown | undefined;
  [key: string]: unknown;
}

interface HotspotLike {
  displayTitle?: unknown | undefined;
  id?: unknown | undefined;
  title?: unknown | undefined;
  translatedTitle?: unknown | undefined;
  [key: string]: unknown;
}

function firstQueryValue(...values: unknown[]): unknown {
  return values.find((value) => value !== undefined && value !== null && String(value).trim() !== "");
}

type RouterQueryValue = LocationQueryRaw[string];

function isRouterQueryValue(value: unknown): value is RouterQueryValue {
  if (Array.isArray(value)) {
    return value.every((item) => item === undefined || item === null
      || typeof item === "string" || typeof item === "number");
  }
  return value === undefined || value === null || typeof value === "string" || typeof value === "number";
}

export function compactQuery(query: QueryRecord = {}): LocationQueryRaw {
  const result: LocationQueryRaw = {};
  for (const [key, value] of Object.entries(query)) {
    if (!isRouterQueryValue(value) || value === undefined || value === null || String(value).trim() === "") continue;
    result[key] = value;
  }
  return result;
}

export function buildStickerCreatorQuery(
  routeQuery: QueryRecord = {},
  form: ArticleCreatorForm = {},
  hotspot: HotspotLike | null = null
) {
  const query: QueryRecord = {};
  const sourceContentItemId = firstQueryValue(routeQuery["sourceContentItemId"]);
  if (sourceContentItemId) {
    return compactQuery({ workspaceId: routeQuery["workspaceId"], sourceContentItemId,
      sourceBodyId: routeQuery["sourceBodyId"], expectedSourceHash: routeQuery["expectedSourceHash"],
      sourceType: "material" });
  }
  const sourceType = String(form["sourceType"] || routeQuery["sourceType"] || "hotspot");
  query["sourceType"] = sourceType;
  if (sourceType === "hotspot") {
    query["hotspotId"] = hotspot?.id || form["hotspotId"] || routeQuery["hotspotId"] || "";
    query["hotspot"] =
      hotspot?.displayTitle ||
      hotspot?.translatedTitle ||
      hotspot?.title ||
      form.hotspotTitle ||
      routeQuery["hotspot"] ||
      "";
  } else if (sourceType === "title") {
    query["title"] = form.customTitle || routeQuery["title"] || "";
    query["keyPoints"] = form.keywords || routeQuery["keyPoints"] || "";
  } else if (sourceType === "link") {
    query["sourceUrl"] = form["sourceUrl"] || routeQuery["sourceUrl"] || "";
    query["title"] = form.customTitle || routeQuery["title"] || "";
    query["summary"] = form.sourceExcerptManual || routeQuery["summary"] || "";
  }
  return compactQuery(query);
}
