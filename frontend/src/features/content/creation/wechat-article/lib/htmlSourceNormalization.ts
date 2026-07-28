import { stripPreviewEditingAttrs } from "@/features/content/rich-editor";

import { stripLeadingDuplicateHtmlTitle } from "./contentTitle";
import {
  buildEditableHtmlSource,
  normalizeGeneratedInlineImageCaptions,
  repairHeadingBodyBoundaries,
  wrapTopLevelTextNodesAsParagraphs,
} from "./htmlEditorNormalization";
import {
  convertTemplateContainerSyntaxToHtml,
  looksLikeHtmlMarkup,
  looksLikeMarkdownBlockContent,
  markdownishHtmlBlocks,
} from "./markdownishHtml";

type HtmlSourceNormalizationOptions = {
  fallbackTitle?: unknown | undefined;
  normalizeHeadingTypography?: ((root: HTMLElement) => void) | undefined;
};

export function normalizeHtmlSourceForEditor(html: unknown, options: HtmlSourceNormalizationOptions = {}): string {
  const fallbackTitle = String(options.fallbackTitle || "");
  const normalizeHeadingTypography = options.normalizeHeadingTypography || (() => {});
  const raw = convertTemplateContainerSyntaxToHtml(html);
  if (!raw) {
    return "";
  }
  if (!looksLikeHtmlMarkup(raw) && looksLikeMarkdownBlockContent(raw)) {
    return normalizeHtmlSourceForEditor(markdownishHtmlBlocks(raw), options);
  }
  const wrapper = document.createElement("div");
  wrapper.innerHTML = raw;
  stripPreviewEditingAttrs(wrapper);
  normalizeGeneratedInlineImageCaptions(wrapper);
  wrapTopLevelTextNodesAsParagraphs(wrapper);
  Array.from(wrapper.querySelectorAll("p, div, section")).forEach((node) => {
    if (!(node instanceof HTMLElement)) return;
    if (node.children.length) return;
    const text = node.textContent?.trim() || "";
    const heading = text.match(/^(#{1,6})\s+(.+)$/);
    const headingMark = heading?.[1] || "";
    const headingText = heading?.[2] || "";
    if (headingMark && headingText) {
      const level = Math.min(6, headingMark.length);
      const replacement = document.createElement(`h${level}`);
      replacement.textContent = headingText.trim();
      node.replaceWith(replacement);
      return;
    }
    if (/^(?:-{3,}|\*{3,}|_{3,})$/.test(text)) {
      node.remove();
    }
  });
  wrapper.querySelectorAll("h1").forEach((node) => node.remove());
  stripLeadingDuplicateHtmlTitle(wrapper, fallbackTitle);
  repairHeadingBodyBoundaries(wrapper);
  normalizeHeadingTypography(wrapper);
  return buildEditableHtmlSource(wrapper.innerHTML.trim());
}
