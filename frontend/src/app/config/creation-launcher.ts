import type { Component } from "vue";
import { markRaw } from "vue";
import { Clock3, FileText, ImageIcon, Music2, Share2, Sparkles, Video } from "lucide-vue-next";
import type { CreationLaunchPreset } from "@/features/content/creation";

export type CreationMenuKey = "featured" | "recent" | "social" | "article" | "image" | "video" | "music";

export interface CreationMenuItem {
  label: string;
  preset?: CreationLaunchPreset;
  disabled?: boolean;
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

const workTypeLabels = {
  article: "图文",
  image: "生图",
  music: "音乐",
  social: "社交媒体",
  video: "视频",
} as const;

/**
 * 可用快捷项只给统一创作工作区预选条件；真实账号从空间目录查询。
 */
export const creationMenus: CreationMenu[] = [
  {
    key: "featured",
    label: "精选推荐",
    icon: rawIcon(Sparkles),
    iconBg: "#f1e9ff",
    iconColor: "#7b3dff",
    title: "精选推荐",
    body: "从图文、图片或灵感开始创作。",
    items: [
      { label: "图文创作", preset: { mode: "general", contentType: "article", method: "independent" } },
      { label: "图片创作", preset: { mode: "general", contentType: "image", method: "independent" } },
      { label: "从灵感创作", preset: { mode: "general", contentType: "article", method: "inspiration" } },
      { label: "为账号创作", preset: { mode: "social" } },
    ],
  },
  {
    key: "recent",
    label: "最近创作",
    icon: rawIcon(Clock3),
    iconBg: "#eaf3ff",
    iconColor: "#1f82ff",
    title: "最近创作",
    body: "继续最近保存的作品或创作条件。",
    items: [],
  },
  {
    key: "social",
    label: workTypeLabels.social,
    icon: rawIcon(Share2),
    iconBg: "#e8f8f3",
    iconColor: "#14a66f",
    title: workTypeLabels.social,
    body: "先选平台和账号，再进入对应平台封装好的创作流程。",
    items: [],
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
      { label: "独立创作", preset: { mode: "general", contentType: "article", method: "independent" } },
      { label: "灵感创作", preset: { mode: "general", contentType: "article", method: "inspiration" } },
      { label: "内容创作", preset: { mode: "general", contentType: "article", method: "material" } },
      { label: "爆款复刻", preset: { mode: "general", contentType: "article", method: "replica" } },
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
      { label: "独立创作", preset: { mode: "general", contentType: "image", method: "independent" } },
      { label: "灵感创作", preset: { mode: "general", contentType: "image", method: "inspiration" } },
      { label: "内容创作", preset: { mode: "general", contentType: "image", method: "material" } },
      { label: "爆款复刻", preset: { mode: "general", contentType: "image", method: "replica" } },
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
      { label: "短视频脚本（待接入）", disabled: true },
      { label: "分镜草案（待接入）", disabled: true },
      { label: "口播文案（待接入）", disabled: true },
      { label: "发布标题（待接入）", disabled: true },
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
      { label: "播客大纲（待接入）", disabled: true },
      { label: "配乐想法（待接入）", disabled: true },
      { label: "歌词草案（待接入）", disabled: true },
      { label: "音频文案（待接入）", disabled: true },
    ],
  },
];

export const defaultCreationMenu = creationMenus[0] as CreationMenu;
