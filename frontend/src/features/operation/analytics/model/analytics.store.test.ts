import { createPinia, setActivePinia } from "pinia";
import { describe, expect, it, vi } from "vitest";
import { analyticsApi, type Board, type Overview } from "../api/analytics.api";
import { useAnalyticsStore } from "./analytics.store";

describe("运营空间切换", () => {
  it("切换空间时清除看板、可写标记和平台筛选，旧响应不能覆盖当前结果", async () => {
    setActivePinia(createPinia());
    const store = useAnalyticsStore();
    let finish: (value: Board) => void = () => {};
    const first = new Promise<Board>((resolve) => {
      finish = resolve;
    });
    const current: Board = {
      accounts: [],
      endDate: "2026-01-10",
      startDate: null,
      writable: false,
      posts: 0,
      groups: 0,
      daily: [],
      formats: [],
      categories: [],
      receipts: [],
    };
    const spy = vi.spyOn(analyticsApi, "board").mockReturnValueOnce(first).mockResolvedValueOnce(current);
    try {
      store.reset("42");
      const stale = store.loadBoard({ platformKey: "wechat_mp" });
      store.reset("43");
      await store.loadBoard({ days: 0 });
      finish({ ...current, writable: true, posts: 100 });
      await stale;
      expect(spy.mock.calls[0]?.[2]?.aborted).toBe(true);
      expect(store.range).toMatchObject({ days: 0, platformKey: "", accountId: "" });
      expect(store.board).toEqual(current);
      expect(store.writable).toBe(false);
      store.reset();
      expect(store.board).toBeNull();
    } finally {
      spy.mockRestore();
    }
  });

  it("旧空间请求即使最后成功也不会覆盖当前空间或恢复写权限", async () => {
    setActivePinia(createPinia());
    const store = useAnalyticsStore();
    let finish: (value: Overview) => void = () => {};
    const first = new Promise<Overview>((resolve) => {
      finish = resolve;
    });
    const current = { writable: false, endDate: "2024-03-01", accounts: [], works: { records: [], totalCount: 0 } };
    const spy = vi.spyOn(analyticsApi, "overview").mockReturnValueOnce(first).mockResolvedValueOnce(current);
    try {
      store.reset("42");
      const pending = store.load();
      store.reset("43");
      await store.load();
      finish({ ...current, writable: true, works: { records: [], totalCount: 10 } });
      await pending;
      expect(store.data).toEqual(current);
      expect(store.writable).toBe(false);
      expect(spy.mock.calls[0]?.[2]?.aborted).toBe(true);
    } finally {
      spy.mockRestore();
    }
  });
});
