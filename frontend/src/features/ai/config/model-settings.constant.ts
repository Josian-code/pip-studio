export const MODEL_SETTING_TYPE_VALUES = ["llm", "image", "video", "audio", "zhuque", "network"] as const;

export type ModelSettingType = (typeof MODEL_SETTING_TYPE_VALUES)[number];

export type ModelSettingTypeMeta = {
  description: string;
  label: string;
  value: ModelSettingType;
};

export const DEFAULT_MODEL_SETTING_TYPE: ModelSettingType = "llm";

export const MODEL_SETTING_TYPES: ModelSettingTypeMeta[] = [
  {
    value: "llm",
    label: "文本模型",
    description: "平台默认的策略、执笔和降 AI 共用文本模型。",
  },
  {
    value: "image",
    label: "图片模型",
    description: "配置封面图、正文配图和图片生成服务。",
  },
  {
    value: "video",
    label: "视频模型",
    description: "维护视频生成模型的服务地址与凭据。",
  },
  {
    value: "audio",
    label: "音频模型",
    description: "维护音频生成模型的服务地址与凭据。",
  },
  { value: "zhuque", label: "朱雀检测", description: "检测正文的 AI 痕迹。" },
  { value: "network", label: "网络代理", description: "为本机运行的服务设置 HTTP 代理。" },
];

export function normalizeModelSettingType(value: unknown): ModelSettingType {
  return MODEL_SETTING_TYPE_VALUES.includes(value as ModelSettingType)
    ? (value as ModelSettingType)
    : DEFAULT_MODEL_SETTING_TYPE;
}

export function modelSettingTypeMeta(value: unknown): ModelSettingTypeMeta {
  const normalized = normalizeModelSettingType(value);
  const matched = MODEL_SETTING_TYPES.find((item) => item.value === normalized);
  if (matched) return matched;
  return MODEL_SETTING_TYPES[0] as ModelSettingTypeMeta;
}
