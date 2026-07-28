import { beforeEach, describe, expect, it } from "vitest";

import {
  imageSourceDescriptor,
  normalizedImageDescriptorText,
  removeMatchingImagePlaceholdersFromBlocks,
  syncPreviewMovableImageBlocks,
} from "./previewImageBlocks";

describe("previewImageBlocks", () => {
  beforeEach(() => {
    document.body.innerHTML = "";
  });

  it("normalizes descriptor text with existing falsy fallback behavior", () => {
    expect(normalizedImageDescriptorText("  第一行\n 第二\t行  ")).toBe("第一行 第二 行");
    expect(normalizedImageDescriptorText(0)).toBe("");
    expect(normalizedImageDescriptorText(null)).toBe("");
  });

  it("extracts image number and useful unique descriptor texts from image blocks", () => {
    const block = document.createElement("figure");
    block.setAttribute("data-image-id", "section-img_12-main");
    block.innerHTML = '<img alt="这是一段足够长的图片描述"><figcaption>这是一段足够长的图片描述</figcaption>';

    expect(imageSourceDescriptor(block)).toEqual({
      number: 12,
      texts: ["这是一段足够长的图片描述"],
    });

    const nested = document.createElement("p");
    nested.innerHTML = '<span data-image-id="img-7"></span><img alt="配图"><span>短</span>';

    expect(imageSourceDescriptor(nested)).toEqual({ number: 7, texts: [] });
    expect(imageSourceDescriptor(null)).toEqual({ number: null, texts: [] });
  });

  it("removes matching inline image placeholders by number or descriptor text", () => {
    const root = document.createElement("div");
    root.innerHTML = `
      <p id="number">[图片 2：一个很长的占位描述]</p>
      <section id="text">【 图片 9：一个很长的占位描述扩展 】</section>
      <div id="keep">[图片 4：其他描述]</div>
      <p id="image"><img src="/x.png" alt="">[图片 2：一个很长的占位描述]</p>
    `;
    const blocks = Array.from(root.children);

    expect(removeMatchingImagePlaceholdersFromBlocks(blocks, { number: 2, texts: [] })).toBe(1);
    expect(root.querySelector("#number")).toBeNull();
    expect(root.querySelector("#image")).not.toBeNull();

    expect(
      removeMatchingImagePlaceholdersFromBlocks(Array.from(root.children), { texts: ["一个很长的占位描述"] })
    ).toBe(1);
    expect(root.querySelector("#text")).toBeNull();
    expect(root.querySelector("#keep")).not.toBeNull();
  });

  it("does not remove placeholders without descriptor data or inside the excluded node", () => {
    const root = document.createElement("div");
    root.innerHTML = `
      <section id="excluded"><p id="child">[图片 5：一个很长的占位描述]</p></section>
      <p id="target">[图片 5：一个很长的占位描述]</p>
    `;
    const excluded = root.querySelector("#excluded") as HTMLElement;

    expect(removeMatchingImagePlaceholdersFromBlocks(Array.from(root.children), { texts: [] })).toBe(0);
    expect(removeMatchingImagePlaceholdersFromBlocks(Array.from(root.children), { number: 5 }, excluded)).toBe(1);
    expect(root.querySelector("#child")).not.toBeNull();
    expect(root.querySelector("#target")).toBeNull();
  });

  it("marks movable image blocks and uses images as drag handles", () => {
    const doc = document.implementation.createHTMLDocument("preview");
    doc.body.innerHTML = `
      <p data-preview-source-index="0"><img src="/a.png" alt=""></p>
      <p data-preview-source-index="1">正文</p>
    `;
    const imageBlock = doc.querySelector("[data-preview-source-index='0']") as HTMLElement;
    const textBlock = doc.querySelector("[data-preview-source-index='1']") as HTMLElement;

    syncPreviewMovableImageBlocks(doc, {
      enabled: true,
      getNodeIndex: (node) => node.getAttribute("data-preview-source-index"),
    });

    expect(imageBlock.getAttribute("data-preview-movable-image")).toBe("1");
    expect(imageBlock.hasAttribute("draggable")).toBe(false);
    expect(imageBlock.hasAttribute("title")).toBe(false);
    expect(imageBlock.querySelector("img")?.getAttribute("data-preview-image-drag-handle")).toBe("1");
    expect(imageBlock.querySelector("img")?.getAttribute("draggable")).toBe("true");
    expect(imageBlock.querySelector("img")?.getAttribute("title")).toBe("拖动移动图片块");
    expect(textBlock.hasAttribute("data-preview-movable-image")).toBe(false);
  });

  it("clears movable attributes when disabled, invalid, nested, or title was generated", () => {
    const doc = document.implementation.createHTMLDocument("preview");
    doc.body.innerHTML = `
      <p data-preview-block-index="0" data-preview-movable-image="1" draggable="true" title="拖动移动图片块">
        <img src="/a.png" data-preview-image-drag-handle="1" draggable="true" title="拖动移动图片块">
      </p>
      <section data-preview-block-index="1" data-preview-movable-image="1" draggable="true" title="自定义标题">
        <p data-preview-block-index="2">
          <img src="/nested.png" data-preview-image-drag-handle="1" draggable="true" title="拖动移动图片块">
        </p>
      </section>
    `;
    const disabledBlock = doc.querySelector("[data-preview-block-index='0']") as HTMLElement;
    const nestedBlock = doc.querySelector("[data-preview-block-index='1']") as HTMLElement;
    const disabledImage = disabledBlock.querySelector("img") as HTMLImageElement;
    const nestedImage = nestedBlock.querySelector("img") as HTMLImageElement;

    syncPreviewMovableImageBlocks(doc, {
      enabled: false,
      getNodeIndex: (node) => node.getAttribute("data-preview-block-index"),
    });

    expect(disabledBlock.hasAttribute("data-preview-movable-image")).toBe(false);
    expect(disabledBlock.hasAttribute("draggable")).toBe(false);
    expect(disabledBlock.hasAttribute("title")).toBe(false);
    expect(disabledImage.hasAttribute("data-preview-image-drag-handle")).toBe(false);
    expect(disabledImage.hasAttribute("draggable")).toBe(false);
    expect(disabledImage.hasAttribute("title")).toBe(false);
    expect(nestedBlock.hasAttribute("data-preview-movable-image")).toBe(false);
    expect(nestedBlock.hasAttribute("draggable")).toBe(false);
    expect(nestedBlock.getAttribute("title")).toBe("自定义标题");
    expect(nestedImage.hasAttribute("data-preview-image-drag-handle")).toBe(false);
    expect(nestedImage.hasAttribute("draggable")).toBe(false);
    expect(nestedImage.hasAttribute("title")).toBe(false);

    syncPreviewMovableImageBlocks(null);
  });
});
