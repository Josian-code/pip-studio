import { describe, expect, it } from "vitest";

import {
  buildTitleSelectOptions,
  defaultPublishRequirements,
  resolveCoverCropSourceUrl,
  resolveCoverPreviewStateLabel,
  resolveCoverPreviewUrl,
} from "./publishUiState";

describe("publishUiState", () => {
  it("deduplicates title candidates and appends the current title fallback", () => {
    expect(buildTitleSelectOptions(["  标题 A ", "标题 A", "", "标题 B"], "当前标题", "原文标题")).toEqual([
      { label: "标题 A", value: "标题 A" },
      { label: "标题 B", value: "标题 B" },
      { label: "当前标题", value: "当前标题" },
    ]);
  });

  it("uses the article title when form title is empty", () => {
    expect(buildTitleSelectOptions(["标题 A"], "", "原文标题")).toEqual([
      { label: "标题 A", value: "标题 A" },
      { label: "原文标题", value: "原文标题" },
    ]);
  });

  it("resolves cover preview url and state label with local selection first", () => {
    expect(
      resolveCoverPreviewUrl({
        localCoverPreviewUrl: "blob:cover",
        coverCleared: true,
        coverUrl: "/material/covers/a.png",
      })
    ).toBe("blob:cover");
    expect(
      resolveCoverPreviewStateLabel({
        localCoverPreviewUrl: "blob:cover",
        coverCleared: true,
        coverUrl: "/material/covers/a.png",
      })
    ).toBe("本次上传");
  });

  it("hides a persisted cover when the user has cleared it locally", () => {
    expect(resolveCoverPreviewUrl({ coverCleared: true, coverUrl: "/material/covers/a.png" })).toBe("");
    expect(resolveCoverPreviewStateLabel({ coverCleared: true, coverUrl: "/material/covers/a.png" })).toBe("已清空");
  });

  it("falls back to the persisted cover and default publish requirements", () => {
    expect(resolveCoverPreviewUrl({ coverUrl: "/material/covers/a.png" })).toBe("/material/covers/a.png");
    expect(
      resolveCoverCropSourceUrl({
        coverUrl: "/material/covers/a.png",
        coverPreviewUrl: "blob:cover",
      })
    ).toBe("/material/covers/a.png");
    expect(resolveCoverPreviewStateLabel({ coverUrl: "/material/covers/a.png" })).toBe("已保存封面");
    expect(defaultPublishRequirements()).toEqual({
      ready: true,
      blockers: [],
      message: "",
      accountName: "",
      accountId: null,
    });
  });
});
