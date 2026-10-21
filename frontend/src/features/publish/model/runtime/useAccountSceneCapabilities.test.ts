import { effectScope, ref } from "vue";
import { describe, expect, it, vi } from "vitest";
import { useAccountSceneCapabilities } from "./useAccountSceneCapabilities";

const api = vi.hoisted(() => ({ getPublishCapability: vi.fn() }));
vi.mock("../../api", () => api);

describe("账号实际场景", () => {
  it("旧空间的迟到能力不覆盖新空间，分页查询不附带成品或提交", async () => {
    let resolve!: (value: object) => void;
    api.getPublishCapability.mockImplementationOnce(() => new Promise((done) => { resolve = done; }))
      .mockResolvedValue({ workspaceId: "2", records: [], totalCount: 25 });
    const target = ref({ workspaceId: "1", accountId: "7", revision: 0, visible: true });
    const scope = effectScope();
    try {
      const runtime = scope.run(() => useAccountSceneCapabilities(() => target.value))!;
      const signal = api.getPublishCapability.mock.calls[0]?.[1] as AbortSignal;
      target.value = { ...target.value, workspaceId: "2" };
      expect(signal.aborted).toBe(true);
      await vi.waitFor(() => expect(runtime.detail.value?.workspaceId).toBe("2"));
      resolve({ workspaceId: "1", records: [], totalCount: 0 });
      await Promise.resolve();
      expect(runtime.detail.value?.workspaceId).toBe("2");
      expect(runtime.pageCount.value).toBe(2);
      runtime.page.value = 2;
      expect(api.getPublishCapability).toHaveBeenLastCalledWith({ workspaceId: "2", accountId: "7", page: 2, size: 20 }, expect.any(AbortSignal));
      target.value = { ...target.value, visible: false };
      expect(runtime.detail.value).toBeNull();
    } finally { scope.stop(); vi.resetAllMocks(); }
  });
});
