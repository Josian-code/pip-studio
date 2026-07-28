export interface EditorTemplateMeta {
  themeName: string;
  templateKind: string;
  templateKey: string;
  templateScope: string;
  templateLabel: string;
}

export interface EditorMeta extends EditorTemplateMeta {
  title?: string | undefined;
  summary?: string | undefined;
  contentFormat?: string | undefined;
}

export interface EditorSavePayload {
  title: string;
  summary: string;
  contentFormat: string;
  themeName: string;
  templateKind: string;
  templateKey: string;
  templateScope: string;
  templateLabel: string;
  markdownContent: unknown;
  htmlContent: unknown;
}

export interface EditorRecord {
  [key: string]: unknown;
}

function fieldOf(source: unknown, key: string): unknown {
  if ((source !== null && typeof source === "object") || typeof source === "function") {
    return (source as EditorRecord)[key];
  }
  return undefined;
}

function sourcePayloadOf(article: unknown = {}): EditorRecord {
  const sourcePayload = fieldOf(article, "sourcePayload");
  return sourcePayload && typeof sourcePayload === "object" ? (sourcePayload as EditorRecord) : {};
}

export function resolveEditorContentFormat(article: unknown = {}): string {
  const sourcePayload = sourcePayloadOf(article);
  const explicit = String(fieldOf(sourcePayload, "contentFormat") || fieldOf(article, "contentFormat") || "").trim();
  if (explicit) return explicit;
  return fieldOf(article, "htmlContent") ? "html" : "markdown";
}

export function resolveEditorContent(article: unknown = {}): unknown {
  const contentFormat = resolveEditorContentFormat(article);
  const htmlContent = fieldOf(article, "htmlContent");
  const markdownContent = fieldOf(article, "markdownContent");
  if (contentFormat === "html") {
    return htmlContent || markdownContent || "";
  }
  return markdownContent || htmlContent || "";
}

export function resolveEditorTemplateMeta(article: unknown = {}): EditorTemplateMeta {
  const sourcePayload = sourcePayloadOf(article);
  const themeName =
    String(fieldOf(article, "themeName") || fieldOf(sourcePayload, "themeName") || "professional-clean").trim() ||
    "professional-clean";
  const templateKind = String(fieldOf(sourcePayload, "templateKind") || "system_theme").trim() || "system_theme";
  const templateKey = String(fieldOf(sourcePayload, "templateKey") || themeName).trim() || themeName;
  return {
    themeName,
    templateKind,
    templateKey,
    templateScope: String(fieldOf(sourcePayload, "templateScope") || "system").trim() || "system",
    templateLabel: String(
      fieldOf(sourcePayload, "templateLabel") || fieldOf(sourcePayload, "templateName") || ""
    ).trim(),
  };
}

export function resolveEditorTitle(article: unknown = {}): string {
  return String(fieldOf(article, "title") || "").trim() || "未命名文章";
}

export function buildEditorSnapshot(meta: Partial<EditorMeta>, content: unknown): string {
  return JSON.stringify({
    title: meta.title || "",
    summary: meta.summary || "",
    contentFormat: meta.contentFormat || "",
    content: content || "",
    themeName: meta.themeName || "",
    templateKind: meta.templateKind || "",
    templateKey: meta.templateKey || "",
  });
}

export function buildEditorSavePayload(meta: Partial<EditorMeta>, content: unknown): EditorSavePayload {
  const contentFormat = meta.contentFormat || "html";
  const payload: EditorSavePayload = {
    title: meta.title || "未命名文章",
    summary: meta.summary || "",
    contentFormat,
    themeName: meta.themeName || "professional-clean",
    templateKind: meta.templateKind || "system_theme",
    templateKey: meta.templateKey || meta.themeName || "professional-clean",
    templateScope: meta.templateScope || "system",
    templateLabel: meta.templateLabel || "",
    markdownContent: "",
    htmlContent: "",
  };
  if (contentFormat === "html") {
    payload.htmlContent = content || "";
  } else {
    payload.markdownContent = content || "";
  }
  return payload;
}

export function templateDisplayName(meta: Partial<EditorTemplateMeta> = {}): string {
  return meta.templateLabel || meta.templateKey || meta.themeName || "默认模板";
}
