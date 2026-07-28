import { richEditorHeadingTags } from "@/features/content/rich-editor";

import { BASE_PREVIEW_QUOTE_ACCENT } from "../config";
import { normalizePreviewHexColor } from "./previewTheme";

interface PreviewBlockTypographyStyle {
  borderWidth?: string | undefined;
  fontSize: string;
  fontWeight: string;
  lineHeight: string;
  margin: string;
  paddingLeft?: string | undefined;
}

interface PreviewTypographyOptions {
  fallbackAccent?: unknown | undefined;
  headingTags?: string[] | undefined;
  primaryColor?: unknown | undefined;
  quoteAccent?: unknown | undefined;
}

const PREVIEW_BLOCK_TYPOGRAPHY_STYLES: Record<string, PreviewBlockTypographyStyle> = {
  h1: { fontSize: "34px", lineHeight: "1.24", fontWeight: "800", margin: "34px 0 20px" },
  h2: {
    fontSize: "30px",
    lineHeight: "1.28",
    fontWeight: "800",
    margin: "30px 0 18px",
    paddingLeft: "14px",
    borderWidth: "4px",
  },
  h3: {
    fontSize: "26px",
    lineHeight: "1.35",
    fontWeight: "750",
    margin: "26px 0 15px",
    paddingLeft: "12px",
    borderWidth: "4px",
  },
  h4: {
    fontSize: "22px",
    lineHeight: "1.45",
    fontWeight: "700",
    margin: "22px 0 12px",
    paddingLeft: "10px",
    borderWidth: "3px",
  },
  h5: {
    fontSize: "20px",
    lineHeight: "1.5",
    fontWeight: "700",
    margin: "20px 0 10px",
    paddingLeft: "9px",
    borderWidth: "3px",
  },
  h6: {
    fontSize: "18px",
    lineHeight: "1.55",
    fontWeight: "650",
    margin: "18px 0 9px",
    paddingLeft: "8px",
    borderWidth: "3px",
  },
  h7: {
    fontSize: "17px",
    lineHeight: "1.6",
    fontWeight: "650",
    margin: "16px 0 8px",
    paddingLeft: "8px",
    borderWidth: "2px",
  },
  p: { fontSize: "16px", lineHeight: "1.9", fontWeight: "400", margin: "0 0 18px" },
};

function isDomElement(node: unknown): node is HTMLElement {
  return Boolean(node && (node as { nodeType?: unknown }).nodeType === 1);
}

function previewHeadingAccentForNode(node: unknown, options: PreviewTypographyOptions = {}) {
  const styleText = String(
    (node as { getAttribute?: (name: string) => string | null } | null)?.getAttribute?.("style") || ""
  );
  const inlineAccent =
    styleText.match(/(?:border-left|border-bottom|background(?:-image)?)\s*:[^;]*(#[\da-f]{6})/i)?.[1] || "";
  return (
    normalizePreviewHexColor(inlineAccent) ||
    normalizePreviewHexColor(options.primaryColor || "") ||
    normalizePreviewHexColor(options.quoteAccent || "") ||
    normalizePreviewHexColor(options.fallbackAccent || "") ||
    BASE_PREVIEW_QUOTE_ACCENT
  );
}

export function applyPreviewBlockTypography(node: unknown, tagName?: unknown, options: PreviewTypographyOptions = {}) {
  if (!isDomElement(node)) return;
  if (node.closest?.("[data-ww-source='template-asset'], [data-template-asset-id]")) return;
  const normalized = String(tagName || node.tagName || "").toLowerCase();
  if (!Object.prototype.hasOwnProperty.call(PREVIEW_BLOCK_TYPOGRAPHY_STYLES, normalized)) return;
  const style = PREVIEW_BLOCK_TYPOGRAPHY_STYLES[normalized] || PREVIEW_BLOCK_TYPOGRAPHY_STYLES["p"];
  if (!style) return;
  const headingTags = options.headingTags || richEditorHeadingTags;
  node.style.fontSize = style.fontSize;
  node.style.lineHeight = style.lineHeight;
  node.style.fontWeight = style.fontWeight;
  node.style.margin = style.margin;
  node.style.letterSpacing = "0";
  node.style.display = "block";
  if (normalized !== "h1" && headingTags.includes(normalized)) {
    const accent = previewHeadingAccentForNode(node, options);
    node.style.paddingLeft = style.paddingLeft || "";
    node.style.borderLeft = `${style.borderWidth} solid ${accent}`;
    node.style.paddingBottom = "0";
    node.style.borderBottom = "0";
    node.style.backgroundImage = "none";
    node.style.backgroundSize = "auto";
    node.style.backgroundPosition = "initial";
    node.style.backgroundRepeat = "initial";
  }
  if (normalized === "p") {
    node.style.paddingLeft = "";
    node.style.borderLeft = "";
    node.style.borderLeftStyle = "";
    node.style.borderLeftWidth = "";
    node.style.borderLeftColor = "";
    node.style.paddingBottom = "";
    node.style.borderBottom = "";
    node.style.backgroundImage = "none";
    node.style.backgroundSize = "auto";
    node.style.backgroundPosition = "initial";
    node.style.backgroundRepeat = "initial";
  }
}

export function normalizePreviewHeadingTypography(root: unknown, options: PreviewTypographyOptions = {}) {
  if (!(root as { querySelectorAll?: unknown } | null)?.querySelectorAll) return;
  (root as ParentNode).querySelectorAll("h2, h3, h4").forEach((node) => {
    const tagName = String(node.tagName || "").toLowerCase();
    applyPreviewBlockTypography(node, tagName, options);
  });
}

export function normalizePreviewDocumentHeadingTypography(srcdoc: unknown, options: PreviewTypographyOptions = {}) {
  const raw = String(srcdoc || "").trim();
  if (!raw) return raw;
  const Parser = globalThis.DOMParser;
  if (!Parser) return raw;
  const parsed = new Parser().parseFromString(raw, "text/html");
  if (!parsed?.documentElement || !parsed.body) return raw;
  normalizePreviewHeadingTypography(parsed.body, options);
  const doctype = raw.toLowerCase().startsWith("<!doctype") ? "<!doctype html>\n" : "";
  return `${doctype}${parsed.documentElement.outerHTML}`;
}

export function previewSourceBlockHtml(tagName: unknown, innerHtml: unknown, options: PreviewTypographyOptions = {}) {
  const normalized = String(tagName || "p").toLowerCase();
  const doc = document.implementation.createHTMLDocument("");
  const node = doc.createElement(normalized);
  node.innerHTML = String(innerHtml || "").trim() || "<br>";
  applyPreviewBlockTypography(node, normalized, options);
  return node.outerHTML.trim();
}
