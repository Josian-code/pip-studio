import { describe, expect, it } from "vitest";

import { parseApiUtcDateTime } from "./dateTime";

describe("parseApiUtcDateTime", () => {
  it("treats legacy timezone-less API timestamps as UTC", () => {
    expect(parseApiUtcDateTime("2026-07-15T12:39:26")?.toISOString())
      .toBe("2026-07-15T12:39:26.000Z");
  });

  it("preserves timestamps that already carry an offset", () => {
    expect(parseApiUtcDateTime("2026-07-15T20:39:26+08:00")?.toISOString())
      .toBe("2026-07-15T12:39:26.000Z");
  });
});
