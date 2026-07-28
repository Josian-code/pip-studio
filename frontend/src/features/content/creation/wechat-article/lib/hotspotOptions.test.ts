import { describe, expect, it } from "vitest";

import {
  appendUniqueHotspots,
  buildHotspotSelectOptions,
  findHotspotByIdentity,
  normalizeHotspotPagination,
} from "./hotspotOptions";

describe("hotspotOptions", () => {
  it("finds a hotspot by id, title, display title, or translated title", () => {
    const hotspots = [
      { id: 1, title: "raw-title", displayTitle: "展示标题", translatedTitle: "translated-title" },
      { id: "second", title: "another-title" },
    ];

    expect(findHotspotByIdentity(hotspots, { id: "1" })).toBe(hotspots[0]);
    expect(findHotspotByIdentity(hotspots, { title: "展示标题" })).toBe(hotspots[0]);
    expect(findHotspotByIdentity(hotspots, { title: "translated-title" })).toBe(hotspots[0]);
    expect(findHotspotByIdentity(hotspots, { id: "missing", title: "another-title" })).toBe(hotspots[1]);
    expect(findHotspotByIdentity(hotspots, {})).toBeNull();
  });

  it("builds domestic and international option groups without changing labels or values", () => {
    expect(
      buildHotspotSelectOptions([
        { id: 10, displayTitle: "国内标题", source: "微博", region: "domestic" },
        { title: "海外标题", source: "X", region: "international" },
        { translatedTitle: "默认国外标题", source: "Reddit" },
      ])
    ).toEqual([
      { label: "国内热点", options: [{ label: "国内标题 · 微博", value: "10" }] },
      {
        label: "国外热点",
        options: [
          { label: "海外标题 · X", value: "海外标题" },
          { label: "默认国外标题 · Reddit", value: "默认国外标题" },
        ],
      },
    ]);
  });

  it("normalizes pagination with existing loose fallback semantics", () => {
    expect(normalizeHotspotPagination({ limit: 0, offset: 0, total: 0 }, 4, 20)).toEqual({
      limit: 20,
      offset: 0,
      total: 4,
      nextOffset: 4,
      hasMore: false,
    });

    expect(normalizeHotspotPagination({ offset: 20, total: 50, nextOffset: 30, hasMore: 0 }, 10)).toEqual({
      limit: 10,
      offset: 20,
      total: 50,
      nextOffset: 30,
      hasMore: false,
    });
  });

  it("appends only unique hotspots and mutates the original list", () => {
    const target = [{ id: "a", title: "热点 A" }];
    const result = appendUniqueHotspots(target, [
      { id: "a", title: "重复热点" },
      { title: "热点 B" },
      { displayTitle: "热点 C" },
      { id: "", title: "", displayTitle: "" },
    ]);

    expect(result).toBe(target);
    expect(result).toEqual([{ id: "a", title: "热点 A" }, { title: "热点 B" }, { displayTitle: "热点 C" }]);
  });
});
