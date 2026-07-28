import { describe, expect, it } from "vitest";

import { isNearScrollEnd, isNearScrollStart, scrollMetricsForElement } from "./previewScrollMetrics";

describe("previewScrollMetrics", () => {
  it("returns null for empty scroll element", () => {
    expect(scrollMetricsForElement(null)).toBeNull();
  });

  it("computes scroll metrics and ratio", () => {
    expect(
      scrollMetricsForElement({
        scrollTop: 50,
        clientHeight: 100,
        scrollHeight: 300,
      })
    ).toEqual({
      top: 50,
      clientHeight: 100,
      scrollHeight: 300,
      maxScrollTop: 200,
      ratio: 0.25,
    });
  });

  it("keeps ratio clamped and fallback scrollTop semantics", () => {
    expect(
      scrollMetricsForElement({
        scrollTop: -10,
        clientHeight: 100,
        scrollHeight: 300,
      })?.ratio
    ).toBe(0);

    expect(
      scrollMetricsForElement({
        scrollTop: 500,
        clientHeight: 100,
        scrollHeight: 300,
      })?.ratio
    ).toBe(1);

    expect(
      scrollMetricsForElement({
        scrollTop: "",
        clientHeight: 100,
        scrollHeight: 80,
      })
    ).toEqual({
      top: 0,
      clientHeight: 100,
      scrollHeight: 80,
      maxScrollTop: 0,
      ratio: 0,
    });
  });

  it("detects scroll start with existing threshold", () => {
    expect(isNearScrollStart(null)).toBe(false);
    expect(isNearScrollStart({ top: 12 })).toBe(true);
    expect(isNearScrollStart({ top: 13 })).toBe(false);
    expect(isNearScrollStart({ top: 20 }, 20)).toBe(true);
  });

  it("detects scroll end with existing threshold", () => {
    expect(isNearScrollEnd(null)).toBe(false);
    expect(isNearScrollEnd({ top: 76, maxScrollTop: 100 })).toBe(true);
    expect(isNearScrollEnd({ top: 75, maxScrollTop: 100 })).toBe(false);
    expect(isNearScrollEnd({ top: 80, maxScrollTop: 100 }, 20)).toBe(true);
  });
});
