type HotspotIdentity = {
  id?: unknown | undefined;
  title?: unknown | undefined;
};

type HotspotItem = HotspotIdentity & {
  displayTitle?: unknown | undefined;
  translatedTitle?: unknown | undefined;
  source?: unknown | undefined;
  region?: unknown | undefined;
};

type HotspotSelectOption = {
  label: string;
  value: string;
};

type HotspotSelectOptionGroup = {
  label: string;
  options: HotspotSelectOption[];
};

export type HotspotPaginationRaw = {
  limit?: unknown | undefined;
  offset?: unknown | undefined;
  total?: unknown | undefined;
  nextOffset?: unknown | undefined;
  hasMore?: unknown | undefined;
} | null;

export type HotspotPagination = {
  limit: number;
  offset: number;
  total: number;
  nextOffset: number;
  hasMore: boolean;
};

export function findHotspotByIdentity<T extends HotspotItem>(
  hotspots: T[] = [],
  { id = "", title = "" }: HotspotIdentity = {}
): T | null {
  const idText = String(id || "").trim();
  const titleText = String(title || "").trim();
  if (!idText && !titleText) return null;
  return (
    (hotspots || []).find((item) => {
      const candidates = [item.id, item.title, item.displayTitle, item.translatedTitle].map((value) =>
        String(value || "").trim()
      );
      return (idText && candidates.includes(idText)) || (titleText && candidates.includes(titleText));
    }) || null
  );
}

export function buildHotspotSelectOptions(
  hotspots: HotspotItem[] = []
): HotspotSelectOptionGroup[] | HotspotSelectOption[] {
  const domestic: HotspotSelectOption[] = [];
  const international: HotspotSelectOption[] = [];
  for (const item of hotspots || []) {
    const displayTitle = item.displayTitle || item.translatedTitle || item.title;
    const option = {
      label: [displayTitle, item.source].filter(Boolean).join(" · "),
      value: String(item.id || item.title || displayTitle),
    };
    if (item.region === "domestic") {
      domestic.push(option);
    } else {
      international.push(option);
    }
  }
  const groups: HotspotSelectOptionGroup[] = [];
  if (domestic.length) {
    groups.push({ label: "国内热点", options: domestic });
  }
  if (international.length) {
    groups.push({ label: "国外热点", options: international });
  }
  return groups.length ? groups : [...domestic, ...international];
}

export function normalizeHotspotPagination(
  raw: HotspotPaginationRaw,
  loadedCount = 0,
  pageSize = 10
): HotspotPagination {
  const limit = Number(raw?.limit || pageSize);
  const offset = Number(raw?.offset || 0);
  const total = Number(raw?.total || loadedCount);
  const nextOffset = Number(raw?.nextOffset ?? offset + loadedCount);
  return {
    limit,
    offset,
    total,
    nextOffset,
    hasMore: Boolean(raw?.hasMore ?? nextOffset < total),
  };
}

export function appendUniqueHotspots<T extends HotspotItem>(target: T[] = [], items: T[] = []) {
  const seen = new Set((target || []).map((item) => String(item.id || item.title || item.displayTitle || "")));
  for (const item of items || []) {
    const key = String(item?.id || item?.title || item?.displayTitle || "");
    if (!key || seen.has(key)) continue;
    seen.add(key);
    target.push(item);
  }
  return target;
}
