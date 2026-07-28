import type { Component } from "vue";
import { markRaw } from "vue";

import {
  StudioAssetFilledIcon,
  StudioAssetIcon,
  StudioCreateFilledIcon,
  StudioCreateIcon,
  StudioGeoFilledIcon,
  StudioGeoIcon,
  StudioHomeFilledIcon,
  StudioHomeIcon,
  StudioIdeaFilledIcon,
  StudioIdeaIcon,
  StudioMoreFilledIcon,
  StudioMoreIcon,
  StudioOperationFilledIcon,
  StudioOperationIcon,
  StudioSkillFilledIcon,
  StudioSkillIcon,
  StudioSocialFilledIcon,
  StudioSocialIcon,
  StudioWorkFilledIcon,
  StudioWorkIcon,
} from "./icons";

export type NavItem = {
  key: string;
  path: string;
  label: string;
  note: string;
  icon: Component;
  activeIcon: Component;
  disabled?: boolean | undefined;
};

export type NavGroup = {
  label: string;
  items: NavItem[];
};

export const MORE_NAV_PATH = "__studio_more_nav__";

const rawIcon = (component: Component): Component => markRaw(component);

export const navGroups: NavGroup[] = [
  {
    label: "",
    items: [
      {
        key: "/articles/new",
        path: "/articles/new",
        label: "Ai创作",
        note: "生成",
        icon: rawIcon(StudioCreateIcon),
        activeIcon: rawIcon(StudioCreateFilledIcon),
      },
      {
        key: "/dashboard",
        path: "/dashboard",
        label: "主页",
        note: "总览",
        icon: rawIcon(StudioHomeIcon),
        activeIcon: rawIcon(StudioHomeFilledIcon),
      },
      {
        key: "/ideas",
        path: "/ideas",
        label: "灵感",
        note: "选题",
        icon: rawIcon(StudioIdeaIcon),
        activeIcon: rawIcon(StudioIdeaFilledIcon),
      },
      {
        key: "/drafts",
        path: "/drafts",
        label: "作品",
        note: "内容",
        icon: rawIcon(StudioWorkIcon),
        activeIcon: rawIcon(StudioWorkFilledIcon),
      },
      {
        key: "/settings?section=accounts",
        path: "/settings?section=accounts",
        label: "社交媒体",
        note: "账号",
        icon: rawIcon(StudioSocialIcon),
        activeIcon: rawIcon(StudioSocialFilledIcon),
      },
      {
        key: "/materials",
        path: "/materials",
        label: "素材",
        note: "资产",
        icon: rawIcon(StudioAssetIcon),
        activeIcon: rawIcon(StudioAssetFilledIcon),
      },
      {
        key: "/tasks",
        path: "/tasks",
        label: "运营",
        note: "任务",
        icon: rawIcon(StudioOperationIcon),
        activeIcon: rawIcon(StudioOperationFilledIcon),
      },
      {
        key: "/geo",
        path: "/geo",
        label: "GEO",
        note: "投放",
        icon: rawIcon(StudioGeoIcon),
        activeIcon: rawIcon(StudioGeoFilledIcon),
      },
      {
        key: "/ai-tools",
        path: "/ai-tools",
        label: "AI工具",
        note: "AI",
        icon: rawIcon(StudioSkillIcon),
        activeIcon: rawIcon(StudioSkillFilledIcon),
      },
      {
        key: MORE_NAV_PATH,
        path: MORE_NAV_PATH,
        label: "更多",
        note: "更多",
        icon: rawIcon(StudioMoreIcon),
        activeIcon: rawIcon(StudioMoreFilledIcon),
      },
    ],
  },
];

export const adminNavGroups: NavGroup[] = [
  {
    label: "管理后台",
    items: [
      {
        key: "/admin",
        path: "/admin/inspiration/news",
        label: "灵感管理",
        note: "灵感",
        icon: rawIcon(StudioOperationIcon),
        activeIcon: rawIcon(StudioOperationFilledIcon),
      },
    ],
  },
];

type ShellNavSession = {
  authenticated?: boolean | undefined;
  user?: {
    role?: unknown;
  } | null | undefined;
} | null | undefined;

export function isGlobalAdminSession(session: ShellNavSession): boolean {
  return Boolean(session?.authenticated) && String(session?.user?.role || "").toLowerCase() === "admin";
}

export function resolveShellNavGroups(session: ShellNavSession): NavGroup[] {
  return isGlobalAdminSession(session) ? adminNavGroups : navGroups;
}
