import { beforeEach, describe, expect, it, vi } from "vitest";
const request = vi.hoisted(() => ({ get: vi.fn() }));
vi.mock("@/shared/api/request", () => ({ apiGet: request.get, apiPostJson: vi.fn() }));
import { listCreativeRecords } from "./creative-record.api";

describe("creative record directory boundaries", () => {
  beforeEach(() => vi.clearAllMocks());
  it("uses the started-generation endpoint so older servers cannot silently return saved drafts", async () => {
    await listCreativeRecords({ workspaceId: "11", kind: "work", generatedOnly: true, limit: 8 });
    expect(request.get).toHaveBeenCalledWith("/content/creation/recent", expect.objectContaining({
      query: expect.objectContaining({ workspaceId: "11", limit: 8 }),
    }));
  });
  it("preserves the saved brief directory for the existing editor", async () => {
    await listCreativeRecords({ workspaceId: "11", kind: "brief", beforeUpdatedAt: "2026-11-16T10:00:00.123456", beforeRecordId: "20" });
    expect(request.get).toHaveBeenCalledWith("/content/creation/records", expect.objectContaining({
      query: expect.objectContaining({ kind: "brief", beforeRecordId: "20", beforeUpdatedAt: "2026-11-16T10:00:00.123456" }),
    }));
  });
});
