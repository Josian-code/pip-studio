export type RichEditorAiOperation = "rewrite" | "insert";

export type RichEditorAiPreset = {
  label: string;
  operation: RichEditorAiOperation;
  prompt: string;
};

export const richEditorAiPresets: Record<string, RichEditorAiPreset> = {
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
