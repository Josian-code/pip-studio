import { describe, expect, it } from "vitest";

import { normalizeStickerPostContextPayload } from "./sticker-post.api";

describe("sticker-post api", () => {
  it("normalizes context response fields to lower camel case", () => {
    const payload = normalizeStickerPostContextPayload({
      account: {
        id: 7,
        name: "公众号",
      },
      hotspotChannels: [{ key: "wechat", label: "微信" }],
      hotspotPagination: {
        hasMore: true,
        limit: 20,
        nextOffset: 40,
        offset: 20,
        total: 80,
      },
      hotspots: [{ id: "hotspot-1", title: "热点" }],
      prefillHotspotId: "hotspot-1",
      stickerDefaults: {
        captionWords: 88,
        imageCount: 4,
        imageHeight: 1707,
        imageWidth: 1280,
        notes: "默认说明",
        ratio: "1280:1707",
        sizeLabel: "竖版",
      },
    });

    expect(payload).toMatchObject({
      account: {
        id: 7,
        name: "公众号",
      },
      hotspotChannels: [{ key: "wechat", label: "微信" }],
      hotspotPagination: {
        hasMore: true,
        limit: 20,
        nextOffset: 40,
        offset: 20,
        total: 80,
      },
      hotspots: [{ id: "hotspot-1", title: "热点" }],
      prefillHotspotId: "hotspot-1",
      stickerDefaults: {
        captionWords: 88,
        imageCount: 4,
        imageHeight: 1707,
        imageWidth: 1280,
        notes: "默认说明",
        ratio: "1280:1707",
        sizeLabel: "竖版",
      },
    });
    expect(payload).not.toHaveProperty("hotspot_pagination");
    expect(payload).not.toHaveProperty("sticker_defaults");
  });

  it("falls back to empty pagination when context has no pagination", () => {
    expect(
      normalizeStickerPostContextPayload({
        hotspots: [{ id: "hotspot-1", title: "热点" }],
      }).hotspotPagination
    ).toEqual({
      hasMore: false,
      limit: 0,
      nextOffset: 0,
      offset: 0,
      total: 1,
    });
  });
});
