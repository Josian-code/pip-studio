import type { PlatformEntry } from "../model/platform.types";

/**
 * 后端平台标识到前端平台入口 key 的兼容映射。后端账号事实使用协议/存储口径，
 * 前端工作台统一使用平台入口 key 做展示、筛选和路由。
 */
const platformKeyAliases: Record<string, string> = {
  wechat_mp: "wechat-official",
  "wechat-mp": "wechat-official",
  wechat_official: "wechat-official",
  "wechat-official-account": "wechat-official",
  wechat_channels: "shipinhao",
  sohu_video: "sohu-video",
  qq_video: "qq-video",
  xiaohongshu_shop: "xiaohongshu-shop",
};

/**
 * 平台品牌资产及历史入口别名；运行时可选目录、名称和排序由后台提供。
 */
export const platformEntries: PlatformEntry[] = [
  {
    key: "wechat-official",
    label: "公众号",
    platformKey: "wechat_mp",
    contentType: "article",
    sceneKey: "wechat_mp.article",
    mark: "微",
    tone: "wechat",
    description: "MVP 可配置，可用于文章和贴图发布包",
    logoSrc: "微信公众号.png",
    mvpEnabled: true,
  },
  {
    key: "wechat-sticker",
    platformKey: "wechat_mp",
    label: "贴图号",
    mark: "贴",
    tone: "wechat",
    description: "公众号贴图创作与配置入口",
    logoSrc: "微信公众号.png",
    contentType: "image",
    sceneKey: "wechat_mp.newspic",
    mvpEnabled: true,
  },
  {
    key: "xiaohongshu",
    label: "小红书",
    mark: "红",
    tone: "xiaohongshu",
    description: "图集和文案交接，需在客户端完成发布",
    logoSrc: "小红书.png",
  },
  {
    key: "douyin",
    label: "抖音",
    mark: "抖",
    tone: "douyin",
    description: "图集和文案交接，视频发布暂未接入",
    logoSrc: "抖音.png",
  },
  {
    key: "kuaishou",
    label: "快手",
    mark: "快",
    tone: "kuaishou",
    description: "短视频账号，待接入",
    logoSrc: "快手.png",
  },
  {
    key: "shipinhao",
    platformKey: "wechat_channels",
    label: "微信视频号",
    mark: "视",
    tone: "shipinhao",
    description: "微信视频号，待接入",
    logoSrc: "视频号.png",
  },
  {
    key: "bilibili",
    label: "哔哩哔哩",
    mark: "B",
    tone: "bilibili",
    description: "视频账号，待接入",
    logoSrc: "哔哩哔哩.png",
  },
  {
    key: "baijia",
    label: "百家号",
    mark: "百",
    tone: "baijia",
    description: "资讯账号，待接入",
    logoSrc: "百家号.png",
  },
  {
    key: "toutiao",
    label: "头条号",
    mark: "头",
    tone: "toutiao",
    description: "资讯账号，待接入",
    logoSrc: "头条号.png",
  },
  {
    key: "weibo",
    label: "新浪微博",
    mark: "微",
    tone: "weibo",
    description: "微博账号，待接入",
    logoSrc: "新浪微博.png",
  },
  {
    key: "zhihu",
    label: "知乎",
    mark: "知",
    tone: "zhihu",
    description: "问答账号，待接入",
    logoSrc: "知乎.png",
  },
  {
    key: "sohu",
    label: "搜狐号",
    mark: "狐",
    tone: "sohu",
    description: "媒体账号，待接入",
    logoSrc: "搜狐号.png",
  },
  {
    key: "yidian",
    label: "一点号",
    mark: "1",
    tone: "yidian",
    description: "资讯账号，待接入",
    logoSrc: "一点号.png",
  },
  {
    key: "dayu",
    label: "大鱼号",
    mark: "鱼",
    tone: "dayu",
    description: "媒体账号，待接入",
    logoSrc: "大鱼号.png",
  },
  {
    key: "netease",
    label: "网易号",
    mark: "易",
    tone: "netease",
    description: "媒体账号，待接入",
    logoSrc: "网易号.png",
  },
  {
    key: "iqiyi",
    label: "爱奇艺",
    mark: "爱",
    tone: "iqiyi",
    description: "视频账号，待接入",
    logoSrc: "爱奇艺.png",
  },
  {
    key: "weishi",
    label: "腾讯微视",
    mark: "视",
    tone: "weishi",
    description: "短视频账号，待接入",
    logoSrc: "腾讯微视.png",
  },
  {
    key: "sohu-video",
    platformKey: "sohu_video",
    label: "搜狐视频",
    mark: "播",
    tone: "sohu-video",
    description: "视频账号，待接入",
    logoSrc: "搜狐视频.png",
  },
  {
    key: "pipixia",
    label: "皮皮虾",
    mark: "虾",
    tone: "pipixia",
    description: "社区账号，待接入",
    logoSrc: "皮皮虾.png",
  },
  {
    key: "qq-video",
    platformKey: "qq_video",
    label: "腾讯视频",
    mark: "腾",
    tone: "qq-video",
    description: "视频账号，待接入",
    logoSrc: "腾讯视频.png",
  },
  {
    key: "duoduo",
    label: "多多视频",
    mark: "多",
    tone: "duoduo",
    description: "视频账号，待接入",
    logoSrc: "多多视频.png",
  },
  {
    key: "meipai",
    label: "美拍",
    mark: "美",
    tone: "meipai",
    description: "短视频账号，待接入",
    logoSrc: "美拍.png",
  },
  {
    key: "acfun",
    label: "AcFun",
    mark: "A",
    tone: "acfun",
    description: "视频账号，待接入",
    logoSrc: "AcFun.png",
  },
  {
    key: "kuaichuan",
    label: "快传号",
    mark: "快",
    tone: "kuaichuan",
    description: "媒体账号，待接入",
    logoSrc: "快传号.png",
  },
  {
    key: "xueqiu",
    label: "雪球号",
    mark: "雪",
    tone: "xueqiu",
    description: "财经账号，待接入",
    logoSrc: "雪球号.png",
  },
  {
    key: "feng",
    label: "蜂网",
    mark: "蜂",
    tone: "feng",
    description: "媒体账号，待接入",
    logoSrc: "蜂网.png",
  },
  {
    key: "dewu",
    label: "得物",
    mark: "得",
    tone: "dewu",
    description: "社区账号，待接入",
    logoSrc: "得物.png",
  },
  {
    key: "meiyou",
    label: "美柚",
    mark: "柚",
    tone: "meiyou",
    description: "社区账号，待接入",
    logoSrc: "美柚.png",
  },
  {
    key: "douban",
    label: "豆瓣",
    mark: "豆",
    tone: "douban",
    description: "社区账号，待接入",
    logoSrc: "豆瓣.png",
  },
  {
    key: "csdn",
    label: "CSDN",
    mark: "C",
    tone: "csdn",
    description: "技术账号，待接入",
    logoSrc: "CSDN.png",
  },
  {
    key: "jianshu",
    label: "简书",
    mark: "简",
    tone: "jianshu",
    description: "图文账号，待接入",
    logoSrc: "简书.png",
  },
  {
    key: "chejia",
    label: "车家号",
    mark: "车",
    tone: "chejia",
    description: "汽车账号，待接入",
    logoSrc: "车家号.png",
  },
  {
    key: "xiaohongshu-shop",
    platformKey: "xiaohongshu_shop",
    label: "小红书商家号",
    mark: "商",
    tone: "xiaohongshu-shop",
    description: "商家账号，待接入",
    logoSrc: "小红书商家号.png",
  },
  {
    key: "yiche",
    label: "易车号",
    mark: "易",
    tone: "yiche",
    description: "汽车账号，待接入",
    logoSrc: "易车号.png",
  },
  {
    key: "penguin",
    label: "企鹅号",
    mark: "企",
    tone: "other",
    description: "资讯创作账号",
    logoSrc: "企鹅号.png",
  },
  {
    key: "telegram",
    label: "Telegram 频道",
    mark: "T",
    tone: "other",
    description: "通过授权机器人向频道发送文字和图片",
    logoSrc: "telegram.svg",
  },
  {
    key: "tiktok",
    label: "TikTok",
    mark: "T",
    tone: "tiktok",
    description: "海外短视频，待接入",
    logoSrc: "TikTok.png",
  },
  {
    key: "youtube",
    label: "YouTube",
    mark: "▶",
    tone: "youtube",
    description: "海外视频，待接入",
    logoSrc: "YouTube.png",
  },
  {
    key: "facebook",
    label: "Facebook",
    mark: "f",
    tone: "facebook",
    description: "海外社媒，待接入",
    logoSrc: "Facebook.png",
  },
  {
    key: "instagram",
    label: "Instagram",
    mark: "◎",
    tone: "instagram",
    description: "海外图文，待接入",
    logoSrc: "Instagram.png",
  },
  {
    key: "threads",
    label: "Threads",
    mark: "@",
    tone: "other",
    description: "社交媒体账号",
    logoSrc: "catalog/threads.net-b21d0b295038.ico",
  },
  {
    key: "x",
    label: "X",
    mark: "X",
    tone: "other",
    description: "社交媒体账号",
    logoSrc: "catalog/x.com-7f7ed12dfe7a.png",
  },
  {
    key: "pinterest",
    label: "Pinterest",
    mark: "P",
    tone: "other",
    description: "图片社交账号",
    logoSrc: "catalog/pinterest.com-ff5effacb4d4.png",
  },
  {
    key: "linkedin",
    label: "LinkedIn",
    mark: "in",
    tone: "other",
    description: "职业社交账号",
    logoSrc: "catalog/linkedin.com-68c1e55b7e75.png",
  },
  {
    key: "other",
    label: "其他账号",
    mark: "⌘",
    tone: "other",
    description: "自定义平台，待接入",
    logoSrc: "其他账号.png",
  },
];

/**
 * 归一化平台 key，避免后端存储标识和前端展示标识不一致导致筛选/聚合失败。
 * @param value 后端或路由传入的平台标识。
 * @param fallback 空值时的默认平台标识。
 * @returns 前端平台入口使用的标准 key。
 */
export function normalizePlatformKey(value: unknown, fallback = "wechat-official") {
  const raw = String(value ?? "").trim();
  if (!raw) return fallback;
  return platformKeyAliases[raw] || raw;
}

/**
 * 根据任意平台标识查找前端平台入口配置。
 * @param value 后端或路由传入的平台标识。
 * @returns 匹配的平台入口，不存在时返回 null。
 */
export function findPlatformEntry(value: unknown) {
  const raw = String(value ?? "").trim();
  if (!raw) return null;
  const key = normalizePlatformKey(raw);
  return platformEntries.find((entry) => entry.key === key) || null;
}
