import { beforeEach, describe, expect, it } from "vitest";

import { frozenStickerPlanId } from "./stickerCreator";
import {
  loadStickerDraft,
  normalizeStickerDraftPayload,
  saveStickerDraft,
  toRawStickerDraftPayload,
  updateStickerDraft,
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

  it("keeps the original planning command key across refresh and draft updates", () => {
    const original = { idempotencyKey: "sticker-plan:request-1", workspaceId: "11", accountId: "12" };
    const id = saveStickerDraft({ title: "规划稿", images: [] }, { pendingPlan: true }, original);

    expect(loadStickerDraft(id)?.planCommandRequest).toEqual(original);
    updateStickerDraft(id, { payload: { pendingPlan: true, commandId: "81" } });
    expect(loadStickerDraft(id)?.planCommandRequest).toEqual(original);
    expect(loadStickerDraft(id)?.payload?.commandId).toBe("81");
  });

  it("retains large string asset IDs across a draft reload and rejects rounded legacy numbers", () => {
    const contentItemId = "9007199254740993";
    const id = saveStickerDraft(
      { title: "规划稿", images: [] },
      { contentItemId, publishPackageId: "9007199254740995", sourceContentItemId: "9007199254740997" }
    );
    const reloaded = loadStickerDraft(id)?.payload;

    expect(reloaded?.contentItemId).toBe(contentItemId);
    expect(reloaded?.publishPackageId).toBe("9007199254740995");
    expect(reloaded?.sourceContentItemId).toBe("9007199254740997");
    expect(frozenStickerPlanId(reloaded?.contentItemId)).toBe(contentItemId);
    expect(() => frozenStickerPlanId(Number("9007199254740993"))).toThrow("无法无损核对");
  });

  it("preserves a generated image asset ID when a draft is saved, updated and reloaded", () => {
    const firstAssetId = "9007199254740993";
    const replacementAssetId = "9007199254740995";
    const id = saveStickerDraft(
      { title: "图片组", images: [{ id: "image-1", url: "/image-1", mediaAssetId: firstAssetId }] },
      { pendingPlan: false }
    );

    expect(loadStickerDraft(id)?.plan?.images[0]?.mediaAssetId).toBe(firstAssetId);
    updateStickerDraft(id, {
      plan: { title: "图片组", images: [{ id: "image-1", url: "/replacement", mediaAssetId: replacementAssetId }] },
    });
    expect(loadStickerDraft(id)?.plan?.images[0]).toMatchObject({
      url: "/replacement",
      mediaAssetId: replacementAssetId,
    });
  });

  it("does not invent a retry key for an old draft that never stored one", () => {
    const id = saveStickerDraft({ title: "旧规划稿", images: [] }, { pendingPlan: true });
    expect(loadStickerDraft(id)?.planCommandRequest).toBeUndefined();
  });

  it("retains each image request key and command across a draft reload", () => {
    const request = {
      idempotencyKey: "sticker-image:request-1",
      workspaceId: "11",
      accountId: "12",
      input: { contentItemId: 81, promptHash: "abc123", ratio: "1280:1707" },
    };
    const id = saveStickerDraft(
      { title: "图片组", ratio: "1024:1024", images: [{ id: "image-1", prompt: "short prompt", ratio: "1280:1707", imageCommandRequest: request }] },
      { pendingPlan: false, contentItemId: 81 }
    );
    expect(loadStickerDraft(id)?.plan?.images[0]?.imageCommandRequest).toEqual(request);
    expect(loadStickerDraft(id)?.plan?.images[0]).toMatchObject({ prompt: "short prompt", ratio: "1280:1707" });
    updateStickerDraft(id, {
      plan: { title: "图片组", images: [{ id: "image-1", prompt: "生成图片", imageCommandRequest: { ...request, commandId: 900 } }] },
    });
    expect(loadStickerDraft(id)?.plan?.images[0]?.imageCommandRequest?.commandId).toBe(900);
  });
});
