import { describe, expect, it } from "vitest";

import { compactUserMessage, presentUserMessage } from "./messagePresentation";

describe("messagePresentation", () => {
  it("keeps one summary and separates multiline business details", () => {
    expect(presentUserMessage("保存失败\n标题不能为空\n渠道不能为空")).toEqual({
      details: ["标题不能为空", "渠道不能为空"],
      omittedDetailCount: 0,
      summary: "保存失败",
    });
  });

  it("keeps global messages compact and reports hidden detail count", () => {
    expect(compactUserMessage("保存失败\n标题不能为空\n渠道不能为空")).toBe(
      "保存失败；标题不能为空（另有 1 项）"
    );
  });

  it("does not expose technical stack traces to users", () => {
    expect(compactUserMessage(
      "org.springframework.web.servlet.resource.NoResourceFoundException: No static resource\n" +
      "\tat org.springframework.web.servlet.resource.ResourceHttpRequestHandler.handleRequest(ResourceHttpRequestHandler.java:586)"
    )).toBe("系统处理失败，请稍后重试");
  });
});
