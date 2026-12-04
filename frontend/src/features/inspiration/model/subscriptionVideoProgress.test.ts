import { afterEach, describe, expect, it, vi } from "vitest";

import type { InspirationMedia } from "../api";
import { pruneSubscriptionVideoProgress, readSubscriptionVideoProgress, rememberSubscriptionVideoProgress,
  subscriptionVideoProgressKey } from "./subscriptionVideoProgress";

const video: InspirationMedia = { type: "video", mediaKey: "hd", playbackAvailable: true, playbackMode: "direct",
  sourceUrl: "https://video.twimg.com/ext_tw_video/123/pu/vid/1920x1080/high.mp4" };
const key = subscriptionVideoProgressKey(1, 2, 3, video);

afterEach(() => { localStorage.clear(); vi.useRealTimers(); });

describe("subscription video progress", () => {
  it("keeps the same position after reload, across encodings, isolated by account, workspace and item", async () => {
    const low = { ...video, mediaKey: "sd", sourceUrl: video.sourceUrl!.replace("1920x1080", "640x480") };
    rememberSubscriptionVideoProgress(key, 23.5, "sd", {
      wasPlaying: true, muted: true,
    });
    vi.resetModules();
    const reloaded = await import("./subscriptionVideoProgress");
    expect(reloaded.readSubscriptionVideoProgress(subscriptionVideoProgressKey(1, 2, 3, low)))
      .toMatchObject({ currentTime: 23.5, mediaKey: "sd", wasPlaying: true, muted: true,
      });
    for (const other of [[1, 4, 3], [4, 2, 3], [1, 2, 4]] as const) {
      expect(readSubscriptionVideoProgress(subscriptionVideoProgressKey(other[0], other[1], other[2], video))).toBeUndefined();
    }
    expect(readSubscriptionVideoProgress(key)?.currentTime).toBe(23.5);
  });

  it("removes expired entries even without reopening that video", () => {
    vi.useFakeTimers();
    rememberSubscriptionVideoProgress(key, 23.5, "hd");
    vi.advanceTimersByTime(7 * 86400_000);
    pruneSubscriptionVideoProgress();
    expect(localStorage.getItem(key)).toBeNull();
  });
});
