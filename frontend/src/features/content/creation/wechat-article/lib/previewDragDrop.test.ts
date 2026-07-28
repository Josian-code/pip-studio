import { beforeEach, describe, expect, it } from "vitest";

import { previewMoveBlockNodeFromTarget } from "./previewDragDrop";

describe("previewDragDrop", () => {
  beforeEach(() => {
    document.body.innerHTML = "";
  });

  it("starts image block moving only from the image drag handle", () => {
    const block = document.createElement("figure");
    block.setAttribute("data-preview-source-index", "3");
    block.setAttribute("data-preview-movable-image", "1");
    block.innerHTML = `
      <img src="/image.png" data-preview-image-drag-handle="1" draggable="true" alt="图片说明">
      <figcaption>这是一段可以拖动选择的图注文字</figcaption>
    `;
    document.body.appendChild(block);

    expect(previewMoveBlockNodeFromTarget(block.querySelector("img"))).toBe(block);
    expect(previewMoveBlockNodeFromTarget(block.querySelector("figcaption"))).toBeNull();
    expect(previewMoveBlockNodeFromTarget(block)).toBeNull();
  });
});
