import { effectScope, ref } from "vue";
import { describe, expect, it, vi } from "vitest";
import { useAccountScenePreference } from "./useAccountScenePreference";

const api = vi.hoisted(() => ({ getAccountScenePreference: vi.fn(), saveAccountScenePreference: vi.fn() }));
vi.mock("../../api", () => api);
const snapshot = (workspaceId: string) => ({ workspaceId, accountId: "7", identityVersion: 2, version: "8", supported: true,
  defaultTheme: "custom-theme", stickerDefaultImageCount: 3, stickerDefaultRatio: "1024:1536", stickerDefaultCaptionWords: 120, stickerNotes: "历史偏好" });

describe("账号场景默认值", () => {
  it("版本重读失败后仍可重试，未保存的公众号草稿不会被默认值覆盖", async () => {
    api.getAccountScenePreference.mockResolvedValue(snapshot("1"));
    const scope = effectScope();
    try {
      const target = { workspaceId: "1", accountId: "7" };
      const runtime = scope.run(() => useAccountScenePreference(() => target))!;
      await vi.waitFor(() => expect(runtime.snapshot.value).not.toBeNull());
      runtime.form.stickerNotes = "必须保留的草稿";
      api.getAccountScenePreference.mockRejectedValueOnce(new Error("读取失败"));
      runtime.reload(true);
      await vi.waitFor(() => expect(runtime.error.value).toBe("读取失败"));
      expect(runtime.dirty.value).toBe(true);
      runtime.reload(true);
      await vi.waitFor(() => expect(runtime.loading.value).toBe(false));
      expect(runtime.form.stickerNotes).toBe("必须保留的草稿");
      expect(runtime.dirty.value).toBe(true);
    } finally { scope.stop(); vi.resetAllMocks(); }
  });
  it("画像保存引发的刷新等待当前高级偏好保存完成，保持saving并禁止重复写", async () => {
    api.getAccountScenePreference.mockResolvedValueOnce(snapshot("1"));
    let resolveSave!: (value: ReturnType<typeof snapshot>) => void;
    api.saveAccountScenePreference.mockImplementation(() => new Promise((done) => { resolveSave = done; }));
    api.getAccountScenePreference.mockResolvedValue({ ...snapshot("1"), version: "10" });
    const target = ref({ workspaceId: "1", accountId: "7" });
    const scope = effectScope();
    try {
      const runtime = scope.run(() => useAccountScenePreference(() => target.value))!;
      await vi.waitFor(() => expect(runtime.snapshot.value?.version).toBe("8"));
      runtime.form.defaultTheme = "用户选择的主题";
      runtime.form.stickerNotes = "用户说明";
      const save = runtime.save();
      runtime.reload(true);
      runtime.reload(true);
      expect(runtime.saving.value).toBe(true);
      expect(api.getAccountScenePreference).toHaveBeenCalledOnce();
      await runtime.save();
      expect(api.saveAccountScenePreference).toHaveBeenCalledOnce();
      resolveSave({ ...snapshot("1"), version: "9" });
      await save;
      await vi.waitFor(() => expect(runtime.snapshot.value?.version).toBe("10"));
      expect(runtime.form.defaultTheme).toBe("用户选择的主题");
      expect(runtime.form.stickerNotes).toBe("用户说明");
      expect(api.getAccountScenePreference).toHaveBeenCalledTimes(2);
      expect(runtime.saving.value).toBe(false);
    } finally { scope.stop(); vi.resetAllMocks(); }
  });
  it("默认值保存触发的版本刷新保留未保存排版偏好，切空间仍读取新值", async () => {
    api.getAccountScenePreference.mockImplementation((query) => Promise.resolve(snapshot(query.workspaceId)));
    const target = ref({ workspaceId: "1", accountId: "7" });
    const scope = effectScope();
    try {
      const runtime = scope.run(() => useAccountScenePreference(() => target.value))!;
      await vi.waitFor(() => expect(runtime.snapshot.value?.version).toBe("8"));
      runtime.form.defaultTheme = "未保存主题";
      runtime.form.stickerNotes = "未保存说明";
      api.getAccountScenePreference.mockImplementation((query) => Promise.resolve({ ...snapshot(query.workspaceId), version: "9" }));
      runtime.reload(true);
      await vi.waitFor(() => expect(runtime.snapshot.value?.version).toBe("9"));
      expect(runtime.form.defaultTheme).toBe("未保存主题");
      expect(runtime.form.stickerNotes).toBe("未保存说明");
      target.value = { workspaceId: "2", accountId: "7" };
      await vi.waitFor(() => expect(runtime.snapshot.value?.workspaceId).toBe("2"));
      expect(runtime.form.defaultTheme).toBe("custom-theme");
      expect(runtime.form.stickerNotes).toBe("历史偏好");
    } finally { scope.stop(); vi.resetAllMocks(); }
  });
  it("版本连续变化时合并刷新，不以中途空snapshot覆盖已有排版草稿", async () => {
    api.getAccountScenePreference.mockResolvedValueOnce(snapshot("1"));
    const target = ref({ workspaceId: "1", accountId: "7" });
    const scope = effectScope();
    try {
      const runtime = scope.run(() => useAccountScenePreference(() => target.value))!;
      await vi.waitFor(() => expect(runtime.snapshot.value?.version).toBe("8"));
      runtime.form.defaultTheme = "尚未保存的主题";
      let resolveRead!: (value: ReturnType<typeof snapshot>) => void;
      api.getAccountScenePreference.mockReturnValueOnce(new Promise((done) => { resolveRead = done; }));
      api.getAccountScenePreference.mockResolvedValue({ ...snapshot("1"), version: "10" });
      runtime.reload(true);
      runtime.reload(true);
      expect(api.getAccountScenePreference).toHaveBeenCalledTimes(2);
      resolveRead({ ...snapshot("1"), version: "9" });
      await vi.waitFor(() => expect(runtime.snapshot.value?.version).toBe("10"));
      expect(runtime.form.defaultTheme).toBe("尚未保存的主题");
      expect(api.getAccountScenePreference).toHaveBeenCalledTimes(3);
    } finally { scope.stop(); vi.resetAllMocks(); }
  });
  it("保存使用独立偏好版本，切换空间后旧响应不覆盖新空间", async () => {
    api.getAccountScenePreference.mockImplementation((query) => Promise.resolve(snapshot(query.workspaceId)));
    let resolve!: (value: ReturnType<typeof snapshot>) => void;
    api.saveAccountScenePreference.mockImplementation(() => new Promise((done) => { resolve = done; }));
    const target = ref({ workspaceId: "1", accountId: "7" });
    const scope = effectScope();
    try {
      const runtime = scope.run(() => useAccountScenePreference(() => target.value))!;
      await vi.waitFor(() => expect(runtime.snapshot.value?.version).toBe("8"));
      const saving = runtime.save();
      expect(api.saveAccountScenePreference).toHaveBeenCalledWith(expect.objectContaining({
        workspaceId: "1", expectedVersion: "8", expectedIdentityVersion: 2, defaultTheme: "custom-theme",
      }));
      runtime.reload(true);
      expect(runtime.saving.value).toBe(true);
      const oldSignal = api.getAccountScenePreference.mock.calls[0]?.[1] as AbortSignal;
      target.value = { workspaceId: "2", accountId: "7" };
      expect(oldSignal.aborted).toBe(true);
      await vi.waitFor(() => expect(runtime.snapshot.value?.workspaceId).toBe("2"));
      resolve({ ...snapshot("1"), version: "9" }); await saving;
      expect(runtime.snapshot.value?.workspaceId).toBe("2");
      expect(runtime.success.value).toBe("");
      expect(api.getAccountScenePreference).toHaveBeenCalledTimes(2);
    } finally { scope.stop(); vi.resetAllMocks(); }
  });
});
