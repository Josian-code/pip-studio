import type { Account, Consumption, Metric, Period, Point, Post, ViewKind } from "../api/analytics.api";

export const periods: { value: Period; label: string }[] = [
  { value: "total", label: "累计" },
  { value: "week", label: "近 7 天" },
  { value: "month", label: "近 30 天" },
  { value: "first", label: "发布首周" },
];
export const contentTypes: Record<string, string> = {
  article: "图文",
  image: "图片",
  video: "视频",
  audio: "音频",
  unknown: "未分类",
};
export const kinds: Record<ViewKind, string> = { read: "阅读", watch: "观看", play: "播放" };
export const metrics: Record<Metric, string> = {
  views: "次数",
  likes: "点赞",
  comments: "评论",
  shares: "分享",
  favorites: "收藏",
};
export const keys = Object.keys(metrics) as Metric[];
export const interactions = keys.filter((key) => key !== "views");
export const sourceLabel = (type: string) => (type === "report" ? "报表导入" : "手工登记");
export const accountLabel = (a: Account | undefined) => (a ? a.platformName + " · " + a.name : "账号不可用");
export const accountOptions = (accounts: Account[]) =>
  accounts.map((a) => ({ value: a.accountId, label: accountLabel(a) }));
export const isDelta = (period: Period) => period === "week" || period === "month";
export const today = () => new Intl.DateTimeFormat("sv-SE", { timeZone: "Asia/Shanghai" }).format(new Date());
export const failure = (err: unknown) => (err instanceof Error && err.message ? err.message : "操作失败，请重试");
export const shiftDay = (date: string, days: number) =>
  new Date(Date.parse(date + "T00:00:00Z") + days * 86400000).toISOString().slice(0, 10);
export function format(value: number | null | undefined, period: Period = "total") {
  if (value == null) return "—";
  return (isDelta(period) && value > 0 ? "+" : "") + value.toLocaleString("zh-CN");
}

export function reason(post: Post, period: Period, end: string) {
  if (!post.observedOn) return "待补数据";
  if (period === "total") return post.observedOn < end ? "截至 " + post.observedOn : "";
  if (period === "first" && post.endOn > end) return "未满 7 天";
  if (post.observedOn < post.endOn) return period === "first" ? "缺首周数据" : "缺期末数据";
  if (keys.every((key) => post.values[key] == null)) {
    return period === "first" ? "缺首周数据" : post.baseOn ? "缺期初或同口径数据" : "暂无数据";
  }
  return "";
}

export function byKind(accounts: Account[]) {
  const totals = new Map<ViewKind, Consumption>();
  for (const account of accounts) {
    for (const item of account.consumption ?? []) {
      const total = totals.get(item.kind) ?? { kind: item.kind, value: null, posts: 0, covered: 0 };
      total.posts += item.posts;
      total.covered += item.covered;
      if (item.value != null) total.value = (total.value ?? 0) + item.value;
      totals.set(item.kind, total);
    }
  }
  return [...totals.values()];
}

export function subtotal(accounts: Account[], key: Metric) {
  const usable = accounts.filter((a) => a.values[key] != null);
  return {
    count: usable.reduce((n, a) => n + (a.coverage[key] ?? 0), 0),
    value: usable.length ? usable.reduce((n, a) => n + (a.values[key] ?? 0), 0) : null,
  };
}

/** 仅相邻自然日连线，缺测区间保持断开。 */
export function chartData(points: Point[], key: Metric) {
  const data: [number, number | null][] = [];
  for (const row of points.slice().reverse()) {
    const time = Date.parse(row.date + "T00:00:00Z");
    const previous = data.at(-1);
    if (previous && time - previous[0] > 86400000) data.push([previous[0] + 86400000, null]);
    data.push([time, row.values[key]]);
  }
  return data;
}
