import { beforeEach, describe, expect, it } from "vitest";

import {
  loadStickerDraft,
  normalizeStickerDraftPayload,
  saveStickerDraft,
  toRawStickerDraftPayload,
} from "./draftStorage";

describe("sticker draft storage", () => {
  beforeEach(() => {
    localStorage.clear();
  });

  it("normalizes raw draft payload fields to lower camel case", () => {
    const payload = normalizeStickerDraftPayload({
      auto_generate_images: true,
      caption_words: 120,
      hotspot_id: "hotspot-1",
      image_count: 3,
      pending_plan: true,
      source_type: "hotspot",
    });

    expect(payload).toMatchObject({
      autoGenerateImages: true,
      captionWords: 120,
      hotspotId: "hotspot-1",
      imageCount: 3,
      pendingPlan: true,
      sourceType: "hotspot",
    });
    expect(payload).not.toHaveProperty("auto_generate_images");
    expect(payload).not.toHaveProperty("caption_words");
    expect(payload).not.toHaveProperty("source_type");
  });

  it("converts editor draft payload back to backend plan protocol", () => {
    const payload = toRawStickerDraftPayload({
      autoGenerateImages: true,
      captionWords: 120,
      hotspotId: "hotspot-1",
      imageCount: 3,
      pendingPlan: true,
      sourceType: "hotspot",
    });

    expect(payload).toMatchObject({
      auto_generate_images: true,
      caption_words: 120,
      hotspot_id: "hotspot-1",
      image_count: 3,
      pending_plan: true,
      source_type: "hotspot",
    });
  });

  it("stores and loads drafts with normalized plan and payload fields", () => {
    const draftId = saveStickerDraft(
      {
        source_type: "title",
        title: "贴图标题",
        title_candidates: ["贴图标题"],
        images: [],
      },
      {
        caption_words: 120,
        image_count: 3,
        pending_plan: true,
        ratio: "1024:1024",
        source_type: "title",
      }
    );

    const draft = loadStickerDraft(draftId);

    expect(draft?.payload).toMatchObject({
      captionWords: 120,
      imageCount: 3,
      pendingPlan: true,
      ratio: "1024:1024",
      sourceType: "title",
    });
    expect(draft?.payload).not.toHaveProperty("source_type");
    expect(draft?.plan?.sourceType).toBe("title");
    expect(draft?.plan?.titleCandidates?.[0]).toBe("贴图标题");
    expect(draft?.plan).not.toHaveProperty("source_type");
  });
});
