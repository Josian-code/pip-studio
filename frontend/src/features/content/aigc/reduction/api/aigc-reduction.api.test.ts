import { describe, expect, it } from "vitest";

import { normalizeDraftsPayload } from "./aigc-reduction.api";

describe("aigc-reduction.api", () => {
  it("normalizes mixed protocol reducible draft fields at the drafts adapter boundary", () => {
    const payload = normalizeDraftsPayload({
      ok: true,
      draft_quota: {
        used: 2,
      },
      drafts: [
        {
          id: 9,
          composite_score: 18,
          quality_humanizer_labels: ["列表腔"],
          quality_humanizer_summary: "建议补真实判断",
          quality_label: "偏 AI",
          source_type_label: "手动草稿",
          status_label: "草稿",
          updated_at: "2026-01-02 03:04:05",
        },
      ],
    });

    expect(payload.draftQuota).toEqual({ used: 2 });
    expect(payload.drafts?.[0]).toMatchObject({
      compositeScore: 18,
      qualityHumanizerLabels: ["列表腔"],
      qualityHumanizerSummary: "建议补真实判断",
      qualityLabel: "偏 AI",
      sourceTypeLabel: "手动草稿",
      statusLabel: "草稿",
      updatedAt: "2026-01-02 03:04:05",
    });
  });
});
