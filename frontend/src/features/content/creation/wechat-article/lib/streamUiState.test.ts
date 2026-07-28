import { describe, expect, it } from "vitest";

import {
  blankStreamPreviewDocument,
  emptyStreamPreviewDocument,
  statusTagColor,
  streamStepClass,
} from "./streamUiState";

describe("streamUiState", () => {
  it("keeps empty and blank preview documents equivalent", () => {
    expect(emptyStreamPreviewDocument()).toBe(blankStreamPreviewDocument());
    expect(emptyStreamPreviewDocument()).toContain('lang="zh-CN"');
    expect(emptyStreamPreviewDocument()).toContain("margin:0;background:#ffffff;");
  });

  it("marks active, done, completed, and failed stream steps", () => {
    const order = { queued: 0, generate: 1, completed: 2 };

    expect(streamStepClass(order, "generate", "generate")).toEqual({
      active: true,
      done: undefined,
      failed: undefined,
    });
    expect(streamStepClass(order, "generate", "queued")).toEqual({
      active: false,
      done: true,
      failed: undefined,
    });
    expect(streamStepClass(order, "generate", "completed", { completed: true })).toEqual({
      active: false,
      done: false,
      failed: undefined,
    });
    expect(streamStepClass(order, "completed", "completed", { failed: true })).toEqual({
      active: false,
      done: undefined,
      failed: true,
    });
  });

  it("keeps status tag colors unchanged", () => {
    expect(statusTagColor("completed")).toBe("green");
    expect(statusTagColor("running")).toBe("processing");
    expect(statusTagColor("queued")).toBe("gold");
    expect(statusTagColor("draft")).toBe("default");
    expect(statusTagColor("saved")).toBe("default");
    expect(statusTagColor("canceled")).toBe("default");
    expect(statusTagColor("failed")).toBe("red");
  });
});
