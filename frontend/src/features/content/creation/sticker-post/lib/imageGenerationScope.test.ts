import { describe, expect, it } from "vitest";

import { sameStickerImageGenerationScope, type StickerImageGenerationScope } from "./imageGenerationScope";
import type { StickerImage, StickerPlan } from "../types";

function scope(): StickerImageGenerationScope {
  const image = { id: "image-1", prompt: "prompt", ratio: "1280:1707", url: "" } as StickerImage;
  const plan = { images: [image] } as StickerPlan;
  return {
    plan, image, routeKey: "/stickers/edit/1", identity: "workspace:user",
    workspaceId: "11", accountId: "12", activeAccountId: "12",
    prompt: image.prompt || "", ratio: image.ratio || "", contentItemId: "9007199254740993",
    url: "", mediaAssetId: undefined, draftId: "draft-1",
  };
}

describe("sticker image generation scope", () => {
  it("accepts the original image and frozen input after an asynchronous step", () => {
    const frozen = scope();
    expect(sameStickerImageGenerationScope(frozen, { ...frozen })).toBe(true);
  });

  it("rejects account, prompt, ratio, work, route and draft changes before writeback", () => {
    const frozen = scope();
    for (const change of [
      { accountId: "13" }, { activeAccountId: "13" }, { workspaceId: "21" },
      { prompt: "updated" }, { ratio: "1024:1024" }, { contentItemId: "9007199254740995" },
      { routeKey: "/stickers/edit/2" }, { identity: "other:user" },
      { draftId: "draft-2" }, { url: "/replacement" }, { mediaAssetId: "99" },
      { plan: { images: [frozen.image] } as StickerPlan },
    ]) {
      expect(sameStickerImageGenerationScope(frozen, { ...frozen, ...change })).toBe(false);
    }
    frozen.plan!.images = [];
    expect(sameStickerImageGenerationScope(frozen, { ...frozen })).toBe(false);
  });
});
