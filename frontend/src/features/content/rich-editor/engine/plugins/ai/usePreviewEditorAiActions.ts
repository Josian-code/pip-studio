import { computed, type Ref } from "vue";

import type { RichEditorAssistPayload, RichEditorAssistResult } from "../../../types";
import { richEditorAiPresets, type RichEditorAiOperation } from "./aiPresets";

type PreviewEditorAiState = {
  aiOpen: Ref<boolean>;
  aiLoading: Ref<boolean>;
  aiMode: Ref<string>;
  aiInstruction: Ref<string>;
};

type PreviewEditorSelectionRange = {
  from: number;
  to: number;
  text?: string | null | undefined;
};

type PreviewEditorContext = {
  before?: string | undefined;
  after?: string | undefined;
};

type PreviewEditorFocusPosition = "all" | "end" | "start" | boolean | number | null;
type PreviewEditorCommandChain = {
  deleteSelection: () => PreviewEditorCommandChain;
  focus: (position?: PreviewEditorFocusPosition, options?: { scrollIntoView?: boolean }) => PreviewEditorCommandChain;
  insertContent: (content: string) => PreviewEditorCommandChain;
  run: () => unknown;
  setTextSelection: (range: PreviewEditorSelectionRange | number) => PreviewEditorCommandChain;
};

type PreviewEditorLike = {
  chain: () => PreviewEditorCommandChain;
  getHTML: () => string;
};

type PreviewEditorAiNotify = {
  warning: (message: string) => void;
  success: (message: string) => void;
  error: (message: string) => void;
};

type InsertGeneratedTextOptions = {
  editor: PreviewEditorLike;
  generatedText: string;
  operation: RichEditorAiOperation;
  range: PreviewEditorSelectionRange;
  scrollTop: number;
};

type PreviewEditorAiActionsOptions = {
  state: PreviewEditorAiState;
  getArticleId: () => unknown;
  getEditor: () => PreviewEditorLike | null | undefined;
  getContentFormat: () => string | null | undefined;
  getCurrentTextBlockRange: () => PreviewEditorSelectionRange | null | undefined;
  getCurrentSelectedText: () => string;
  clampSelectionRange: ((range?: PreviewEditorSelectionRange | null) => PreviewEditorSelectionRange | null) | undefined;
  getPlainContextAround: (range: PreviewEditorSelectionRange) => PreviewEditorContext;
  getScrollTop: () => number;
  insertGeneratedText: (options: InsertGeneratedTextOptions) => void;
  assistText?: (
    payload: RichEditorAssistPayload
  ) => Promise<RichEditorAssistResult | null | undefined> | RichEditorAssistResult | null | undefined;
  notify: PreviewEditorAiNotify;
};

function errorMessage(error: unknown, fallback: string): string {
  if (error instanceof Error && error.message) return error.message;
  if (error && typeof error === "object" && "message" in error) {
    const message = (error as { message?: unknown }).message;
    if (message) return String(message);
  }
  return fallback;
}

function resolveAiPreset(mode: unknown) {
  return (
    richEditorAiPresets[String(mode)] ||
    richEditorAiPresets["polish"] || {
      label: "AI 工具",
      operation: "rewrite" as RichEditorAiOperation,
      prompt: "",
    }
  );
}

export function usePreviewEditorAiActions(options: Partial<PreviewEditorAiActionsOptions> = {}) {
  const state = options.state;
  const getArticleId = options.getArticleId || (() => null);
  const getEditor = options.getEditor || (() => null);
  const getContentFormat = options.getContentFormat || (() => "html");
  const getCurrentTextBlockRange = options.getCurrentTextBlockRange || (() => null);
  const getCurrentSelectedText = options.getCurrentSelectedText || (() => "");
  const clampSelectionRange = options.clampSelectionRange || (() => null);
  const getPlainContextAround = options.getPlainContextAround || (() => ({ after: "", before: "" }));
  const getScrollTop = options.getScrollTop || (() => 0);
  const insertGeneratedText = options.insertGeneratedText || (() => {});
  const assistText = options.assistText;
  const notify = options.notify || {
    error: () => {},
    success: () => {},
    warning: () => {},
  };
  const { aiOpen, aiLoading, aiMode, aiInstruction } = state as PreviewEditorAiState;
  let savedAiRange: PreviewEditorSelectionRange | null | undefined = null;
  let savedAiSelectedText = "";

  const aiTitle = computed(() => resolveAiPreset(aiMode.value).label);

  function openAi(mode: string) {
    if (!getArticleId()) {
      notify.warning("请先保存为草稿，再使用 AI 工具。");
      return;
    }
    const preset = resolveAiPreset(mode);
    const targetRange = getCurrentTextBlockRange();
    if (preset.operation === "rewrite" && (!targetRange || !targetRange.text)) {
      notify.warning("先选中内容，或把光标放到要处理的段落里。");
      return;
    }
    savedAiRange = targetRange || clampSelectionRange();
    savedAiSelectedText = preset.operation === "rewrite" ? String(targetRange?.text || "") : getCurrentSelectedText();
    aiMode.value = mode;
    aiInstruction.value = preset.prompt;
    aiOpen.value = true;
  }

  async function runAi() {
    const currentEditor = getEditor();
    const preset = resolveAiPreset(aiMode.value);
    const range = clampSelectionRange(savedAiRange);
    if (!currentEditor || !range) return;
    aiLoading.value = true;
    const context = getPlainContextAround(range);
    try {
      if (typeof assistText !== "function") {
        throw new Error("编辑器未配置 AI 文本服务。");
      }
      const result = await assistText({
        operation: preset.operation,
        instruction: aiInstruction.value || preset.prompt,
        selectedText: preset.operation === "rewrite" ? savedAiSelectedText : "",
        markdownContent: currentEditor.getHTML(),
        contentFormat: getContentFormat() || "html",
        contextBefore: context.before,
        contextAfter: context.after,
      });
      const generatedText = String(result?.generatedText || "").trim();
      if (!generatedText) {
        throw new Error("AI 没有返回可插入内容。");
      }
      insertGeneratedText({
        editor: currentEditor,
        generatedText,
        operation: preset.operation,
        range,
        scrollTop: getScrollTop(),
      });
      aiOpen.value = false;
      notify.success(`${preset.label}已完成`);
    } catch (error) {
      notify.error(errorMessage(error, "AI 生成失败"));
    } finally {
      aiLoading.value = false;
    }
  }

  return {
    aiTitle,
    openAi,
    runAi,
  };
}
