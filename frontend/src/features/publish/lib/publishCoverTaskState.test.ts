import { describe, expect, it } from "vitest";

import { resolvePublishCoverTaskState } from "./publishCoverTaskState";

describe("publishCoverTaskState", () => {
  it("marks completed cover tasks", () => {
    expect(resolvePublishCoverTaskState({ task: { status: "completed" } })).toEqual({
      completed: true,
      failed: false,
      failureMessage: "",
      status: "completed",
    });
  });

  it("marks failed cover tasks and keeps the task message", () => {
    expect(resolvePublishCoverTaskState({ task: { message: "生成失败", status: "failed" } })).toEqual({
      completed: false,
      failed: true,
      failureMessage: "生成失败",
      status: "failed",
    });
  });

  it("treats canceled cover tasks as failed with the default message", () => {
    expect(resolvePublishCoverTaskState({ task: { status: "canceled" } })).toEqual({
      completed: false,
      failed: true,
      failureMessage: "AI 封面生成失败",
      status: "canceled",
    });
  });

  it("keeps pending or missing statuses as non-terminal", () => {
    expect(resolvePublishCoverTaskState({ task: { status: "running" } })).toEqual({
      completed: false,
      failed: false,
      failureMessage: "",
      status: "running",
    });

    expect(resolvePublishCoverTaskState(null)).toEqual({
      completed: false,
      failed: false,
      failureMessage: "",
      status: "",
    });
  });
});
