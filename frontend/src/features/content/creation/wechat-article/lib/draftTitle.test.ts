import { describe, expect, it, vi } from "vitest";

import { blankDraftTitle, compactTimestamp, normalizeManualDraftTitle } from "./draftTitle";

describe("draftTitle", () => {
  it("formats timestamps into compact minute precision", () => {
    expect(compactTimestamp(new Date(2026, 5, 6, 9, 8))).toBe("202606060908");
    expect(compactTimestamp("2026-06-06T09:08:00")).toBe("202606060908");
  });

  it("builds blank draft titles from the compact timestamp", () => {
    expect(blankDraftTitle(new Date(2026, 5, 6, 9, 8))).toBe("全新创作-202606060908");
  });

  it("keeps meaningful manual article titles", () => {
    expect(normalizeManualDraftTitle({ title: "  手动标题  " })).toBe("手动标题");
  });

  it("falls back to createdAt, updatedAt, then current time for unnamed manual drafts", () => {
    expect(normalizeManualDraftTitle({ createdAt: "2026-06-06T09:08:00", title: "未命名文章" })).toBe(
      "全新创作-202606060908"
    );
    expect(normalizeManualDraftTitle({ title: "", updatedAt: "2026-06-07T10:09:00" })).toBe("全新创作-202606071009");

    vi.useFakeTimers();
    vi.setSystemTime(new Date(2026, 5, 8, 11, 10));
    expect(normalizeManualDraftTitle({ title: "" })).toBe("全新创作-202606081110");
    vi.useRealTimers();
  });
});
