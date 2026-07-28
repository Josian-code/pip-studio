import type { Component } from "vue";
import { markRaw } from "vue";
import { Clock3, FileText, ImageIcon, Music2, Share2, Sparkles, Video } from "lucide-vue-next";

export type CreationMenuKey = "featured" | "recent" | "social" | "article" | "image" | "video" | "music";

export interface CreationMenuItem {
  label: string;
  path: string;
}

export interface CreationMenu {
  key: CreationMenuKey;
  label: string;
  icon: Component;
  iconBg: string;
  iconColor: string;
  title: string;
  body: string;
  items: CreationMenuItem[];
}

const rawIcon = (component: Component): Component => markRaw(component);

const articlePath = "/articles/new";
const workTypeLabels = {
  article: "图文",
  image: "生图",
  music: "音乐",
  social: "社交媒体",
  video: "视频",
} as const;

/**
 * 创作启动器菜单配置。具体创作流程尚未全部接入时，入口先落到当前可用的图文创作页。
 */
export const creationMenus: CreationMenu[] = [
  {
    key: "featured",
    label: "精选推荐",
    icon: rawIcon(Sparkles),
    iconBg: "#f1e9ff",
    iconColor: "#7b3dff",
    title: "精选推荐",
    body: "从当前最常用的自媒体创作入口开始。",
    items: [
      { label: "公众号图文", path: articlePath },
      { label: "热点改写", path: articlePath },
      { label: "封面配图", path: articlePath },
      { label: "账号矩阵草稿", path: articlePath },
    ],
  },
  {
    key: "recent",
    label: "最近使用",
    icon: rawIcon(Clock3),
    iconBg: "#eaf3ff",
    iconColor: "#1f82ff",
    title: "最近使用",
    body: "保留最近打开过的创作方式。",
    items: [
      { label: "公众号图文草稿", path: articlePath },
      { label: "贴图创作", path: "/stickers/new" },
      { label: "标题优化", path: articlePath },
      { label: "素材生成", path: articlePath },
    ],
  },
  {
    key: "social",
    label: workTypeLabels.social,
    icon: rawIcon(Share2),
    iconBg: "#e8f8f3",
    iconColor: "#14a66f",
    title: workTypeLabels.social,
    body: "先选平台和账号，再进入对应平台封装好的创作流程。",
    items: [
      { label: "微信公众号", path: articlePath },
      { label: "朋友圈", path: articlePath },
      { label: "视频号", path: articlePath },
      { label: "贴图号", path: "/stickers/new" },
    ],
  },
  {
    key: "article",
    label: workTypeLabels.article,
    icon: rawIcon(FileText),
    iconBg: "#fff1dc",
    iconColor: "#f28a00",
    title: workTypeLabels.article,
    body: "适合文章、推文、长图文和内容改写。",
    items: [
      { label: "全新创作", path: articlePath },
      { label: "自定义标题", path: articlePath },
      { label: "上传材料", path: articlePath },
      { label: "链接生成", path: articlePath },
    ],
  },
  {
    key: "image",
    label: workTypeLabels.image,
    icon: rawIcon(ImageIcon),
    iconBg: "#ffe9f3",
    iconColor: "#f02f8f",
    title: workTypeLabels.image,
    body: "生成封面、配图、贴图和视觉素材。",
    items: [
      { label: "封面图", path: articlePath },
      { label: "正文配图", path: articlePath },
      { label: "贴图元素", path: "/stickers/new" },
      { label: "风格参考", path: articlePath },
    ],
  },
  {
    key: "video",
    label: workTypeLabels.video,
    icon: rawIcon(Video),
    iconBg: "#f2e7ff",
    iconColor: "#bd36ff",
    title: workTypeLabels.video,
    body: "先从脚本、分镜和发布文案开始。",
    items: [
      { label: "短视频脚本", path: articlePath },
      { label: "分镜草案", path: articlePath },
      { label: "口播文案", path: articlePath },
      { label: "发布标题", path: articlePath },
    ],
  },
  {
    key: "music",
    label: workTypeLabels.music,
    icon: rawIcon(Music2),
    iconBg: "#e8fbff",
    iconColor: "#14a8c5",
    title: workTypeLabels.music,
    body: "整理音频内容、歌词方向和配乐需求。",
    items: [
      { label: "播客大纲", path: articlePath },
      { label: "配乐想法", path: articlePath },
      { label: "歌词草案", path: articlePath },
      { label: "音频文案", path: articlePath },
    ],
  },
];

export const defaultCreationMenu = creationMenus[0] as CreationMenu;
