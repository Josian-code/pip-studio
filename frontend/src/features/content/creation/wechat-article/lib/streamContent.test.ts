import { describe, expect, it } from "vitest";

import {
  containsStreamPlaceholderMarker,
  normalizedIncomingStreamBody,
  plainStreamContentLength,
  shouldApplyFinalStreamContent,
} from "./streamContent";

const separateLeadingTitle = (raw: string, format: unknown, title: unknown) => ({
  body: String(raw || "")
    .replace(new RegExp(`^#\\s*${title}\\s*\\n*`), "")
    .trim(),
  format,
});

describe("streamContent", () => {
  it("detects stream placeholder markers with existing string fallback semantics", () => {
    expect(containsStreamPlaceholderMarker('<p data-stream-placeholder="1"></p>')).toBe(true);
    expect(containsStreamPlaceholderMarker('<p data-stream-placeholder="0"></p>')).toBe(false);
    expect(containsStreamPlaceholderMarker(null)).toBe(false);
    expect(containsStreamPlaceholderMarker(0)).toBe(false);
  });

  it("normalizes html content through the html normalizer and falls back to current format", () => {
    const calls: Array<[string, string]> = [];
    const body = normalizedIncomingStreamBody("<h1>标题</h1><p>正文</p>", "", {
      currentFormat: "html",
      normalizeHtmlSource: (raw, title) => {
        calls.push([raw, String(title)]);
        return raw.replace("<h1>标题</h1>", "");
      },
      title: "标题",
    });

    expect(body).toBe("<p>正文</p>");
    expect(calls).toEqual([["<h1>标题</h1><p>正文</p>", "标题"]]);
  });

  it("normalizes markdown content through leading title separation", () => {
    expect(
      normalizedIncomingStreamBody("# 标题\n正文", "markdown", {
        separateLeadingTitle,
        title: "标题",
      })
    ).toBe("正文");

    expect(normalizedIncomingStreamBody("# 标题\n正文", "markdown")).toBe("");
  });

  it("computes plain content length for markdown and html bodies", () => {
    expect(
      plainStreamContentLength("# 标题\n- 要点 **强** `code`", "markdown", {
        separateLeadingTitle: (raw) => ({ body: raw }),
      })
    ).toBe(9);

    expect(
      plainStreamContentLength("<p>正文 <strong>A</strong></p>", "html", {
        normalizeHtmlSource: (raw) => raw,
      })
    ).toBe(3);
  });

  it("keeps final stream content application rules unchanged", () => {
    const options = {
      currentBody: "",
      separateLeadingTitle: (raw: string) => ({ body: raw }),
    };

    expect(shouldApplyFinalStreamContent("", "markdown", options)).toBe(false);
    expect(shouldApplyFinalStreamContent("正文", "markdown", options)).toBe(true);
    expect(
      shouldApplyFinalStreamContent("正文", "markdown", {
        ...options,
        currentBody: "正文",
      })
    ).toBe(false);
    expect(
      shouldApplyFinalStreamContent("短正文", "markdown", {
        ...options,
        currentBody: "x".repeat(200),
      })
    ).toBe(false);
    expect(
      shouldApplyFinalStreamContent("短正文", "markdown", {
        ...options,
        currentBody: "x".repeat(200),
        force: true,
      })
    ).toBe(true);
    expect(
      shouldApplyFinalStreamContent("x".repeat(120), "markdown", {
        ...options,
        currentBody: "x".repeat(200),
      })
    ).toBe(true);
  });
});
