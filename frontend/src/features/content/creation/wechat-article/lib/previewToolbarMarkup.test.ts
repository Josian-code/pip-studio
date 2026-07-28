import { beforeEach, describe, expect, it } from "vitest";

import {
  mountPreviewIframeToolbar,
  normalizePreviewFontSize,
  previewFontSizeForNode,
  previewIframeToolbarHtml,
  previewToolbarBlockTypeForNode,
} from "./previewToolbarMarkup";

function toolbarDocument() {
  return document;
}

describe("previewToolbarMarkup", () => {
  beforeEach(() => {
    document.body.innerHTML = "";
  });

  it("keeps the existing toolbar commands and visible copy", () => {
    const doc = toolbarDocument();
    const wrapper = doc.createElement("div");
    wrapper.innerHTML = previewIframeToolbarHtml;

    expect(
      Array.from(wrapper.querySelectorAll("[data-preview-command]")).map((node) =>
        node.getAttribute("data-preview-command")
      )
    ).toEqual([
      "undo",
      "redo",
      "heading",
      "font-size",
      "bold",
      "italic",
      "underline",
      "strike",
      "text-color",
      "highlight",
      "align-left",
      "align-center",
      "align-right",
      "quote",
      "list-style",
      "link",
      "unlink",
      "divider",
      "clear",
      "ai-polish",
      "ai-expand",
      "ai-shorten",
      "copy-article",
      "download-article",
    ]);
    expect(wrapper.querySelector("[data-preview-command='heading'] option")?.textContent).toBe("正文");
    expect(wrapper.querySelector("[data-preview-command='ai-polish']")?.getAttribute("title")).toBe("AI 润色");
    expect(wrapper.querySelector("[data-preview-command='download-article']")?.getAttribute("aria-label")).toBe(
      "下载 HTML"
    );
    expect(wrapper.querySelector(".toolbar-hint")?.textContent).toBe(
      "点具体段落后直接改，标题/引用/列表都会按当前块生效"
    );
  });

  it("mounts toolbar before existing body content and dispatches button commands", () => {
    const doc = toolbarDocument();
    const first = doc.createElement("p");
    first.textContent = "正文";
    doc.body.appendChild(first);
    const commands: Array<[string, string | undefined]> = [];

    const cleanup = mountPreviewIframeToolbar(doc, {
      onCommand: (command, value) => commands.push([command, value]),
    });

    const toolbar = doc.getElementById("pip-preview-toolbar");
    const boldButton = toolbar?.querySelector("[data-preview-command='bold']");
    const clickEvent = new doc.defaultView!.MouseEvent("click", { bubbles: true, cancelable: true });
    boldButton?.dispatchEvent(clickEvent);

    expect(doc.body.firstElementChild).toBe(toolbar);
    expect(commands).toEqual([["bold", undefined]]);
    expect(clickEvent.defaultPrevented).toBe(true);

    cleanup?.();
    expect(doc.getElementById("pip-preview-toolbar")).toBeNull();

    boldButton?.dispatchEvent(new doc.defaultView!.MouseEvent("click", { bubbles: true, cancelable: true }));
    expect(commands).toEqual([["bold", undefined]]);
  });

  it("prevents mousedown only for command targets", () => {
    const doc = toolbarDocument();
    mountPreviewIframeToolbar(doc);
    const toolbar = doc.getElementById("pip-preview-toolbar");
    const italicInner = toolbar?.querySelector("[data-preview-command='italic'] em");
    const hint = toolbar?.querySelector(".toolbar-hint");

    const commandEvent = new doc.defaultView!.MouseEvent("mousedown", { bubbles: true, cancelable: true });
    italicInner?.dispatchEvent(commandEvent);
    const hintEvent = new doc.defaultView!.MouseEvent("mousedown", { bubbles: true, cancelable: true });
    hint?.dispatchEvent(hintEvent);

    expect(commandEvent.defaultPrevented).toBe(true);
    expect(hintEvent.defaultPrevented).toBe(false);
  });

  it("dispatches select and color input change commands with values", () => {
    const doc = toolbarDocument();
    const commands: Array<[string, string | undefined]> = [];
    mountPreviewIframeToolbar(doc, {
      onCommand: (command, value) => commands.push([command, value]),
    });

    const fontSize = doc.querySelector("[data-preview-command='font-size']") as HTMLSelectElement;
    fontSize.value = "18px";
    fontSize.dispatchEvent(new doc.defaultView!.Event("change", { bubbles: true }));

    const textColor = doc.querySelector("[data-preview-command='text-color']") as HTMLInputElement;
    textColor.value = "#112233";
    textColor.dispatchEvent(new doc.defaultView!.Event("change", { bubbles: true }));

    expect(commands).toEqual([
      ["font-size", "18px"],
      ["text-color", "#112233"],
    ]);
  });

  it("normalizes toolbar block type and font size with existing fallbacks", () => {
    const doc = toolbarDocument();
    const h2 = doc.createElement("h2");
    const paragraph = doc.createElement("p");
    const span = doc.createElement("span");
    span.style.fontSize = "17.44px";

    expect(previewToolbarBlockTypeForNode(h2, ["h2", "h3"])).toBe("h2");
    expect(previewToolbarBlockTypeForNode(paragraph, ["h2", "h3"])).toBe("paragraph");
    expect(previewToolbarBlockTypeForNode(null, ["h2", "h3"])).toBe("paragraph");
    expect(normalizePreviewFontSize(" 18 ")).toBe("18px");
    expect(normalizePreviewFontSize("bad")).toBe("");
    expect(previewFontSizeForNode(span)).toBe("17.4px");
    expect(previewFontSizeForNode(null)).toBe("16px");
  });

  it("falls back to computed style and guards getComputedStyle errors", () => {
    const doc = toolbarDocument();
    const node = doc.createElement("p");
    doc.body.appendChild(node);
    Object.defineProperty(doc.defaultView, "getComputedStyle", {
      configurable: true,
      value: () => ({ fontSize: "21.2px" }),
    });

    expect(previewFontSizeForNode(node)).toBe("21.2px");

    Object.defineProperty(doc.defaultView, "getComputedStyle", {
      configurable: true,
      value: () => {
        throw new Error("layout unavailable");
      },
    });

    expect(previewFontSizeForNode(node)).toBe("16px");
  });

  it("returns null when mounting without a document body", () => {
    expect(mountPreviewIframeToolbar(null)).toBeNull();
    expect(mountPreviewIframeToolbar(undefined)).toBeNull();
  });
});
