import { describe, expect, it, vi } from "vitest";

import { forwardWheelAtScrollableBoundary } from "./scrollBoundary";

describe("scrollBoundary", () => {
  it("ignores missing, prevented, horizontal, and zero-delta events", () => {
    expect(forwardWheelAtScrollableBoundary(null, { scrollHeight: 100, clientHeight: 50 })).toBe(false);
    expect(
      forwardWheelAtScrollableBoundary({ defaultPrevented: true, deltaY: 12 }, { scrollHeight: 100, clientHeight: 50 })
    ).toBe(false);
    expect(forwardWheelAtScrollableBoundary({ deltaY: 0 }, { scrollHeight: 100, clientHeight: 50 })).toBe(false);
    expect(forwardWheelAtScrollableBoundary({ deltaY: 5, deltaX: 6 }, { scrollHeight: 100, clientHeight: 50 })).toBe(
      false
    );
  });

  it("does not forward while scrolling inside the element", () => {
    const preventDefault = vi.fn();
    const scrollBy = vi.fn();

    expect(
      forwardWheelAtScrollableBoundary(
        { deltaY: 10, preventDefault },
        { scrollHeight: 200, clientHeight: 100, scrollTop: 40 },
        { scrollTarget: { scrollBy } }
      )
    ).toBe(false);
    expect(preventDefault).not.toHaveBeenCalled();
    expect(scrollBy).not.toHaveBeenCalled();
  });

  it("forwards upward and downward wheel movement at scroll boundaries", () => {
    const preventDefault = vi.fn();
    const scrollBy = vi.fn();

    expect(
      forwardWheelAtScrollableBoundary(
        { deltaY: -20, preventDefault },
        { scrollHeight: 200, clientHeight: 100, scrollTop: 1 },
        { scrollTarget: { scrollBy } }
      )
    ).toBe(true);
    expect(
      forwardWheelAtScrollableBoundary(
        { deltaY: 30, preventDefault },
        { scrollHeight: 200, clientHeight: 100, scrollTop: 99 },
        { scrollTarget: { scrollBy } }
      )
    ).toBe(true);
    expect(preventDefault).toHaveBeenCalledTimes(2);
    expect(scrollBy).toHaveBeenNthCalledWith(1, { top: -20, left: 0, behavior: "auto" });
    expect(scrollBy).toHaveBeenNthCalledWith(2, { top: 30, left: 0, behavior: "auto" });
  });

  it("forwards from elements without meaningful internal scroll", () => {
    const preventDefault = vi.fn();
    const scrollBy = vi.fn();

    expect(
      forwardWheelAtScrollableBoundary(
        { deltaY: 10, preventDefault },
        { scrollHeight: 100, clientHeight: 100, scrollTop: 50 },
        { scrollTarget: { scrollBy } }
      )
    ).toBe(true);
    expect(scrollBy).toHaveBeenCalledWith({ top: 10, left: 0, behavior: "auto" });
  });
});
