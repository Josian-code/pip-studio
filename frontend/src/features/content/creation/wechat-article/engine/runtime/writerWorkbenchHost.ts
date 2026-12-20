import { hasInjectionContext, inject, type InjectionKey, type Ref } from "vue";

import type { TemplateAssetPackResponse, TemplateLibraryPayload } from "@/features/material/api/template.api";
import { collectHtmlSourceLogicalBlocks } from "../../lib/htmlSourceBlocks";
import { fallbackHtmlDownloadDocument } from "../../lib/previewDownloadDocument";

export interface WriterWorkbenchDraft {
  title: string;
  html: string;
}

export interface WriterWorkbenchDocument extends WriterWorkbenchDraft {
  itemId: string;
  revision: string;
  contentPlan?: Record<string, unknown> | null;
  active?: boolean;
  status?: string;
  stage?: string;
  message?: string;
  quality?: Record<string, unknown> | null;
  qualityChecking?: boolean;
  humanizing?: boolean;
}

export interface WriterWorkbenchImage {
  url: string;
  fileName?: string;
}

export interface WriterWorkbenchQualityOptions {
  aiTasteMode: "fast" | "deep";
}

export interface WriterWorkbenchHumanizeOptions extends WriterWorkbenchQualityOptions {
  reduceAiTier: "light" | "standard" | "deep";
}

export interface WriterWorkbenchHost {
  document: Readonly<Ref<WriterWorkbenchDocument>>;
  readOnly: Readonly<Ref<boolean>>;
  saving: Readonly<Ref<boolean>>;
  dirty: Readonly<Ref<boolean>>;
  changed: (draft: WriterWorkbenchDraft) => boolean | void;
  save: (draft: WriterWorkbenchDraft) => Promise<boolean>;
  loadTemplates: () => Promise<TemplateLibraryPayload>;
  loadTemplatePack: (key: string) => Promise<TemplateAssetPackResponse>;
  generate: () => Promise<unknown> | void;
  cancelGeneration: () => Promise<unknown> | void;
  back: () => Promise<unknown> | void;
  publish: () => Promise<unknown> | void;
  checkQuality: (options: WriterWorkbenchQualityOptions) => Promise<unknown> | void;
  humanize: (options: WriterWorkbenchHumanizeOptions) => Promise<unknown> | void;
  cancelReview?: () => Promise<unknown> | void;
  assist: (request: {
    destination?: "assistant";
    mode: string;
    operation: "rewrite" | "insert";
    instruction: string;
    selectedText: string;
    contextBefore: string;
    contextAfter: string;
    html: string;
    blockIndex: number;
    blockText: string;
    selectionStart: number;
    selectionEnd: number;
  }) => Promise<string | null | false>;
  generateImage: (request: { prompt: string; alt?: string; purpose?: string; sourceUrl?: string; blockIndex?: number }) => Promise<WriterWorkbenchImage | null>;
  uploadImage: (file: File) => Promise<WriterWorkbenchImage | null>;
}

export const writerWorkbenchHostKey: InjectionKey<WriterWorkbenchHost> = Symbol("writer-workbench-host");

export function useWriterWorkbenchHost() {
  return hasInjectionContext() ? inject(writerWorkbenchHostKey, null) : null;
}

export function renderHostedWorkbenchPreview(html: string, title: string) {
  const root = document.createElement("div");
  root.innerHTML = html || "<p><br></p>";
  collectHtmlSourceLogicalBlocks(root).forEach((node, index) => {
    node.setAttribute("data-preview-source-index", String(index));
    node.setAttribute("data-preview-source-count", "1");
  });
  return fallbackHtmlDownloadDocument({ fragment: `<section>${root.innerHTML}</section>`, title });
}
