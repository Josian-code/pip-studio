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

function queryScalar(value: unknown): unknown {
  return Array.isArray(value) ? value[0] : value;
}

function firstQueryValue(...values: unknown[]): unknown {
  return values.map(queryScalar).find((value) => value !== undefined && value !== null && String(value).trim() !== "");
}

export function compactQuery(query: QueryRecord = {}) {
  return Object.fromEntries(
    Object.entries(query)
      .map(([key, value]) => [key, Array.isArray(value) ? value[0] : value])
      .filter(([, value]) => value !== undefined && value !== null && String(value).trim() !== "")
  );
}

export function buildStickerCreatorQuery(
  routeQuery: QueryRecord = {},
  form: ArticleCreatorForm = {},
  hotspot: HotspotLike | null = null
) {
  const query: QueryRecord = {};
  const sourceContentItemId = firstQueryValue(routeQuery["sourceContentItemId"]);
  if (sourceContentItemId) {
    query["sourceContentItemId"] = sourceContentItemId;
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
