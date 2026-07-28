export const AI_REDUCE_TIER_OPTIONS = [
  { label: "轻度", value: "light" },
  { label: "标准", value: "standard" },
  { label: "深度", value: "deep" },
];

export const BASE_PREVIEW_QUOTE_BG = "#f5f5ff";
export const BASE_PREVIEW_QUOTE_ACCENT = "#5e5ce6";
export const TABLE_HEADER_THEME_VALUE = "__theme_gradient__";
export const HOTSPOT_PAGE_SIZE = 10;

export const CONTENT_FORMAT_OPTIONS = [
  { label: "可视化编辑", value: "html" },
  { label: "兼容模式", value: "markdown" },
];

export const ASSET_TEMPLATE_KINDS = new Set(["html_template", "learned_html_template", "markdown_template"]);
export const DIRECT_ASSET_TEMPLATE_KINDS = new Set(["html_template", "markdown_template"]);

export const ARTICLE_GENERATION_TASK_TYPE = {
  inlineImages: "article_inline_images",
} as const;

export const WORD_COUNT_OPTIONS = [
  { label: "1000 以内", value: "0-1000" },
  { label: "1000-2000", value: "1000-2000" },
  { label: "2000-3000", value: "2000-3000" },
  { label: "3000-4000", value: "3000-4000" },
  { label: "4000-5000", value: "4000-5000" },
  { label: "5000 以上", value: "5000+" },
];

export const TAIL_RISK_MODE_OPTIONS = [
  { label: "自动判断", value: "auto" },
  { label: "始终显示", value: "on" },
  { label: "不显示", value: "off" },
];

export const CONTENT_PLAN_ELEMENT_LABELS = {
  paragraph: "自然段",
  blockquote: "关键判断",
  table: "对比表",
  list: "要点组",
  cards: "卡片组",
};

export const CONTENT_PLAN_COMPONENT_LABELS = {
  key_judgment: "核心判断",
  blockquote: "核心判断",
  quote: "引用判断",
  table: "对比表",
  cards: "要点卡片",
};

export const PREVIEW_AI_PRESETS = {
  polish: {
    label: "AI 润色",
    operation: "rewrite",
    prompt: "润色这段内容：降低 AI 味，保留事实点和信息量，语气更像资深公众号编辑，表达更自然。",
  },
  expand: {
    label: "段落扩写",
    operation: "insert",
    prompt: "在当前位置扩写一段承上启下的内容，补充具体场景、判断和业务含义，保持和上下文同一语气。",
  },
  shorten: {
    label: "缩写",
    operation: "rewrite",
    prompt: "压缩这段内容：保留核心判断和关键信息，删掉重复铺垫，让表达更短、更有力。",
  },
};

export const STREAM_GENERATION_STAGE = {
  agentBoot: "agent_boot",
  canceled: "canceled",
  collectSource: "collect_source",
  completed: "completed",
  evaluateQuality: "evaluate_quality",
  failed: "failed",
  generateDraft: "generate_draft",
  inlineImages: "inline_images",
  planOutline: "plan_outline",
  postDraftReduceAi: "post_draft_reduce_ai",
  queued: "queued",
  saveArticle: "save_article",
} as const;

export const STREAM_STAGES = [
  { key: STREAM_GENERATION_STAGE.queued, label: "素材准备" },
  { key: STREAM_GENERATION_STAGE.planOutline, label: "写作规划" },
  { key: STREAM_GENERATION_STAGE.generateDraft, label: "正文写作" },
  { key: STREAM_GENERATION_STAGE.postDraftReduceAi, label: "降 AI 味" },
  { key: STREAM_GENERATION_STAGE.saveArticle, label: "保存草稿" },
  { key: STREAM_GENERATION_STAGE.inlineImages, label: "生成配图" },
  { key: STREAM_GENERATION_STAGE.completed, label: "完成" },
];

export const STREAM_STAGE_ORDER = {
  [STREAM_GENERATION_STAGE.queued]: 0,
  [STREAM_GENERATION_STAGE.agentBoot]: 0,
  [STREAM_GENERATION_STAGE.collectSource]: 0,
  [STREAM_GENERATION_STAGE.planOutline]: 1,
  [STREAM_GENERATION_STAGE.generateDraft]: 2,
  [STREAM_GENERATION_STAGE.postDraftReduceAi]: 3,
  [STREAM_GENERATION_STAGE.evaluateQuality]: 3,
  [STREAM_GENERATION_STAGE.saveArticle]: 4,
  [STREAM_GENERATION_STAGE.inlineImages]: 5,
  [STREAM_GENERATION_STAGE.completed]: 6,
  [STREAM_GENERATION_STAGE.canceled]: 6,
  [STREAM_GENERATION_STAGE.failed]: 6,
};
