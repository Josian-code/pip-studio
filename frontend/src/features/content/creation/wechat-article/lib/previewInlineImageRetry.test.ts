import { beforeEach, describe, expect, it } from "vitest";

import {
  ensureInlineImageRetryButtons,
  friendlyInlineImageErrorMessage,
  inlineImageRetryPrompt,
  previewSlotPlainText,
} from "./previewInlineImageRetry";

describe("previewInlineImageRetry", () => {
  beforeEach(() => {
    document.body.innerHTML = "";
  });

  it("extracts slot plain text while ignoring inline image actions and buttons", () => {
    const slot = document.createElement("figure");
    slot.innerHTML = `
      <strong>失败</strong>
      <span>  正文\n提示 </span>
      <span class="pip-inline-image-actions"><button>重新生成配图</button></span>
      <button>其他按钮</button>
    `;

    expect(previewSlotPlainText(slot)).toBe("失败 正文 提示");
    expect(previewSlotPlainText(document.createTextNode("text"))).toBe("");
    expect(previewSlotPlainText(null)).toBe("");
  });

  it("normalizes technical provider errors into friendly messages", () => {
    expect(friendlyInlineImageErrorMessage()).toBe("配图生成失败，请稍后重试。");
    expect(friendlyInlineImageErrorMessage("  ")).toBe("配图生成失败，请稍后重试。");
    expect(friendlyInlineImageErrorMessage("All providers failed. Last error status=500")).toBe(
      "配图生成失败，请稍后重试或检查图片模型配置。"
    );
    expect(friendlyInlineImageErrorMessage("OpenAI returned non-JSON content-type=text/html")).toBe(
      "配图生成失败，请稍后重试或检查图片模型配置。"
    );
    expect(friendlyInlineImageErrorMessage("自定义错误")).toBe("自定义错误");
  });

  it("builds retry prompt from base prompt and nearby preview source text", () => {
    document.body.innerHTML = `
      <p data-preview-source-index="1">前文一 <button>忽略</button></p>
      <p data-preview-source-index="2">前文二</p>
      <figure data-ai-inline-image-slot="1" data-image-status="failed" data-preview-source-index="3" data-image-prompt="生成芯片插图">
        All providers failed. 原始失败提示
        <span class="pip-inline-image-actions"><button>重新生成配图</button></span>
      </figure>
      <p data-preview-source-index="4">后文一</p>
      <p data-preview-source-index="5">后文二</p>
    `;
    const slot = document.querySelector("[data-ai-inline-image-slot]");

    expect(inlineImageRetryPrompt(slot)).toBe(
      [
        "生成芯片插图",
        "插入位置附近正文：前文一 / 前文二 / 后文一 / 后文二",
        "重新生成时必须贴合这几段正文，不要做泛泛科技背景图、概念海报或无关人物场景。",
      ].join("\n")
    );
  });

  it("falls back to cleaned slot text when no base prompt exists", () => {
    document.body.innerHTML = `
      <figure data-ai-inline-image-slot="1" data-image-status="failed" data-preview-source-index="bad">
        All providers failed. 画一张办公室场景
      </figure>
    `;
    const slot = document.querySelector("[data-ai-inline-image-slot]");

    expect(inlineImageRetryPrompt(slot)).toBe(
      ["画一张办公室场景", "重新生成时必须贴合这几段正文，不要做泛泛科技背景图、概念海报或无关人物场景。"].join("\n")
    );
    expect(inlineImageRetryPrompt(null)).toBe(
      "重新生成时必须贴合这几段正文，不要做泛泛科技背景图、概念海报或无关人物场景。"
    );
  });

  it("adds retry button and updates failed slot copy", () => {
    document.body.innerHTML = `
      <figure data-ai-inline-image-slot="1" data-image-status="failed">
        <strong>原始标题</strong>
        <span>原始提示</span>
      </figure>
      <figure data-ai-inline-image-slot="1" data-image-status="completed">
        <strong>成功标题</strong>
        <span>成功提示</span>
      </figure>
    `;

    ensureInlineImageRetryButtons(document);

    const failed = document.querySelector("[data-image-status='failed']") as HTMLElement;
    const completed = document.querySelector("[data-image-status='completed']") as HTMLElement;
    expect(failed.querySelector("strong")?.textContent).toBe("配图生成失败");
    expect(failed.querySelector("span:not(.pip-inline-image-actions)")?.textContent).toBe(
      "配图暂时没有生成成功，可以点击下方按钮重新生成。"
    );
    expect(failed.querySelector(".pip-inline-image-actions")?.getAttribute("contenteditable")).toBe("false");
    expect(failed.querySelector("[data-inline-image-retry]")?.textContent).toBe("重新生成配图");
    expect(completed.querySelector("[data-inline-image-retry]")).toBeNull();
    expect(completed.querySelector("strong")?.textContent).toBe("成功标题");
  });

  it("keeps retry button injection idempotent while still refreshing copy", () => {
    document.body.innerHTML = `
      <figure data-ai-inline-image-slot="1" data-image-status="failed">
        <strong>原始标题</strong>
        <span>原始提示</span>
        <span class="pip-inline-image-actions" contenteditable="false"><button type="button" data-inline-image-retry="1">已有按钮</button></span>
      </figure>
    `;

    ensureInlineImageRetryButtons(document);
    ensureInlineImageRetryButtons(document);

    const slot = document.querySelector("[data-ai-inline-image-slot]") as HTMLElement;
    expect(slot.querySelector("strong")?.textContent).toBe("配图生成失败");
    expect(slot.querySelector("span:not(.pip-inline-image-actions)")?.textContent).toBe(
      "配图暂时没有生成成功，可以点击下方按钮重新生成。"
    );
    expect(slot.querySelectorAll("[data-inline-image-retry]")).toHaveLength(1);
    expect(slot.querySelector("[data-inline-image-retry]")?.textContent).toBe("已有按钮");
  });

  it("does nothing for missing documents or documents without body", () => {
    expect(ensureInlineImageRetryButtons(null)).toBeUndefined();
    expect(ensureInlineImageRetryButtons(undefined)).toBeUndefined();
  });
});
