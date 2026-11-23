import { Node, mergeAttributes } from "@tiptap/core";
import Blockquote from "@tiptap/extension-blockquote";
import TableHeader from "@tiptap/extension-table-header";

import { coerceStyleColor as readColor, darkenHex, hexToRgb } from "../../core/color";
import { getStyleValue } from "../../core/htmlStyle";
import { resolveTableHeaderTextColor as headerTextColor } from "../table/tableHtmlStyle";

import type { RichEditorNodeAttrs } from "../../../types";

type QuoteThemeDefaults = {
  background?: string | undefined;
  accent?: string | undefined;
};

type PreviewEditorSchemaOptions = {
  coerceStyleColor?: ((value: unknown, fallback?: string) => string) | undefined;
  extractStyleColor?: ((styleText: unknown, propertyName: unknown) => string) | undefined;
  normalizeHexColor?: ((value: unknown, fallback?: string) => string) | undefined;
  resolveQuoteAccentColor?: ((backgroundColor: string) => string) | undefined;
  resolveTableGridColor?: (() => string) | undefined;
  resolveTableHeaderTextColor?: ((backgroundColor: string) => string) | undefined;
  getQuoteThemeDefaults?: (() => QuoteThemeDefaults) | undefined;
};

function createWrapperNode(name: string, tag: string) {
  return Node.create({
    name,
    group: "block",
    content: "block*",
    defining: true,
    addAttributes() {
      return {
        class: { default: null },
        style: { default: null },
        "data-template-block": {
          default: null,
          parseHTML: (element) => element.getAttribute("data-template-block"),
        },
        "data-ww-source": {
          default: null,
          parseHTML: (element) => element.getAttribute("data-ww-source"),
        },
        "data-template-asset-id": {
          default: null,
          parseHTML: (element) => element.getAttribute("data-template-asset-id"),
        },
        "data-template-component-origin": {
          default: null,
          parseHTML: (element) => element.getAttribute("data-template-component-origin"),
        },
        "data-template-component-root": {
          default: null,
          parseHTML: (element) => element.getAttribute("data-template-component-root"),
        },
        "data-template-component-wrapper": {
          default: null,
          parseHTML: (element) => element.getAttribute("data-template-component-wrapper"),
        },
      };
    },
    parseHTML() {
      return [{ tag }];
    },
    renderHTML({ HTMLAttributes }) {
      return [tag, mergeAttributes(HTMLAttributes), 0];
    },
  });
}

export function createPreviewEditorSchemaExtensions(options: PreviewEditorSchemaOptions = {}) {
  const coerceStyleColor = options.coerceStyleColor ?? readColor;
  const extractStyleColor = options.extractStyleColor ?? ((style: unknown, property: unknown) => String(getStyleValue(style, String(property)) || ""));
  const normalizeHexColor = options.normalizeHexColor ?? ((value: unknown, fallback = "") => String(value || fallback));
  const resolveQuoteAccentColor = options.resolveQuoteAccentColor ?? darkenHex;
  const resolveTableGridColor = options.resolveTableGridColor ?? (() => "#e5e7eb");
  const resolveTableHeaderTextColor = options.resolveTableHeaderTextColor ?? ((color: string) => headerTextColor(color, hexToRgb));
  const getQuoteThemeDefaults = options.getQuoteThemeDefaults ?? (() => ({ background: "#f5f5ff", accent: "#5e5ce6" }));

  const ColoredBlockquote = Blockquote.extend({
    addAttributes() {
      const parent = this.parent?.() || {};
      return {
        ...parent,
        class: { default: null },
        style: {
          default: null,
          parseHTML: (element) => element.getAttribute("style"),
        },
        quoteBg: {
          default: null,
          parseHTML: (element) =>
            coerceStyleColor(element.getAttribute("data-quote-bg")) ||
            element.style.backgroundColor ||
            coerceStyleColor(extractStyleColor(element.getAttribute("style"), "background(?:-color)?")) ||
            getQuoteThemeDefaults().background,
        },
        quoteAccent: {
          default: null,
          parseHTML: (element) =>
            coerceStyleColor(element.getAttribute("data-quote-accent")) ||
            element.style.borderLeftColor ||
            coerceStyleColor(extractStyleColor(element.getAttribute("style"), "border-left(?:-color)?")) ||
            getQuoteThemeDefaults().accent,
        },
      };
    },
    renderHTML({ HTMLAttributes }) {
      const defaults = getQuoteThemeDefaults();
      const background = normalizeHexColor(HTMLAttributes["quoteBg"], defaults.background);
      const accent =
        normalizeHexColor(HTMLAttributes["quoteAccent"], defaults.accent) || resolveQuoteAccentColor(background);
      const styleParts = [HTMLAttributes["style"]].filter(Boolean);
      if (background) styleParts.push(`background-color: ${background}`);
      if (accent) styleParts.push(`border-left-color: ${accent}`);
      const attrs: RichEditorNodeAttrs = {
        ...HTMLAttributes,
        style: styleParts.join("; "),
        "data-quote-bg": background || null,
        "data-quote-accent": accent || null,
      };
      delete attrs["quoteBg"];
      delete attrs["quoteAccent"];
      return ["blockquote", mergeAttributes(attrs), 0];
    },
  });

  const ColoredTableHeader = TableHeader.extend({
    addAttributes() {
      const parent = this.parent?.() || {};
      return {
        ...parent,
        style: {
          default: null,
          parseHTML: (element) => element.getAttribute("style"),
        },
        headerBg: {
          default: null,
          parseHTML: (element) =>
            normalizeHexColor(element.getAttribute("data-header-bg")) ||
            element.style.backgroundColor ||
            normalizeHexColor(extractStyleColor(element.getAttribute("style"), "background(?:-color)?")),
        },
      };
    },
    renderHTML({ HTMLAttributes }) {
      const background = normalizeHexColor(HTMLAttributes["headerBg"]);
      const styleParts = [HTMLAttributes["style"]].filter(Boolean);
      if (background) {
        styleParts.push(`background: ${background}`);
        styleParts.push(`background-color: ${background}`);
        styleParts.push("background-image: none");
        styleParts.push(`color: ${resolveTableHeaderTextColor(background)}`);
        styleParts.push(`border-color: ${resolveTableGridColor()}`);
      }
      const attrs: RichEditorNodeAttrs = {
        ...HTMLAttributes,
        style: styleParts.join("; "),
        "data-header-bg": background || null,
      };
      delete attrs["headerBg"];
      return ["th", mergeAttributes(attrs), 0];
    },
  });

  return {
    ColoredBlockquote,
    ColoredTableHeader,
    TemplateArticle: createWrapperNode("templateArticle", "article"),
    TemplateDiv: createWrapperNode("templateDiv", "div"),
    TemplateSection: createWrapperNode("templateSection", "section"),
  };
}
