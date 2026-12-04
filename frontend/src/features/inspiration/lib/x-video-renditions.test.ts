import { describe, expect, it } from "vitest";

import type { InspirationMedia } from "../api";
import { distinctVideoAssets, videoRenditionGroupKey, xVideoRenditionLabel, xVideoRenditions } from "./x-video-renditions";

describe("X video renditions", () => {
  it("keeps the highest source resolution first and exposes every available size", () => {
    const videos = [rendition("480", 640, 480), rendition("1080", 1920, 1080), rendition("720", 1280, 720)];

    expect(xVideoRenditions(videos[0]!, videos).map(({ size }) => size)).toEqual([1080, 720, 480]);
    expect(xVideoRenditionLabel(videos[1]!)).toBe("1080p");
  });

  it("does not merge separate X videos or throw on malformed source URLs", () => {
    const first = rendition("first", 1920, 1080, 123);
    const second = rendition("second", 1280, 720, 456);

    expect(distinctVideoAssets([first, second])).toEqual([first, second]);
    expect(videoRenditionGroupKey(first)).not.toBe(videoRenditionGroupKey(second));
    expect(() => xVideoRenditions({ ...first, sourceUrl: "not a url" }, [])).not.toThrow();
  });
});

function rendition(key: string, width: number, height: number, videoId = 123): InspirationMedia {
  return {
    mediaKey: key,
    playbackAvailable: true,
    playbackMode: "direct",
    sourceUrl: `https://video.twimg.com/ext_tw_video/${videoId}/pu/vid/${width}x${height}/${key}.mp4?tag=14`,
    type: "video",
    width,
    height,
  };
}
