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

export interface HotspotCreationTypeOption {
  description: string;
  key: string;
  label: string;
}

export interface HotspotTargetOption {
  description: string;
  key: string;
  label: string;
  platform: string;
  tone: string;
  type: "account" | "matrix";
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

/**
 * 热点拓展可选择的内容形态。
 */
export const HOTSPOT_CREATION_TYPE_OPTIONS: HotspotCreationTypeOption[] = [
  { key: "wechat-article", label: "公众号文章", description: "长文、深度拆解、行业观点。" },
  { key: "xiaohongshu-note", label: "小红书图文", description: "封面、标题、正文和标签组合。" },
  { key: "short-video-script", label: "短视频脚本", description: "钩子、分镜、口播和结尾引导。" },
  { key: "image-prompt", label: "图片提示词", description: "封面、海报或配图生成方向。" },
  { key: "audio-outline", label: "音频大纲", description: "播客、旁白或口播内容结构。" },
];

/**
 * 热点拓展的目标账号示例，后续由账号模块真实数据替换。
 */
export const HOTSPOT_TARGET_OPTIONS: HotspotTargetOption[] = [
  {
    key: "personal-ip",
    type: "account",
    label: "个人 IP 主号",
    platform: "公众号 / 小红书",
    tone: "可信、清晰、有观点",
    description: "适合深度观点、经验复盘和长期栏目沉淀。",
  },
  {
    key: "growth-matrix",
    type: "matrix",
    label: "成长内容矩阵",
    platform: "公众号 + 小红书 + 视频号",
    tone: "实用、拆解、可行动",
    description: "同一选题拆成文章、图文和短视频三个版本。",
  },
  {
    key: "visual-note",
    type: "account",
    label: "视觉灵感号",
    platform: "小红书",
    tone: "直接、审美、收藏感",
    description: "适合图片灵感、封面案例和模板化内容。",
  },
  {
    key: "video-test",
    type: "matrix",
    label: "短视频测试矩阵",
    platform: "抖音 + 视频号 + B 站",
    tone: "强开头、快节奏、结论前置",
    description: "适合把热点改成多平台视频脚本并观察反馈。",
  },
];
