import { describe, expect, it } from "vitest";

import { BASE_PREVIEW_QUOTE_ACCENT, BASE_PREVIEW_QUOTE_BG } from "../config";
import {
  normalizePreviewHexColor,
  previewCssColorToHex,
  previewHexToRgb,
  resolvePreviewTableGridColor,
  resolvePreviewTableHeaderTextColor,
  resolvePreviewThemeQuoteDefaults,
} from "./previewTheme";

describe("previewTheme", () => {
  it("normalizes six-digit hex colors and keeps fallback semantics", () => {
    expect(normalizePreviewHexColor("ABCDEF")).toBe("#abcdef");
    expect(normalizePreviewHexColor("#123abc")).toBe("#123abc");
    expect(normalizePreviewHexColor("#fff", "#000000")).toBe("#000000");
    expect(normalizePreviewHexColor(null, "#111111")).toBe("#111111");
  });

  it("converts preview hex and css rgb colors", () => {
    expect(previewHexToRgb("#0a1b2c")).toEqual({ r: 10, g: 27, b: 44 });
    expect(previewHexToRgb("bad")).toBeNull();
    expect(previewCssColorToHex("rgb(10, 20, 30)")).toBe("#0a141e");
    expect(previewCssColorToHex("rgba(10.4, 20.5, 300, 0.2)")).toBe("#0a15ff");
    expect(previewCssColorToHex("rgba(10, 20, 30, 0)")).toBe("");
    expect(previewCssColorToHex("transparent")).toBe("");
  });

  it("resolves table header text color and grid color", () => {
    expect(resolvePreviewTableHeaderTextColor("#ffffff")).toBe("#1f2d26");
    expect(resolvePreviewTableHeaderTextColor("#000000")).toBe("#ffffff");
    expect(resolvePreviewTableHeaderTextColor("bad")).toBe("#1f2d26");
    expect(resolvePreviewTableGridColor()).toBe("#d0d5dd");
  });

  it("resolves quote defaults from theme colors first", () => {
    expect(
      resolvePreviewThemeQuoteDefaults(
        {
          primary: "#123456",
          quote_bg: "#abcdef",
          quote_border: "#654321",
        },
        ""
      )
    ).toEqual({
      background: "#abcdef",
      accent: "#654321",
    });
  });

  it("falls back to preview document quote style and base constants", () => {
    const previewDoc = `
      <style>
        body { color: #111111; }
        blockquote {
          background-color: #ddeeff;
          border-left: 4px solid #336699;
        }
      </style>
    `;

    expect(resolvePreviewThemeQuoteDefaults({}, previewDoc)).toEqual({
      background: "#ddeeff",
      accent: "#336699",
    });
    expect(resolvePreviewThemeQuoteDefaults({}, "")).toEqual({
      background: BASE_PREVIEW_QUOTE_BG,
      accent: BASE_PREVIEW_QUOTE_ACCENT,
    });
  });
});
