import { describe, expect, it } from "vitest";

import { createImageReplacementTracker } from "./imageReplacement";
import type { StickerImage } from "../types";

describe("image replacement tracker", () => {
  it("rejects the older result even when both requests started on the same unchanged image", () => {
    const image = { id: "image-1" } as StickerImage;
    const tracker = createImageReplacementTracker();
    const first = tracker.begin(image);
    const second = tracker.begin(image);

    expect(first()).toBe(false);
    expect(second()).toBe(true);
  });

  it("does not invalidate requests for other images", () => {
    const tracker = createImageReplacementTracker();
    const firstImage = tracker.begin({ id: "image-1" } as StickerImage);
    const secondImage = tracker.begin({ id: "image-2" } as StickerImage);

    expect(firstImage()).toBe(true);
    expect(secondImage()).toBe(true);
  });
});
