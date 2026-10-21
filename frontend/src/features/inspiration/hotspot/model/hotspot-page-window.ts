import { inspirationIdeaKey, normalizePagination } from "@/entities/inspiration";
import type { InspirationIdea } from "@/entities/inspiration";
import type { IdeasPayload } from "./types";

/** 热点内存窗口保留十页，每页最多保留一次刷新的旧项；上滑按原 offset 回读。 */
const MAX_CACHED_PAGES = 10;
const PAGE_SIZE = 30;
type Page = { items: InspirationIdea[]; pagination: ReturnType<typeof normalizePagination> };

export class HotspotPageWindow {
  private readonly pages = new Map<number, Page>();
  private originOffset = 0;

  get firstOffset(): number {
    return this.pages.size ? Math.min(...this.pages.keys()) : 0;
  }

  get previousOffset(): number | null {
    return this.firstOffset > this.originOffset ? Math.max(this.originOffset, this.firstOffset - PAGE_SIZE) : null;
  }

  private mergeRefresh(incoming: InspirationIdea[], previous: InspirationIdea[]) {
    const seen = new Set(incoming.map(inspirationIdeaKey));
    return [...incoming, ...previous.filter((item) => !seen.has(inspirationIdeaKey(item)))];
  }

  clear() {
    this.pages.clear();
  }

  apply(items: InspirationIdea[], pagination: IdeasPayload["pagination"], mode: "replace" | "append" | "prepend" | "refresh", offset: number) {
    if (mode === "replace") {
      this.clear();
      this.originOffset = offset;
    }
    const old = this.pages.get(offset);
    const merged = mode === "refresh" && old
      ? this.mergeRefresh(items, old.items).slice(0, PAGE_SIZE * 2)
      : items.slice(0, PAGE_SIZE * 2);
    const updates = new Map(items.map((item) => [inspirationIdeaKey(item), item]));
    for (const page of this.pages.values()) {
      page.items = page.items.map((item) => updates.get(inspirationIdeaKey(item)) || item);
    }
    this.pages.set(offset, { items: merged, pagination: normalizePagination(pagination, items.length, PAGE_SIZE) });
    const offsets = [...this.pages.keys()].sort((a, b) => a - b);
    while (offsets.length > MAX_CACHED_PAGES) {
      const removed = mode === "prepend" ? offsets.pop() : offsets.shift();
      if (removed !== undefined) this.pages.delete(removed);
    }
    const result: InspirationIdea[] = [];
    const seen = new Set<string>();
    for (const key of offsets) {
      for (const item of this.pages.get(key)!.items) {
        const identity = inspirationIdeaKey(item);
        if (!identity || seen.has(identity)) continue;
        seen.add(identity);
        result.push(item);
      }
    }
    return { items: result, pagination: this.pages.get(offsets[offsets.length - 1]!)!.pagination };
  }
}
