import { describe, expect, it } from "vitest";

import { previewAiContext, previewNodeText } from "./previewAiContext";

function buildNode(bodyText: string, nodeText: string, innerText = nodeText) {
  const node = document.createElement("p");
  node.textContent = nodeText;
  Object.defineProperty(node, "innerText", {
    configurable: true,
    value: innerText,
  });
  Object.defineProperty(document.body, "innerText", {
    configurable: true,
    value: bodyText,
  });
  return node;
}

describe("previewAiContext", () => {
  it("normalizes preview node text with existing innerText priority", () => {
    const node = document.createElement("p");
    node.textContent = "fallback";
    Object.defineProperty(node, "innerText", {
      configurable: true,
      value: "  第一行   \n 第二行  ",
    });

    expect(previewNodeText(node)).toBe("第一行\n 第二行");
  });

  it("falls back to textContent when innerText is empty", () => {
    const node = document.createElement("p");
    node.textContent = "  正文文本  ";

    expect(previewNodeText(node)).toBe("正文文本");
  });

  it("uses selected text as the context marker when it exists in body text", () => {
    const node = buildNode("前文一前文二选中句子后文一后文二", "节点全文", "节点全文");

    expect(previewAiContext(node, "选中句子")).toEqual({
      before: "前文一前文二",
      after: "后文一后文二",
    });
  });

  it("falls back to node text when selected text is missing", () => {
    const node = buildNode("开头内容节点全文结尾内容", "节点全文", "节点全文");

    expect(previewAiContext(node, "不存在的选中内容")).toEqual({
      before: "开头内容",
      after: "结尾内容",
    });
  });

  it("returns bounded body context when node text cannot be found", () => {
    const bodyText = `${"前".repeat(1200)}正文${"后".repeat(900)}`;
    const node = buildNode(bodyText, "不在正文里", "不在正文里");

    const context = previewAiContext(node);

    expect(context.before).toHaveLength(1000);
    expect(context.before).toBe(bodyText.slice(0, 1000));
    expect(context.after).toHaveLength(800);
    expect(context.after).toBe(bodyText.slice(-800));
  });

  it("keeps selected-text slicing bounded to previous 1000 and next 800 characters", () => {
    const bodyText = `${"前".repeat(1200)}选中句子${"后".repeat(900)}`;
    const node = buildNode(bodyText, "选中句子", "选中句子");

    const context = previewAiContext(node, "选中句子");

    expect(context.before).toHaveLength(1000);
    expect(context.before).toBe("前".repeat(1000));
    expect(context.after).toHaveLength(800);
    expect(context.after).toBe("后".repeat(800));
  });
});
