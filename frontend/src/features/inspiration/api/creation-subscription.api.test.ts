import { beforeEach, describe, expect, it, vi } from "vitest";
import { getHotspotDetail } from "../hotspot/api/hotspot.api";
import { readCreationHotspot } from "./creation-subscription.api";

vi.mock("../hotspot/api/hotspot.api", () => ({
  getHotspotDetail: vi.fn(),
  getHotspots: vi.fn(),
}));

describe("readCreationHotspot", () => {
  beforeEach(() => vi.resetAllMocks());

  it("uses the server's identity and title, not a legacy route label", async () => {
    vi.mocked(getHotspotDetail).mockResolvedValue({
      item: { id: "9223372036854775807", title: "当前标题", platformName: "真实来源" },
      industries: [],
      channelOccurrences: [],
    });
    expect(await readCreationHotspot("9223372036854775807")).toEqual({
      hotspotItemId: "9223372036854775807", title: "当前标题", source: "真实来源",
    });
    expect(getHotspotDetail).toHaveBeenCalledWith({ itemId: "9223372036854775807" });
  });

  it("does not preselect a different record even if the detail endpoint returns one", async () => {
    vi.mocked(getHotspotDetail).mockResolvedValue({
      item: { id: "13", title: "其他热点" }, industries: [], channelOccurrences: [],
    });
    expect(await readCreationHotspot("12")).toBeNull();
  });
});
