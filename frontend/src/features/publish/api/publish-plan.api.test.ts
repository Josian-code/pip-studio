import { beforeEach, describe, expect, it, vi } from "vitest";
import { apiGet, apiGetBlob, apiPostJson } from "@/shared/api/request";
import { acknowledgePublishHandoff, downloadPublishHandoffArtifact, getPublishHandoffArtifact } from "./publish-plan.api";

vi.mock("@/shared/api/request", () => ({ apiGet: vi.fn(), apiGetBlob: vi.fn(), apiPostJson: vi.fn() }));

describe("handoff API original identity", () => {
  const query = { workspaceId: "9223372036854775807", planId: "11", planTargetId: "12", attemptId: "13" };
  beforeEach(() => vi.resetAllMocks());

  it("reads the original identity and passes cancellation without creating an operation", async () => {
    const signal = new AbortController().signal;
    await getPublishHandoffArtifact(query, signal);
    expect(apiGet).toHaveBeenCalledWith("/publish/plan/handoff/detail", { query, signal });
    expect(apiPostJson).not.toHaveBeenCalled();
  });

  it("downloads a Blob with the exact original locator, without JSON parsing", async () => {
    const blob = new Blob(['{"id":9223372036854775807}'], { type: "application/json" });
    vi.mocked(apiGetBlob).mockResolvedValue(blob);
    const signal = new AbortController().signal;
    expect(await downloadPublishHandoffArtifact(query, signal)).toBe(blob);
    expect(apiGetBlob).toHaveBeenCalledWith("/publish/plan/handoff/download", { query, signal });
  });

  it("reports only the original attempt and propagates a lost response for read-only recovery", async () => {
    vi.mocked(apiPostJson).mockRejectedValue(new Error("response lost"));
    await expect(acknowledgePublishHandoff(query)).rejects.toThrow("response lost");
    expect(apiPostJson).toHaveBeenCalledExactlyOnceWith("/publish/plan/handoff/acknowledge", query);
    expect(apiGet).not.toHaveBeenCalled();
  });
});
