import { describe, expect, it } from "vitest";
import { byKind, chartData, format, reason, shiftDay, subtotal } from "./analytics";
import type { Account, Point, Post } from "../api/analytics.api";

describe("跨平台作品复盘", () => {
  it("按口径独立汇总，保留未知值、真实零和负增量", () => {
    const accounts = [
      {
        consumption: [
          { kind: "read", posts: 2, covered: 1, value: 0 },
          { kind: "play", posts: 1, covered: 0, value: null },
        ],
        values: { likes: -2 },
        coverage: { likes: 1 },
      },
      {
        consumption: [
          { kind: "watch", posts: 3, covered: 2, value: 240 },
          { kind: "read", posts: 1, covered: 1, value: 310 },
        ],
        values: { likes: null },
        coverage: { likes: 0 },
      },
    ] as Account[];
    expect(byKind(accounts)).toEqual([
      { kind: "read", posts: 3, covered: 2, value: 310 },
      { kind: "play", posts: 1, covered: 0, value: null },
      { kind: "watch", posts: 3, covered: 2, value: 240 },
    ]);
    expect(subtotal(accounts, "likes")).toEqual({ count: 1, value: -2 });
    expect(subtotal(accounts, "comments")).toEqual({ count: 0, value: null });
    expect([format(null), format(0), format(-2, "month"), format(240, "week")]).toEqual(["—", "0", "-2", "+240"]);
  });

  it("缺日时断开累计曲线，跨月按自然日计算", () => {
    const rows = [
      { date: "2024-03-03", values: { likes: 20 } },
      { date: "2024-03-02", values: { likes: 22 } },
      { date: "2024-02-29", values: { likes: 0 } },
    ] as Point[];
    expect(shiftDay("2024-03-01", -1)).toBe("2024-02-29");
    expect(chartData(rows, "likes").map(([time, value]) => [new Date(time).toISOString().slice(0, 10), value])).toEqual(
      [
        ["2024-02-29", 0],
        ["2024-03-01", null],
        ["2024-03-02", 22],
        ["2024-03-03", 20],
      ]
    );
  });

  it("区分未满首周、首周缺测和可用的零", () => {
    const post = { observedOn: "2024-03-18", endOn: "2024-03-14", values: {} } as Post;
    expect(reason(post, "first", "2024-03-13")).toBe("未满 7 天");
    expect(reason(post, "first", "2024-03-18")).toBe("缺首周数据");
    post.values.likes = 0;
    expect(reason(post, "first", "2024-03-18")).toBe("");
  });
});
