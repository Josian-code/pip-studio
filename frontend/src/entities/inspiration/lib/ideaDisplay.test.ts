import { describe, expect, it } from "vitest";

import { ideaKind, ideaTime } from "./ideaDisplay";

describe("ideaDisplay", () => {
  it("uses backend content type before guessing from title or url", () => {
    expect(
      ideaKind({
        contentType: "video",
        title: "Creator workflow analysis",
        url: "https://example.com/articles/creator-workflow",
      })
    ).toBe("video");
    expect(
      ideaKind({
        contentType: "image",
        title: "Visual prompt gallery",
        url: "https://example.com/articles/visual-prompt-gallery",
      })
    ).toBe("image");
    expect(
      ideaKind({
        contentType: "audio",
        title: "Creator economy briefing",
        url: "https://example.com/articles/creator-economy",
      })
    ).toBe("audio");
  });

  it("shows exact published time before relative collection labels", () => {
    expect(
      ideaTime({
        publishedAt: "2026-07-07T06:51:00Z",
        timeLabel: "8 小时前",
      })
    ).toMatch(/^2026-07-07 \d{2}:51$/);
  });
});
