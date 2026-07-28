export type RichEditorArticleId = string | number | null | undefined;

export type RichEditorArticleIdSource =
  | RichEditorArticleId
  | { value?: RichEditorArticleId }
  | (() => RichEditorArticleId);

export type RichEditorContentFormat = "html" | "markdown" | string;

export type RichEditorAiOperation = "rewrite" | "insert";

export type RichEditorAssistPayload = {
  operation: RichEditorAiOperation;
  instruction: string;
  selectedText: string;
  markdownContent: string;
  contentFormat: string;
  contextBefore?: string | undefined;
  contextAfter?: string | undefined;
};

export type RichEditorAssistResult = {
  generatedText?: string | null | undefined;
};

export type RichEditorGenerateImagePayload = {
  promptHint: string;
};

export type RichEditorImageResult = {
  url?: string | null | undefined;
  name?: string | null | undefined;
};

type MaybePromise<T> = T | Promise<T>;

export type RichEditorServices = {
  assistText?: (payload: RichEditorAssistPayload) => MaybePromise<RichEditorAssistResult | null | undefined>;
  generateImage?: (payload: RichEditorGenerateImagePayload) => MaybePromise<RichEditorImageResult | null | undefined>;
  uploadImage?: (formData: FormData) => MaybePromise<RichEditorImageResult | null | undefined>;
};

export interface RichEditorTemplateThemeColors {
  [key: string]: unknown;
}

export type RichEditorTemplateSkinVars = Record<string, string>;

export interface RichEditorQualityParagraph {
  [key: string]: unknown;
}

export interface RichEditorCommandOptions {
  [key: string]: unknown;
}

export interface RichEditorNodeAttrs {
  [key: string]: unknown;
}

export type PreviewEditorToolbarActionName =
  | "alignCenter"
  | "alignLeft"
  | "alignRight"
  | "applyHighlightColor"
  | "applyQuoteBackground"
  | "applyTextColor"
  | "clearFormatting"
  | "clearLink"
  | "copyArticleContent"
  | "insertDivider"
  | "openAi"
  | "openImageDialog"
  | "openPalette"
  | "openTablePicker"
  | "redo"
  | "rememberSelection"
  | "save"
  | "setBlock"
  | "setLink"
  | "toggleBold"
  | "toggleBulletList"
  | "toggleCode"
  | "toggleItalic"
  | "toggleOrderedList"
  | "toggleQuoteBlock"
  | "toggleStrike"
  | "toggleUnderline"
  | "undo";

export type PreviewEditorToolbarActions = Partial<
  Record<PreviewEditorToolbarActionName, (...args: unknown[]) => unknown>
>;
