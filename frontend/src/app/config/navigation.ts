import type { Component } from "vue";
import { markRaw } from "vue";
import {
  ChartBarIcon,
  ChatBubbleOvalLeftIcon,
  DocumentTextIcon,
  EllipsisHorizontalIcon,
  FolderOpenIcon,
  HomeIcon,
  LightBulbIcon,
  PlusCircleIcon,
  Squares2X2Icon,
  ViewfinderCircleIcon,
} from "@heroicons/vue/24/outline";
import {
  ChartBarIcon as ChartBarSolidIcon,
  ChatBubbleOvalLeftIcon as ChatBubbleOvalLeftSolidIcon,
  DocumentTextIcon as DocumentTextSolidIcon,
  EllipsisHorizontalIcon as EllipsisHorizontalSolidIcon,
  FolderOpenIcon as FolderOpenSolidIcon,
  HomeIcon as HomeSolidIcon,
  LightBulbIcon as LightBulbSolidIcon,
  PlusCircleIcon as PlusCircleSolidIcon,
  Squares2X2Icon as Squares2X2SolidIcon,
  ViewfinderCircleIcon as ViewfinderCircleSolidIcon,
} from "@heroicons/vue/24/solid";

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
        key: "/creation",
        path: "/creation",
        label: "Ai创作",
        note: "生成",
        icon: rawIcon(PlusCircleIcon),
        activeIcon: rawIcon(PlusCircleSolidIcon),
      },
      {
        key: "/dashboard",
        path: "/dashboard",
        label: "主页",
        note: "总览",
        icon: rawIcon(HomeIcon),
        activeIcon: rawIcon(HomeSolidIcon),
      },
      {
        key: "/ideas",
        path: "/ideas",
        label: "灵感",
        note: "选题",
        icon: rawIcon(LightBulbIcon),
        activeIcon: rawIcon(LightBulbSolidIcon),
      },
      {
        key: "/drafts",
        path: "/drafts",
        label: "作品",
        note: "内容",
        icon: rawIcon(DocumentTextIcon),
        activeIcon: rawIcon(DocumentTextSolidIcon),
      },
      {
        key: "/settings?section=accounts",
        path: "/settings?section=accounts",
        label: "社交媒体",
        note: "账号",
        icon: rawIcon(ChatBubbleOvalLeftIcon),
        activeIcon: rawIcon(ChatBubbleOvalLeftSolidIcon),
      },
      {
        key: "/materials",
        path: "/materials",
        label: "素材",
        note: "资产",
        icon: rawIcon(FolderOpenIcon),
        activeIcon: rawIcon(FolderOpenSolidIcon),
      },
      {
        key: "/operation/overview",
        path: "/operation/overview",
        label: "运营",
        note: "总览",
        icon: rawIcon(ChartBarIcon),
        activeIcon: rawIcon(ChartBarSolidIcon),
      },
      {
        key: "/geo",
        path: "/geo",
        label: "GEO",
        note: "投放",
        icon: rawIcon(ViewfinderCircleIcon),
        activeIcon: rawIcon(ViewfinderCircleSolidIcon),
      },
      {
        key: "/ai-tools",
        path: "/ai-tools",
        label: "AI工具",
        note: "AI",
        icon: rawIcon(Squares2X2Icon),
        activeIcon: rawIcon(Squares2X2SolidIcon),
      },
      {
        key: MORE_NAV_PATH,
        path: MORE_NAV_PATH,
        label: "更多",
        note: "更多",
        icon: rawIcon(EllipsisHorizontalIcon),
        activeIcon: rawIcon(EllipsisHorizontalSolidIcon),
      },
    ],
  },
];

type ShellNavSession =
  | {
      authenticated?: boolean | undefined;
      user?:
        | {
            role?: unknown;
          }
        | null
        | undefined;
    }
  | null
  | undefined;

export function resolveShellNavGroups(_session: ShellNavSession, _currentPath = ""): NavGroup[] {
  // 管理台使用独立的 route-scoped Vben 风格外壳，不再把后台菜单混入 C 端工作台导航。
  return navGroups;
}

export function resolveSidePanel(navKey = "") {
  switch (navKey) {
    case "/ideas":
      return { kind: "ideas", title: "灵感来源" } as const;
    case "/drafts":
      return { kind: "favorites", title: "收藏作品" } as const;
    case "/settings?section=accounts":
      return { kind: "accounts", title: "社交平台" } as const;
    case "/settings?section=profile":
    case "/settings?section=models":
      return { kind: "settings", title: "设置" } as const;
    case "/ai-tools":
      return { kind: "tools", title: "工具分类" } as const;
    default:
      return { kind: "recent", title: "最近创作" } as const;
  }
}
