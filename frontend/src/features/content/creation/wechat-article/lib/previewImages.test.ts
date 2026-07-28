import { describe, expect, it } from "vitest";

import {
  cleanImageCaptionText,
  generatedInlineImageSourceHtml,
  imageCaptionFromSourceNode,
  planImageCaption,
} from "./previewImages";

describe("previewImages", () => {
  it("does not use generated image filenames as captions", () => {
    const filename = "article-125970215171616-inline-20260608162211600260-b5397c95.png";
    const prompt =
      "这张图帮助读者理解三大巨头将AI智能体塞进企业级与核心入口的竞争格局。画面中分为三个清晰的蓝紫渐变光轴。";

    expect(cleanImageCaptionText(filename)).toBe("");
    expect(planImageCaption({ prompt }, filename)).toBe("三大巨头将AI智能体塞进企业级与核心入口的竞争格局");

    const html = generatedInlineImageSourceHtml("/material/images/" + filename, filename, "img_2", prompt, filename);

    expect(html).toContain("三大巨头将AI智能体塞进企业级与核心入口的竞争格局");
    expect(html).not.toContain(`>${filename}</span>`);
    expect(html).not.toContain(`data-image-caption="${filename}"`);
  });

  it("reads the existing caption from an inline image source node", () => {
    const block = document.createElement("p");
    block.setAttribute("data-image-caption", "AI巨头从单一对话助手向多任务智能体演进的格局对照");
    block.setAttribute("data-image-alt", "article-125970215171616-inline-20260608162211600260-b5397c95.png");
    block.innerHTML = "<strong>配图生成失败</strong>";

    expect(imageCaptionFromSourceNode(block)).toBe("AI巨头从单一对话助手向多任务智能体演进的格局对照");
  });
});
