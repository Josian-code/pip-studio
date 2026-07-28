import { describe, expect, it } from "vitest";

import { isAssetTemplateKind, isDirectAssetTemplateKind } from "./templateAssetKind";

describe("templateAssetKind", () => {
  it("detects all asset template kinds with existing trim semantics", () => {
    expect(isAssetTemplateKind("html_template")).toBe(true);
    expect(isAssetTemplateKind(" learned_html_template ")).toBe(true);
    expect(isAssetTemplateKind("markdown_template")).toBe(true);
  });

  it("detects only direct asset template kinds", () => {
    expect(isDirectAssetTemplateKind("html_template")).toBe(true);
    expect(isDirectAssetTemplateKind("markdown_template")).toBe(true);
    expect(isDirectAssetTemplateKind("learned_html_template")).toBe(false);
  });

  it("rejects empty and unsupported template kinds", () => {
    expect(isAssetTemplateKind("")).toBe(false);
    expect(isAssetTemplateKind(null)).toBe(false);
    expect(isAssetTemplateKind("system_theme")).toBe(false);
    expect(isDirectAssetTemplateKind(undefined)).toBe(false);
  });
});
