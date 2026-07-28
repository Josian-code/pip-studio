/**
 * 文本模型供应商默认 Base URL。
 */
export const DEFAULT_TEXT_MODEL_BASE_URLS: Record<string, string> = {
  openai: "https://api.openai.com/v1",
  anthropic: "https://api.anthropic.com/v1",
};

/**
 * 小米 MiMo 文本模型默认 Base URL。
 */
export const MIMO_TEXT_BASE_URL = "https://api.xiaomimimo.com/v1";

/**
 * MiMo 文本模型别名归一化表。
 */
export const MIMO_TEXT_MODEL_ALIASES: Record<string, string> = {
  "mimo-v2.5-pro": "mimo-v2.5-pro",
  "mimo-v2.5": "mimo-v2.5",
  "mimo-v2-pro": "mimo-v2-pro",
  "mimo-v2-omni": "mimo-v2-omni",
  "mimo-v2-flash": "mimo-v2-flash",
};

/**
 * 图片模型供应商默认配置。
 */
export const IMAGE_PROVIDER_DEFAULTS: Record<string, { baseUrl: string; model: string }> = {
  openai: {
    baseUrl: "https://api.openai.com/v1",
    model: "gpt-image-1",
  },
  doubao: {
    baseUrl: "https://ark.cn-beijing.volces.com/api/v3",
    model: "doubao-seedream-5-0-260128",
  },
  gemini: {
    baseUrl: "https://generativelanguage.googleapis.com/v1beta",
    model: "gemini-3.1-flash-image-preview",
  },
  dashscope: {
    baseUrl: "https://dashscope.aliyuncs.com/api/v1",
    model: "qwen-image-2.0-pro",
  },
  minimax: {
    baseUrl: "https://api.minimax.io/v1",
    model: "image-01",
  },
  openrouter: {
    baseUrl: "https://openrouter.ai/api/v1",
    model: "google/gemini-3.1-flash-image-preview",
  },
  jimeng: {
    baseUrl: "https://visual.volcengineapi.com",
    model: "jimeng_t2i_v40",
  },
};

/**
 * 文本模型协议选项。
 */
export const PROTOCOL_OPTIONS = [
  { label: "OpenAI 协议", value: "openai" },
  { label: "Anthropic 协议", value: "anthropic" },
];

/**
 * 图片模型协议选项。
 */
export const IMAGE_PROTOCOL_OPTIONS = [
  { label: "OpenAI 图片", value: "openai" },
  { label: "豆包图片", value: "doubao" },
  { label: "Gemini 图片", value: "gemini" },
  { label: "通义万相", value: "dashscope" },
  { label: "MiniMax 图片", value: "minimax" },
  { label: "OpenRouter 图片", value: "openrouter" },
  { label: "即梦图片", value: "jimeng" },
];
