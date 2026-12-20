import { describe, expect, it } from "vitest";
import { publishDestinations } from "@/shared/config/publishDestinations";
import { platformCoverage } from "./platformCoverage";
import { reason } from "./analytics";
import type { Post } from "../api/analytics.api";

describe("本站发布和平台数据范围", () => {
  it("完整覆盖交接目录，新增平台默认待核实，接口参考不等于已发送", () => {
    const rows = platformCoverage([
      { platformKey: "test_new", platformName: "新平台" },
      { platformKey: "test_new", platformName: "新平台" },
    ]);
    expect(rows.map((row) => row.key)).toEqual(expect.arrayContaining(Object.keys(publishDestinations)));
    expect(rows.filter((row) => row.source === "sent").map((row) => row.key)).toEqual(["telegram"]);
    expect(rows.filter((row) => row.key === "test_new")).toMatchObject([{ source: "unknown" }]);
    expect(rows.find((row) => row.key === "wechat_mp")?.channel).toBe("公众号草稿");
    expect(rows.find((row) => row.key === "xiaohongshu")?.source).toBe("report");
  });

  it("已发出但尚无观测值的作品显示待补数据", () => {
    expect(reason({ observedOn: null } as Post, "total", "2026-12-20")).toBe("待补数据");
  });
});
