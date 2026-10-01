export interface HotspotFilterOption {
  key: string;
  label: string;
  platformLogoUrl?: string | undefined;
}

export interface HotspotFilterGroup {
  key: "platform" | "channel" | "industry" | "time" | "sort";
  label: string;
  options: HotspotFilterOption[];
}

/**
 * 热榜工作区的固定筛选维度。平台和行业选项在运行时由后端目录覆盖。
 */
export const HOTSPOT_FILTER_GROUPS: HotspotFilterGroup[] = [
  {
    key: "platform",
    label: "平台",
    options: [{ key: "all", label: "全部" }],
  },
  {
    key: "channel",
    label: "热榜",
    options: [{ key: "all", label: "全部热榜" }],
  },
  {
    key: "industry",
    label: "行业",
    options: [{ key: "all", label: "全部" }],
  },
  {
    key: "time",
    label: "发布时间",
    options: [{ key: "all", label: "全部" }],
  },
];
