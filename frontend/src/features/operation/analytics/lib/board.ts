import { shiftDay } from "./analytics";
import type { Account, BoardFilter, PublicationDay } from "../api/analytics.api";

export const ranges = [
  { days: 7, label: "7 天" },
  { days: 30, label: "30 天" },
  { days: 90, label: "90 天" },
  { days: 0, label: "全部" },
];

export const palette = ["#4169e8", "#13a795", "#f0a038", "#9760de", "#97a3b4"];

/** 只在发布日历中补零。缺测的指标沿用接口空值。全部历史按 30 天翻看。 */
export function calendar(rows: PublicationDay[], end: string, days: number) {
  const byDate = new Map(rows.map((d) => [d.date, d]));
  return Array.from({ length: days || 30 }, (_, i) => {
    const date = shiftDay(end, i + 1 - (days || 30));
    return byDate.get(date) ?? { date, posts: 0, groups: 0 };
  });
}
export function selectAccounts(accounts: Account[], scope: Pick<BoardFilter, "accountId" | "platformKey">) {
  return accounts.filter(
    (a) =>
      (!scope.accountId || a.accountId === scope.accountId) &&
      (!scope.platformKey || a.platformKey === scope.platformKey)
  );
}
export function byPlatform(accounts: Account[]) {
  const totals = new Map<string, { key: string; name: string; posts: number; accounts: number }>();
  for (const a of accounts) {
    const value = totals.get(a.platformKey) ?? { key: a.platformKey, name: a.platformName, posts: 0, accounts: 0 };
    value.posts += a.posts;
    value.accounts++;
    totals.set(value.key, value);
  }
  return [...totals.values()].sort((a, b) => b.posts - a.posts);
}
export function audience(accounts: Account[]) {
  const known = accounts.filter((a) => a.followers != null);
  return { value: known.length ? known.reduce((n, a) => n + (a.followers ?? 0), 0) : null, covered: known.length };
}
export function percent(n: number, total: number) {
  return total ? ((100 * n) / total).toLocaleString("zh-CN", { maximumFractionDigits: 1 }) + "%" : "—";
}
