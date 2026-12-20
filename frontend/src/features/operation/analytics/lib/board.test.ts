import { describe, expect, it } from "vitest";
import { audience, byPlatform, calendar, selectAccounts } from "./board";
import type { Account } from "../api/analytics.api";

describe("运营总览", () => {
  it("跨月补全每天的发布数，保留分平台条数和同稿组数", () => {
    const days = calendar([{ date: "2024-02-29", posts: 5, groups: 3 }], "2024-03-01", 7);
    expect(days).toHaveLength(7);
    expect(days[0]?.date).toBe("2024-02-24");
    expect(days.slice(-2)).toEqual([
      { date: "2024-02-29", posts: 5, groups: 3 },
      { date: "2024-03-01", posts: 0, groups: 0 },
    ]);
  });
  it("平台按账号合计，粉丝零与未登记独立处理", () => {
    const accounts = [
      { accountId: "1", platformName: "甲", platformKey: "a", posts: 7, followers: 0 },
      { accountId: "2", platformName: "甲", platformKey: "a", posts: 3, followers: null },
      { accountId: "3", platformName: "乙", platformKey: "b", posts: 1, followers: 25 },
    ] as Account[];
    const selected = selectAccounts(accounts, { accountId: "", platformKey: "a" });
    expect(byPlatform(selected)).toEqual([{ key: "a", name: "甲", posts: 10, accounts: 2 }]);
    expect(audience(selected)).toEqual({ value: 0, covered: 1 });
    expect(audience(selectAccounts(accounts, { accountId: "2", platformKey: "a" })).value).toBeNull();
  });
});
