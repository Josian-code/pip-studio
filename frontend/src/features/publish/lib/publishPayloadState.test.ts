import { describe, expect, it } from "vitest";

import {
  buildPublishHydrationState,
  clearPersistedPublishCoverPayload,
  restorePublishCoverPayload,
  snapshotPublishCoverPayload,
} from "./publishPayloadState";

describe("publishPayloadState", () => {
  it("hydrates payload, form, title candidates, and reset flags from publish data", () => {
    const data = {
      article: { summary: "摘要", title: "标题" },
      titleCandidates: ["标题 A", "标题 B"],
    };

    expect(buildPublishHydrationState(data)).toEqual({
      coverCleared: false,
      form: {
        summary: "摘要",
        title: "标题",
      },
      payload: data,
      titleCandidateError: "",
      titleCandidates: ["标题 A", "标题 B"],
    });
  });

  it("preserves form and title candidates when the caller asks to keep them", () => {
    const data = {
      article: { summary: "接口摘要", title: "接口标题" },
      titleCandidates: ["接口标题候选"],
    };

    expect(
      buildPublishHydrationState(
        data,
        { preserveForm: true, preserveTitleCandidates: true },
        { titleCandidates: ["旧标题"] }
      )
    ).toEqual({
      coverCleared: false,
      form: null,
      payload: data,
      titleCandidateError: "",
      titleCandidates: ["旧标题"],
    });
  });

  it("falls back to empty form values and title candidates for incomplete payloads", () => {
    expect(buildPublishHydrationState({ article: null, titleCandidates: "标题" })).toMatchObject({
      form: {
        summary: "",
        title: "",
      },
      titleCandidates: [],
    });
  });

  it("snapshots and clears persisted cover fields without changing other payload fields", () => {
    const payload = {
      article: { coverImagePath: "/covers/a.png", title: "标题" },
      coverUrl: "/material/covers/a.png",
    };

    expect(snapshotPublishCoverPayload(payload)).toEqual({
      coverImagePath: "/covers/a.png",
      coverUrl: "/material/covers/a.png",
    });

    clearPersistedPublishCoverPayload(payload);

    expect(payload).toEqual({
      article: { coverImagePath: "", title: "标题" },
      coverUrl: "",
    });
  });

  it("restores persisted cover fields from a snapshot", () => {
    const payload = {
      article: { coverImagePath: "", title: "标题" },
      coverUrl: "",
    };

    restorePublishCoverPayload(payload, {
      coverImagePath: "/covers/a.png",
      coverUrl: "/material/covers/a.png",
    });

    expect(payload).toEqual({
      article: { coverImagePath: "/covers/a.png", title: "标题" },
      coverUrl: "/material/covers/a.png",
    });
  });
});
