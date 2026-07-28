import { describe, expect, it } from "vitest";

import { buildStickerPlanPayload, buildStickerSourceReference } from "./stickerCreator";
import type { StickerCreatorForm, StickerSizeSelection } from "../types";

function form(overrides: Partial<StickerCreatorForm> = {}): StickerCreatorForm {
  return {
    captionWords: 120,
    hotspotId: "hotspot-1",
    imageCount: 3,
    imageHeight: 1024,
    imagePoints: "",
    imageRatioPreset: "1:1",
    imageTitle: "",
    imageWidth: 1024,
    keyPoints: "",
    linkSummary: "",
    linkTitle: "",
    sourceType: "hotspot",
    sourceUrl: "",
    uploadText: "",
    uploadTitle: "",
    ...overrides,
  };
}

const size: StickerSizeSelection = {
  height: 1024,
  label: "1:1",
  ratio: "1:1",
  width: 1024,
};

describe("stickerCreator", () => {
  it("normalizes content source references to lower camel case", () => {
    expect(
      buildStickerSourceReference({
        sourceContentItemId: "100",
      })
    ).toEqual({
      sourceContentItemId: "100",
    });
  });

  it("does not treat sticker contentItemId as the source content item", () => {
    expect(
      buildStickerSourceReference({
        contentItemId: "sticker-content-item",
      })
    ).toEqual({});
  });

  it("includes source content reference in sticker plan payload", () => {
    expect(
      buildStickerPlanPayload({
        form: form(),
        selectedHotspot: {
          displayTitle: "Topic",
          summary: "Summary",
          tags: ["tag"],
        },
        selectedStickerSize: size,
        sourceReference: {
          sourceContentItemId: "100",
        },
      })
    ).toMatchObject({
      hotspotTitle: "Topic",
      sourceContentItemId: "100",
      sourceType: "hotspot",
    });
  });
});
