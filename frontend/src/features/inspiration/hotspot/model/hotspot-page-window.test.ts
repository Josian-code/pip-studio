import { describe, expect, it } from "vitest";
import type { InspirationIdea } from "@/entities/inspiration";
import { HotspotPageWindow } from "./hotspot-page-window";

const page = (offset: number): InspirationIdea[] => Array.from({ length: 30 }, (_, index) => ({
  id: offset + index + 1, title: `新闻 ${offset + index + 1}`,
}));
const pagination = (offset: number) => ({ offset, limit: 30, nextOffset: offset + 30, hasMore: true, total: 9000 });

describe("HotspotPageWindow", () => {
  it("bounds loaded pages and reloads an evicted page without losing forward pagination", () => {
    const window = new HotspotPageWindow();
    window.apply(page(0), pagination(0), "replace", 0);
    for (let offset = 30; offset < 3000; offset += 30) {
      const result = window.apply(page(offset), pagination(offset), "append", offset);
      expect(result.items.length).toBeLessThanOrEqual(300);
    }
    expect(window.firstOffset).toBe(2700);
    expect(window.previousOffset).toBe(2670);
    const result = window.apply(page(2670), pagination(2670), "prepend", 2670);
    expect(result.items[0]?.id).toBe(2671);
    expect(result.items.at(-1)?.id).toBe(2970);
    expect(result.pagination.nextOffset).toBe(2970);
    expect(result.items).toHaveLength(300);
  });

  it("keeps refresh data newest and bounds repeatedly arriving items", () => {
    const window = new HotspotPageWindow();
    window.apply([{ id: 1, title: "旧标题" }, { id: 2 }], pagination(0), "replace", 0);
    const first = window.apply([{ id: 3 }, { id: 1, title: "新标题" }], pagination(0), "refresh", 0);
    expect(first.items.map((item) => item.id)).toEqual([3, 1, 2]);
    expect(first.items[1]?.title).toBe("新标题");
    for (let index = 10; index < 1000; index++) {
      const result = window.apply([{ id: index }], pagination(0), "refresh", 0);
      expect(result.items.length).toBeLessThanOrEqual(60);
    }
  });

  it("updates overlapping items and leaves append offset at the last page on refresh", () => {
    const window = new HotspotPageWindow();
    window.apply(page(0), pagination(0), "replace", 0);
    window.apply([{ id: 1, title: "updated" }, ...page(30)], pagination(30), "append", 30);
    const result = window.apply([{ id: 2, title: "refreshed" }], pagination(0), "refresh", 0);
    expect(result.pagination.nextOffset).toBe(60);
    expect(result.items.find((item) => item.id === 1)?.title).toBe("updated");
    expect(result.items.filter((item) => item.id === 1)).toHaveLength(1);
  });

  it("does not backtrack a shuffle until its own first page has been evicted", () => {
    const window = new HotspotPageWindow();
    window.apply(page(300), pagination(300), "replace", 300);
    expect(window.previousOffset).toBeNull();
    window.apply(page(0), pagination(0), "replace", 0);
    expect(window.firstOffset).toBe(0);
    expect(window.previousOffset).toBeNull();
  });
});
