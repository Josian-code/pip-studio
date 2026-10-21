import type { AccountMediaPreferences } from "../api/account-profile.api";

export const ACCOUNT_CONTENT_TYPE_LABELS: Record<string, string> = {
  article: "图文", image: "图片", video: "视频", audio: "音频", code: "代码",
};

/** 共同画像、媒体风格与创作默认值分区保存；历史快照由后端兼容读取。 */
export const ACCOUNT_PROFILE_SCHEMA_VERSION = 3;

/** 已记录授权状态的产品含义，不用于推导当前发送资格。 */
export const ACCOUNT_AUTHORIZATION_LABELS: Record<string, string> = {
  unconfigured: "未连接",
  missing_secret: "待配置凭据",
  configured: "已配置，待检查",
  credential_verified: "凭据已检查",
  authorized: "已授权",
  expired: "授权已过期",
  revoked: "已断开",
};

/** 构图比例是软偏好，实际画布由本次生成能力与平台场景校验。 */
export const ACCOUNT_IMAGE_RATIO_OPTIONS = [
  { label: "由本次创作决定", value: "" },
  ...["1:1", "4:3", "3:4", "16:9", "9:16", "3:2", "2:3"].map((value) => ({ label: value, value })),
];

export type AccountMediaModuleKey = keyof AccountMediaPreferences;
export interface AccountMediaPreferenceField {
  key: string;
  label: string;
  placeholder: string;
  options?: readonly string[];
  input?: "text" | "lines" | "ratio" | "count";
}
export interface AccountMediaPreferenceModule {
  key: AccountMediaModuleKey;
  label: string;
  description: string;
  fields: AccountMediaPreferenceField[];
}

/** 有类型保存契约的媒体模块；后续生产能力仍按真实注册状态开放。 */
export const ACCOUNT_MEDIA_PREFERENCE_MODULES: AccountMediaPreferenceModule[] = [
  {
    key: "text", label: "文字与图文", description: "用于图文创作的结构、表达和引用偏好。",
    fields: [
      { key: "structure", options: ["结论先行", "问题—分析—解决", "分步骤讲解", "故事叙述", "清单式"], label: "内容结构", placeholder: "例如：先给结论，再解释原因和操作步骤" },
      { key: "lengthPreference", options: ["简明扼要", "适度展开", "深入分析", "重点详写、背景简写"], label: "篇幅倾向", placeholder: "例如：简明完整，避免重复解释" },
      { key: "referenceStyle", options: ["关键事实注明来源", "数据与案例支撑", "优先引用原始资料", "区分事实与观点"], label: "引用方式", placeholder: "例如：关键事实附来源，区分观点与事实" },
    ],
  },
  {
    key: "image", label: "图片与贴图", description: "用于图片创作的画面风格与构图。尺寸和数量在创作默认值中配置。",
    fields: [
      { key: "style", options: ["自然摄影", "简洁插画", "扁平设计", "水彩手绘", "统一品牌风格"], label: "画面风格", placeholder: "例如：自然摄影、简洁插画、统一品牌色" },
      { key: "composition", options: ["主体居中", "三分法构图", "大面积留白", "对称构图", "图文分区"], label: "构图偏好", placeholder: "例如：主体突出，保留文字留白" },
    ],
  },
  {
    key: "video", label: "视频", description: "保存长期偏好；当前尚未接入视频成品制作和投递能力。",
    fields: [
      { key: "narrativeStyle", options: ["口播讲解", "故事叙述", "操作演示", "生活记录", "访谈对话"], label: "呈现与叙事", placeholder: "例如：口播讲解、实拍记录、案例演示" },
      { key: "pace", options: ["紧凑明快", "自然平稳", "舒缓细腻", "重点处放慢"], label: "节奏", placeholder: "例如：重点清楚，留出理解时间" },
      { key: "durationPreference", options: ["简短精炼", "充分讲清重点", "按内容自然展开"], label: "时长倾向", placeholder: "例如：优先讲清一个问题" },
      { key: "subtitleStyle", options: ["简洁清晰", "突出关键词", "完整口播字幕", "少量辅助字幕"], label: "字幕风格", placeholder: "例如：简洁、清晰，突出关键词" },
    ],
  },
  {
    key: "audio", label: "音频", description: "保存长期偏好；当前尚未接入音频成品制作和投递能力。",
    fields: [
      { key: "voiceStyle", options: ["自然亲切", "清晰专业", "温暖陪伴", "活泼有感染力"], label: "讲述方式", placeholder: "例如：自然对谈、平静讲解" },
      { key: "pace", options: ["自然平稳", "舒缓从容", "紧凑明快", "关键处停顿"], label: "语速与节奏", placeholder: "例如：适中语速，术语解释后稍作停顿" },
      { key: "durationPreference", options: ["简短精炼", "充分讲清重点", "按内容自然展开"], label: "节目时长倾向", placeholder: "例如：每期围绕一个完整主题" },
      { key: "musicStyle", options: ["不加背景音乐", "轻柔纯音乐", "自然环境音", "简洁节奏型配乐"], label: "配乐偏好", placeholder: "例如：轻音乐，优先使用已获授权资源" },
    ],
  },
  {
    key: "code", label: "代码与技术内容", description: "保存长期偏好；独立代码作品的制作和投递尚未接入。",
    fields: [
      { key: "languages", label: "语言与技术栈（每行一个）", placeholder: "例如：Java、Vue、PostgreSQL", input: "lines" },
      { key: "style", label: "代码表达", placeholder: "例如：简单直接，命名明确，避免过度封装" },
      { key: "documentationStyle", label: "文档与注释", placeholder: "例如：说明设计理由和使用前提" },
      { key: "exampleDepth", label: "示例完整度", placeholder: "例如：包含输入、输出、依赖与运行环境" },
    ],
  },
];
