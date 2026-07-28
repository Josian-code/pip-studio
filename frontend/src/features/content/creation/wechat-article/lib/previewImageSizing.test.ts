import { describe, expect, it } from "vitest";

import {
  clampPreviewImageWidthPercent,
  positionPreviewImageResizeControls,
  previewImageWidthPercentFromElement,
} from "./previewImageSizing";

function setRect(element: Element, rect: Partial<DOMRect>): void {
  Object.defineProperty(element, "getBoundingClientRect", {
    configurable: true,
    value: () => ({
      bottom: 0,
      height: 0,
      left: 0,
      right: 0,
      top: 0,
      width: 0,
      x: 0,
      y: 0,
      toJSON: () => ({}),
      ...rect,
    }),
  });
}

function setOffset(element: Element, size: { width?: number; height?: number }): void {
  Object.defineProperty(element, "offsetWidth", {
    configurable: true,
    value: size.width,
  });
  Object.defineProperty(element, "offsetHeight", {
    configurable: true,
    value: size.height,
  });
}

describe("previewImageSizing", () => {
  it("clamps image width percent with existing rounding semantics", () => {
    expect(clampPreviewImageWidthPercent("bad")).toBe(100);
    expect(clampPreviewImageWidthPercent(18)).toBe(20);
    expect(clampPreviewImageWidthPercent(42)).toBe(40);
    expect(clampPreviewImageWidthPercent(48)).toBe(50);
    expect(clampPreviewImageWidthPercent(120)).toBe(100);
  });

  it("reads width percent from inline style first", () => {
    const image = document.createElement("img");
    image.style.width = "42%";

    expect(previewImageWidthPercentFromElement(image)).toBe(40);
  });

  it("reads pixel width from inline style or width attribute against the container", () => {
    const block = document.createElement("p");
    const image = document.createElement("img");
    image.style.width = "120px";
    setRect(block, { width: 300 });

    expect(previewImageWidthPercentFromElement(image, block)).toBe(40);

    image.style.width = "";
    image.setAttribute("width", "150");
    expect(previewImageWidthPercentFromElement(image, block)).toBe(50);
  });

  it("falls back to measured image and parent widths", () => {
    const block = document.createElement("p");
    const image = document.createElement("img");
    block.appendChild(image);
    setRect(block, { width: 300 });
    setRect(image, { width: 75 });

    expect(previewImageWidthPercentFromElement(image)).toBe(25);
    expect(previewImageWidthPercentFromElement(null)).toBe(100);
  });

  it("positions resize controls below the block when viewport space allows it", () => {
    Object.defineProperty(window, "innerWidth", { configurable: true, value: 500 });
    Object.defineProperty(window, "innerHeight", { configurable: true, value: 320 });
    const panel = document.createElement("div");
    const block = document.createElement("p");
    setOffset(panel, { width: 100, height: 40 });
    setRect(block, { bottom: 240, left: 100, top: 160, width: 200 });

    positionPreviewImageResizeControls(panel, block);

    expect(panel.style.left).toBe("150px");
    expect(panel.style.top).toBe("250px");
  });

  it("flips resize controls above the block near the viewport bottom", () => {
    Object.defineProperty(window, "innerWidth", { configurable: true, value: 500 });
    Object.defineProperty(window, "innerHeight", { configurable: true, value: 300 });
    const panel = document.createElement("div");
    const block = document.createElement("p");
    setOffset(panel, { width: 100, height: 44 });
    setRect(block, { bottom: 285, left: 100, top: 240, width: 200 });

    positionPreviewImageResizeControls(panel, block);

    expect(panel.style.left).toBe("150px");
    expect(panel.style.top).toBe("186px");
  });
});
