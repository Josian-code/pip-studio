export const MODEL_SETTING_TYPE_VALUES = ["llm", "image", "video", "audio"] as const;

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
    description: "为当前工作区配置策略模型和执笔模型。",
  },
  {
    value: "image",
    label: "图片模型",
    description: "配置封面图、正文配图和图片生成服务。",
  },
  {
    value: "video",
    label: "视频模型",
    description: "视频生成能力接入后，在这里维护视频模型。",
  },
  {
    value: "audio",
    label: "音频模型",
    description: "语音合成、语音识别和配音能力接入后，在这里维护音频模型。",
  },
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
