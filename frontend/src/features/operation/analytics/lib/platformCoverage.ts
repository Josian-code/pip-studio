import { destinationLabel, publishDestinations } from "@/shared/config/publishDestinations";
import type { Account } from "../api/analytics.api";

export const sourceLabels = {
  sent: "可核对发送",
  api: "有接口线索",
  report: "有报表示例",
  unknown: "尚未核实",
};
type Source = keyof typeof sourceLabels;

// 只说明公开资料中可核实的指标范围，不参与发布放行、权限判断或作品匹配。
// 依据与限制见 docs/product-planning/运营平台数据能力矩阵.md。
const evidence: Record<string, [Source, string]> = {
  telegram: [
    "sent",
    "首条消息编号可核对，整组相册计一条。机器人可查频道成员数、订阅部分表情变化，不能直接回查逐条阅读。",
  ],
  wechat_mp: ["api", "部分群发图文有阅读、分享、收藏和账号用户统计。草稿编号不能直接查阅读。"],
  douyin: ["api", "官方分享流程能回传视频编号，点赞和评论需核实权限。图文交接没有这个回调。"],
  xiaohongshu: ["report", "笔记报表可含曝光、观看、点赞、评论、收藏、分享和涨粉。需先取得本站发布的笔记编号。"],
  wechat_channels: ["report", "有视频明细报表案例。视频编号、播放和互动字段需按实际导出核实，图片交接不适用。"],
  kuaishou: ["api", "授权视频可查观看、点赞和评论，账号可查粉丝。当前图片交接缺少视频编号。"],
  bilibili: ["api", "授权视频稿件有播放、赞评、收藏、分享、投币、弹幕和账号粉丝。专栏与动态需另核。"],
  weibo: ["api", "微博动态可评估转发、评论、表态和账号粉丝。长文阅读需另核。"],
  cnblogs: ["api", "站点列表有阅读、推荐、评论字段，不能保证每篇都可按编号查询。"],
  yuque: ["api", "开源 SDK 定义了文档阅读、点赞、评论，需验证知识库权限和实际返回字段。"],
  csdn: ["unknown", "有公开账号浏览和获赞统计示例，未核实可按本站发布的单篇文章稳定取数。"],
  juejin: ["unknown", "有账号文章数、获赞、浏览量和收藏统计示例，尚未核实能否按本站发布记录获取单篇数据。"],
  substack: ["unknown", "可评估作者后台的单篇表现，未核实稳定的官方统计接口或导出格式。"],
  tiktok: ["api", "公开视频可查播放、赞评分享，粉丝需单独授权。图片帖子覆盖待核。"],
  youtube: ["api", "视频有观看、赞评，频道有订阅统计。当前无本站视频发送通道。"],
  facebook: ["api", "公共主页帖文可评估触达、表态与点击，视频另有播放统计。需主页洞察权限。"],
  instagram: ["api", "专业账号的媒体洞察可含观看、触达、赞评、分享和收藏，按作品形式返回。"],
  threads: ["api", "帖子洞察有浏览、点赞、回复、转帖、引用，需单独开通洞察权限。"],
  x: ["api", "帖子可评估展示、赞、回复、转帖、引用和书签，受应用访问权限及用量限制。"],
  pinterest: ["api", "自有 Pin 可查展示、点击、外链点击、保存。区间统计不能直接当累计值。"],
  linkedin: ["api", "个人帖子和组织主页权限不同，可评估展示、触达、表态、评论、转发。"],
  wordpress: ["api", "WordPress.com 单篇统计可含浏览、点赞、评论。需站点统计访问权。"],
  devto: ["api", "作者文章可评估浏览、反应、评论、阅读列表收藏，需验证作者权限。"],
  hashnode: ["api", "文章可评估浏览、反应和回复，反应次数与点赞人数口径不同。"],
  blogger: ["api", "博文可查评论总数，博客总浏览量不能分配给单篇。"],
  tumblr: ["api", "可核对帖子互动、点赞和转博，不能据此推算阅读。"],
  reddit: ["api", "可评估帖子得分、评论和赞成比例，得分不能当点赞数。"],
  bluesky: ["api", "可评估点赞、回复、转帖和引用，需保留完整帖子标识。"],
  medium: ["unknown", "官方旧版 API 已停止支持，未核实可用的替代统计接口。"],
  mastodon: ["api", "实例可提供收藏、转嘟和回复，跨实例数据可能不完整。"],
};

export function platformCoverage(accounts: Pick<Account, "platformKey" | "platformName">[]) {
  const names = new Map([
    ["telegram", "Telegram 频道"],
    ["wechat_mp", "微信公众号"],
  ]);
  for (const [key, item] of Object.entries(publishDestinations)) names.set(key, item.name);
  names.set("youtube", "YouTube");
  for (const a of accounts) if (!names.has(a.platformKey)) names.set(a.platformKey, a.platformName);
  return Array.from(names, ([key, name]) => {
    const [source, detail] = Object.prototype.hasOwnProperty.call(evidence, key)
      ? evidence[key]!
      : (["unknown", "尚未核实可用于自有作品的统计接口或稳定报表。"] as const);
    const channel = destinationLabel(key);
    return { key, name, source, detail, channel: channel === "网页助手" ? "网页交接" : channel || "仅目录" };
  });
}
