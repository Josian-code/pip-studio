import { BASE_PREVIEW_QUOTE_ACCENT, BASE_PREVIEW_QUOTE_BG } from "../config";

type PreviewRgb = {
  b: number;
  g: number;
  r: number;
};

type PreviewThemeColors = {
  primary?: unknown | undefined;
  quote_bg?: unknown | undefined;
  quote_border?: unknown | undefined;
};

export function normalizePreviewHexColor(value: unknown, fallback = ""): string {
  const text = String(value || "")
    .trim()
    .replace(/^#?/, "#")
    .toLowerCase();
  return /^#[\da-f]{6}$/i.test(text) ? text : fallback;
}

export function previewHexToRgb(hex: unknown): PreviewRgb | null {
  const normalized = normalizePreviewHexColor(hex);
  if (!normalized) return null;
  const value = normalized.slice(1);
  return {
    r: parseInt(value.slice(0, 2), 16),
    g: parseInt(value.slice(2, 4), 16),
    b: parseInt(value.slice(4, 6), 16),
  };
}

export function previewCssColorToHex(value: unknown): string {
  const raw = String(value || "").trim();
  const hex = normalizePreviewHexColor(raw);
  if (hex) return hex;
  const match = raw.match(/^rgba?\(\s*([\d.]+)\s*,\s*([\d.]+)\s*,\s*([\d.]+)(?:\s*,\s*([\d.]+))?\s*\)$/i);
  if (!match) return "";
  const alpha = match[4] === undefined ? 1 : Number(match[4]);
  if (Number.isFinite(alpha) && alpha <= 0) return "";
  const parts = [match[1], match[2], match[3]].map((item) => {
    const value = Math.max(0, Math.min(255, Math.round(Number(item) || 0)));
    return value.toString(16).padStart(2, "0");
  });
  return `#${parts.join("")}`;
}

export function resolvePreviewTableHeaderTextColor(backgroundColor: unknown): string {
  const rgb = previewHexToRgb(backgroundColor);
  if (!rgb) return "#1f2d26";
  const brightness = rgb.r * 0.299 + rgb.g * 0.587 + rgb.b * 0.114;
  return brightness >= 186 ? "#1f2d26" : "#ffffff";
}

export function resolvePreviewTableGridColor(): string {
  return "#d0d5dd";
}

function extractPreviewDocQuoteThemeDefaults(previewDoc: unknown): { accent: string; background: string } {
  const html = String(previewDoc || "");
  if (!html.trim()) return { background: "", accent: "" };
  const styleText = Array.from(html.matchAll(/<style[^>]*>([\s\S]*?)<\/style>/gi))
    .map((match) => match[1] || "")
    .join("\n");
  if (!styleText.trim()) return { background: "", accent: "" };
  const blockquoteRule = styleText.match(/blockquote\s*\{([\s\S]*?)\}/i)?.[1] || "";
  if (!blockquoteRule.trim()) return { background: "", accent: "" };
  const background = normalizePreviewHexColor(
    blockquoteRule.match(/background(?:-color)?\s*:\s*([^;]+)/i)?.[1]?.match(/#[\da-f]{6}/i)?.[0] || ""
  );
  const accent = normalizePreviewHexColor(
    blockquoteRule.match(/border-left(?:-color)?\s*:\s*([^;]+)/i)?.[1]?.match(/#[\da-f]{6}/i)?.[0] || ""
  );
  return { background, accent };
}

export function resolvePreviewThemeQuoteDefaults(
  themeColors: PreviewThemeColors | null | undefined = {},
  previewDoc: unknown = ""
): { accent: string; background: string } {
  const previewDocDefaults = extractPreviewDocQuoteThemeDefaults(previewDoc);
  const background =
    normalizePreviewHexColor(themeColors?.quote_bg || "", previewDocDefaults.background || BASE_PREVIEW_QUOTE_BG) ||
    BASE_PREVIEW_QUOTE_BG;
  const accent =
    normalizePreviewHexColor(
      themeColors?.quote_border || themeColors?.primary || "",
      previewDocDefaults.accent || BASE_PREVIEW_QUOTE_ACCENT
    ) || BASE_PREVIEW_QUOTE_ACCENT;
  return { background, accent };
}
