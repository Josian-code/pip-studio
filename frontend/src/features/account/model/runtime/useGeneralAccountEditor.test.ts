// @vitest-environment jsdom
import { effectScope, nextTick, ref } from "vue";
import type { Ref } from "vue";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { useGeneralAccountEditor } from "./useGeneralAccountEditor";

const api = vi.hoisted(() => ({ identity: vi.fn(), profile: vi.fn(), saveProfile: vi.fn(), saveDefaults: vi.fn(), saveRecord: vi.fn(), upload: vi.fn() }));
vi.mock("../../api", () => ({
  getPlatformAccountIdentity: api.identity,
  getAccountProfileSnapshot: api.profile,
  saveAccountProfile: api.saveProfile,
  saveAccountContentDefaults: api.saveDefaults,
  savePlatformAccountRecord: api.saveRecord,
  uploadPlatformAccountAvatar: api.upload,
}));

function identity(workspaceId = "1") {
  return { id: "7", workspaceId, platformKey: "custom_platform", name: "运营名称", avatarUrl: "https://example.com/avatar.png", externalAccountId: "account-7",
    authorName: "作者", version: "3", identityVersion: 2, authVersion: 1, authStatus: "unconfigured", credentialConfigured: false };
}
function snapshot(workspaceId = "1") {
  return { workspaceId, accountId: "7", identityVersion: 2, profileVersion: 4, schemaVersion: 1, source: "userConfirmed",
    profile: { positioning: "服务专业开发者", domain: "自定义领域", topics: ["教程", "观点"], audience: "自定义受众",
      languageTag: "zh-CN", writingPersona: "自定义角色", writingStyle: "案例讲解", visualStyle: "简洁",
      constraints: { tone: "平静", notes: "引用保留来源", avoidTerms: ["第一条", "第二条"], mustPreserve: ["品牌名", "适用前提"] } } };
}
function deferred<T>() {
  let resolve!: (value: T) => void;
  const promise = new Promise<T>((done) => { resolve = done; });
  return { promise, resolve };
}

describe("通用账号画像编辑", () => {
  let scope: ReturnType<typeof effectScope>;
  let target: Ref<{ workspaceId: string; platformKey: string; accountId: string }>;
  let runtime: ReturnType<typeof useGeneralAccountEditor>;

  beforeEach(async () => {
    vi.clearAllMocks();
    vi.stubGlobal("URL", class extends URL {
      static createObjectURL = vi.fn(() => "blob:avatar-preview");
      static revokeObjectURL = vi.fn();
    });
    api.upload.mockResolvedValue("https://example.com/uploaded.png");
    api.identity.mockImplementation((query) => Promise.resolve(identity(query.workspaceId)));
    api.profile.mockImplementation((query) => Promise.resolve(snapshot(query.workspaceId)));
    api.saveProfile.mockImplementation((payload) => Promise.resolve({ ...snapshot(payload.workspaceId),
      schemaVersion: 2, profileVersion: 5, profile: payload.profile }));
    api.saveDefaults.mockImplementation((payload) => Promise.resolve({ ...snapshot(payload.workspaceId),
      schemaVersion: 3, profileVersion: 6, profile: { ...snapshot(payload.workspaceId).profile, contentDefaults: payload.contentDefaults } }));
    api.saveRecord.mockImplementation((payload) => Promise.resolve({ ...identity(payload.workspaceId), ...payload, id: "7", version: "4" }));
    target = ref({ workspaceId: "1", platformKey: "custom_platform", accountId: "7" });
    scope = effectScope();
    runtime = scope.run(() => useGeneralAccountEditor(() => target.value, vi.fn()))!;
    await vi.waitFor(() => expect(runtime.snapshot.value?.profileVersion).toBe(4));
  });
  afterEach(() => { scope.stop(); vi.unstubAllGlobals(); });

  it("读取并独立保存账号头像，保留画像和默认值草稿", async () => {
    expect(runtime.form.avatarUrl).toBe("https://example.com/avatar.png");
    runtime.form.avatarUrl = "  https://example.com/new-avatar.png  ";
    runtime.profile.positioning = "未保存画像";
    runtime.contentDefaults.value = { image: { imageCount: 3 } };
    await runtime.saveRecord();
    expect(api.saveRecord).toHaveBeenCalledWith(expect.objectContaining({
      workspaceId: "1", accountId: "7", expectedVersion: "3", avatarUrl: "https://example.com/new-avatar.png",
    }));
    expect(runtime.identity.value?.avatarUrl).toBe("https://example.com/new-avatar.png");
    expect(runtime.profile.positioning).toBe("未保存画像");
    expect(runtime.contentDefaults.value.image?.imageCount).toBe(3);
    expect(api.saveProfile).not.toHaveBeenCalled();
    expect(api.saveDefaults).not.toHaveBeenCalled();
  });

  it("选图只生成预览，保存失败后重试沿用已上传地址", async () => {
    const file = new File(["avatar"], "avatar.png", { type: "image/png" });
    runtime.setAvatarFile(file);
    expect(runtime.dirty.value.record).toBe(true);
    expect(runtime.avatarPreviewUrl.value).toBe("blob:avatar-preview");
    expect(api.upload).not.toHaveBeenCalled();
    api.saveRecord.mockRejectedValueOnce(Object.assign(new Error("保存失败"), { status: 400 }));
    expect(await runtime.saveRecord()).toBe(false);
    expect(api.upload).toHaveBeenCalledWith({ workspaceId: "1", accountId: "7" }, file);
    expect(runtime.form.avatarUrl).toBe("https://example.com/uploaded.png");
    expect(runtime.avatarFile.value).toBeNull();
    expect(URL.revokeObjectURL).toHaveBeenCalledWith("blob:avatar-preview");
    expect(await runtime.saveRecord()).toBe(true);
    expect(api.upload).toHaveBeenCalledOnce();
    expect(api.saveRecord).toHaveBeenLastCalledWith(expect.objectContaining({ avatarUrl: "https://example.com/uploaded.png" }));
    expect(runtime.dirty.value.record).toBe(false);
  });

  it("新增头像上传失败后保留图片，重试不会重复创建账号", async () => {
    const createScope = effectScope();
    try {
      const created = vi.fn();
      const editor = createScope.run(() => useGeneralAccountEditor(() => ({ workspaceId: "1", platformKey: "custom_platform" }), created))!;
      editor.form.name = "新账号";
      editor.setAvatarFile(new File(["avatar"], "avatar.png", { type: "image/png" }));
      api.upload.mockRejectedValueOnce(new Error("头像上传失败"));
      expect(await editor.saveCreation()).toBe(false);
      expect(editor.identity.value?.id).toBe("7");
      expect(editor.avatarFile.value).not.toBeNull();
      expect(editor.notices.record.error).toContain("头像上传失败");
      expect(await editor.saveCreation()).toBe(true);
      expect(api.saveRecord).toHaveBeenCalledTimes(2);
      expect(api.saveRecord.mock.calls[0]?.[0]).not.toHaveProperty("accountId");
      expect(api.saveRecord.mock.calls[1]?.[0]).toMatchObject({ accountId: "7", expectedVersion: "4", avatarUrl: "https://example.com/uploaded.png" });
      expect(created).not.toHaveBeenCalled();
    } finally { createScope.stop(); }
  });

  it("头像上传的迟到结果不能写入新空间", async () => {
    const upload = deferred<string>();
    api.upload.mockReturnValueOnce(upload.promise);
    runtime.setAvatarFile(new File(["avatar"], "avatar.png", { type: "image/png" }));
    const saved = runtime.saveRecord();
    target.value = { ...target.value, workspaceId: "2" };
    await vi.waitFor(() => expect(runtime.snapshot.value?.workspaceId).toBe("2"));
    upload.resolve("https://example.com/old-workspace.png");
    expect(await saved).toBe(false);
    expect(api.saveRecord).not.toHaveBeenCalled();
    expect(runtime.form.avatarUrl).toBe("https://example.com/avatar.png");
    expect(runtime.avatarFile.value).toBeNull();
  });

  it("放弃资料和离开编辑释放本地头像预览", () => {
    const file = new File(["avatar"], "avatar.png", { type: "image/png" });
    runtime.setAvatarFile(file);
    runtime.discard("record");
    expect(runtime.avatarFile.value).toBeNull();
    expect(runtime.hasDirty.value).toBe(false);
    runtime.setAvatarFile(file);
    scope.stop();
    expect(URL.revokeObjectURL).toHaveBeenCalledTimes(2);
    expect(api.upload).not.toHaveBeenCalled();
  });

  it("明确清空头像时提交空字符串", async () => {
    runtime.form.avatarUrl = "";
    await runtime.saveRecord();
    expect(api.saveRecord.mock.calls[0]?.[0].avatarUrl).toBe("");
  });
  it("仅账号名称必填建档，不提交不合法的空目标类别", async () => {
    const created = vi.fn();
    const newScope = effectScope();
    try {
      const editor = newScope.run(() => useGeneralAccountEditor(() => ({ workspaceId: "1", platformKey: "douyin" }), created))!;
      editor.form.name = "新账号";
      expect(await editor.saveRecord()).toBe(true);
      expect(api.saveRecord).toHaveBeenCalledWith(expect.objectContaining({ workspaceId: "1", platformKey: "douyin", name: "新账号", accountType: null }));
      expect(api.saveRecord.mock.calls[0]?.[0]).not.toHaveProperty("expectedVersion");
      expect(created).toHaveBeenCalledWith("7");
    } finally { newScope.stop(); }
  });

  it("单页新增保存资料后画像失败，重试仍使用原账号并保留默认值", async () => {
    const created = vi.fn();
    const createScope = effectScope();
    try {
      const editor = createScope.run(() => useGeneralAccountEditor(() => ({ workspaceId: "1", platformKey: "custom_platform" }), created))!;
      editor.form.name = "新账号";
      editor.profile.domain = "科技";
      editor.contentDefaults.value = { image: { imageCount: 3 } };
      api.saveProfile.mockRejectedValueOnce(new Error("temporary failure"));
      expect(await editor.saveCreation()).toBe(false);
      expect(editor.identity.value?.id).toBe("7");
      expect(editor.contentDefaults.value.image?.imageCount).toBe(3);
      expect(await editor.saveCreation()).toBe(true);
      expect(api.saveRecord).toHaveBeenCalledOnce();
      expect(api.saveProfile).toHaveBeenLastCalledWith(expect.objectContaining({ accountId: "7" }));
      expect(api.saveDefaults).toHaveBeenCalledOnce();
      expect(created).not.toHaveBeenCalled();
    } finally { createScope.stop(); }
  });
  it("新增响应结果不明时阻止重复创建，提示回列表核对", async () => {
    const createScope = effectScope();
    try {
      const editor = createScope.run(() => useGeneralAccountEditor(() => ({ workspaceId: "1", platformKey: "custom_platform" }), vi.fn()))!;
      editor.form.name = "新账号";
      api.saveRecord.mockRejectedValueOnce(new Error("timeout"));
      expect(await editor.saveCreation()).toBe(false);
      expect(editor.creationUncertain.value).toBe(true);
      expect(await editor.saveCreation()).toBe(false);
      expect(api.saveRecord).toHaveBeenCalledOnce();
      expect(editor.notices.record.error).toContain("返回账号列表");
    } finally { createScope.stop(); }
  });

  it("保存自定义画像及全部规则，并以当前格式提交媒体模块", async () => {
    runtime.avoidTermsText.value += "\n第三条";
    runtime.mediaPreferences.value = { text: { structure: "先举例" }, image: { imageCount: 3, aspectRatio: "3:4" }, code: { languages: ["Java", "Vue"] } };
    await runtime.saveProfile();
    expect(api.saveProfile).toHaveBeenCalledWith(expect.objectContaining({ workspaceId: "1", accountId: "7",
      expectedIdentityVersion: 2, expectedProfileVersion: 4, schemaVersion: 3,
      profile: expect.objectContaining({ domain: "自定义领域", audience: "自定义受众", writingPersona: "自定义角色",
        constraints: expect.objectContaining({ avoidTerms: ["第一条", "第二条", "第三条"], mustPreserve: ["品牌名", "适用前提"] }),
        mediaPreferences: expect.objectContaining({ image: { imageCount: 3, aspectRatio: "3:4" } }) }) }));
    expect(runtime.snapshot.value?.profileVersion).toBe(5);
  });

  it("独立保存默认值保留未保存画像，并使用更新后的共享版本保存画像", async () => {
    runtime.profile.positioning = "未保存的画像定位";
    runtime.topicsText.value = "新的栏目\n保留草稿";
    runtime.mediaPreferences.value = { audio: { musicStyle: "轻音乐" } };
    runtime.contentDefaults.value = { image: { canvas: { mode: "ratio", ratioWidth: 3, ratioHeight: 4 }, imageCount: 3 } };
    await runtime.saveDefaults();
    expect(api.saveDefaults).toHaveBeenCalledWith(expect.objectContaining({
      expectedProfileVersion: 4, schemaVersion: 3,
      contentDefaults: { image: { canvas: { mode: "ratio", ratioWidth: 3, ratioHeight: 4 }, imageCount: 3 } },
    }));
    expect(runtime.profile.positioning).toBe("未保存的画像定位");
    expect(runtime.topicsText.value).toBe("新的栏目\n保留草稿");
    expect(runtime.mediaPreferences.value.audio?.musicStyle).toBe("轻音乐");
    await runtime.saveProfile();
    expect(api.saveProfile.mock.calls[0]?.[0].expectedProfileVersion).toBe(6);
    expect(api.saveProfile.mock.calls[0]?.[0].profile).not.toHaveProperty("contentDefaults");
  });

  it("画像保存不提交未保存默认值，默认值随后使用新画像版本", async () => {
    runtime.contentDefaults.value = { article: { targetWords: 2000, paragraphCount: 8 } };
    await runtime.saveProfile();
    expect(api.saveProfile.mock.calls[0]?.[0].profile).not.toHaveProperty("contentDefaults");
    expect(runtime.contentDefaults.value.article?.targetWords).toBe(2000);
    await runtime.saveDefaults();
    expect(api.saveDefaults.mock.calls[0]?.[0].expectedProfileVersion).toBe(5);
  });
  it("旧常用形式不进入编辑草稿，保存默认值时恢复平台形式", async () => {
    api.profile.mockResolvedValue({ ...snapshot(), preferredContentTypes: [], platformDeclaredContentTypes: ["article", "image"] });
    runtime.reload();
    await vi.waitFor(() => expect(runtime.snapshot.value?.preferredContentTypes).toEqual([]));
    expect(runtime.hasDirty.value).toBe(false);
    runtime.contentDefaults.value = { image: { imageCount: 5 } };
    await runtime.saveDefaults();
    expect(api.saveDefaults.mock.calls[0]?.[0]).toMatchObject({
      updatePreferredContentTypes: true, preferredContentTypes: null,
      contentDefaults: { image: { imageCount: 5 } },
    });
    expect(runtime.dirty.value.defaults).toBe(false);
  });
  it("共享版本冲突保留各区草稿，核对后只合入实际编辑字段", async () => {
    runtime.profile.positioning = "我的定位";
    runtime.contentDefaults.value = { image: { imageCount: 5 } };
    runtime.form.displayName = "我的昵称";
    const latest = { ...snapshot(), profileVersion: 9, profile: { ...snapshot().profile, audience: "其他成员更新的受众" } };
    api.saveProfile.mockRejectedValueOnce(Object.assign(new Error("版本冲突"), { code: 13010, status: 200 }));
    api.profile.mockResolvedValue(latest);
    await runtime.saveProfile();
    expect(runtime.profile.positioning).toBe("我的定位");
    expect(runtime.snapshot.value?.profileVersion).toBe(4);
    expect(runtime.conflict.value?.snapshot.profileVersion).toBe(9);
    expect(api.saveProfile).toHaveBeenCalledOnce();
    runtime.resolveConflict();
    expect(runtime.profile.positioning).toBe("我的定位");
    expect(runtime.profile.audience).toBe("其他成员更新的受众");
    expect(runtime.form.displayName).toBe("我的昵称");
    expect(runtime.contentDefaults.value.image?.imageCount).toBe(5);
    expect(runtime.dirty.value).toEqual({ record: true, profile: true, defaults: true });
    expect(api.saveProfile).toHaveBeenCalledOnce();
    await runtime.saveProfile();
    expect(api.saveProfile.mock.calls[1]?.[0].expectedProfileVersion).toBe(9);
    expect(api.saveProfile.mock.calls[1]?.[0].profile.audience).toBe("其他成员更新的受众");
  });
  it("独立恢复草稿不会清空另一区的修改", () => {
    expect(runtime.hasDirty.value).toBe(false);
    runtime.profile.positioning = "画像草稿";
    runtime.contentDefaults.value = { image: { imageCount: 3 } };
    runtime.discard("defaults");
    expect(runtime.dirty.value).toEqual({ record: false, profile: true, defaults: false });
    expect(runtime.profile.positioning).toBe("画像草稿");
  });

  it("默认值保存迟到响应不能回写另一空间或覆盖其草稿", async () => {
    const old = deferred<ReturnType<typeof snapshot>>();
    api.saveDefaults.mockReturnValueOnce(old.promise);
    runtime.contentDefaults.value = { image: { imageCount: 3 } };
    const save = runtime.saveDefaults();
    target.value = { ...target.value, workspaceId: "2" };
    await vi.waitFor(() => expect(runtime.snapshot.value?.workspaceId).toBe("2"));
    runtime.contentDefaults.value = { image: { imageCount: 5 } };
    old.resolve({ ...snapshot("1"), profileVersion: 99 });
    await save;
    expect(runtime.snapshot.value?.workspaceId).toBe("2");
    expect(runtime.contentDefaults.value.image?.imageCount).toBe(5);
    expect(runtime.success.value).toBe("");
  });

  it("历史微信图片规格只有明确采用才进入默认值保存，并携带旧偏好CAS", async () => {
    runtime.contentDefaults.value = { article: { targetWords: 1800 } };
    runtime.adoptSceneDefaults({ workspaceId: "1", accountId: "7", identityVersion: 2, version: "12", supported: true,
      defaultTheme: "theme", stickerDefaultImageCount: 3, stickerDefaultRatio: "1280:1707", stickerDefaultCaptionWords: 120, stickerNotes: "" });
    expect(runtime.contentDefaults.value.article?.targetWords).toBe(1800);
    expect(runtime.contentDefaults.value.image).toEqual({ imageCount: 3, canvas: { mode: "pixels", widthPx: 1280, heightPx: 1707 } });
    expect(api.saveDefaults).not.toHaveBeenCalled();
    await runtime.saveDefaults();
    expect(api.saveDefaults.mock.calls[0]?.[0]).toMatchObject({ migrateSceneDefaults: true, expectedScenePreferenceVersion: "12" });
    expect(runtime.adoptedSceneVersion.value).toBeNull();
  });

  it("读取已有模块后不改变它，并允许明确清空媒体偏好", async () => {
    api.profile.mockResolvedValue({ ...snapshot(), schemaVersion: 2,
      profile: { ...snapshot().profile, mediaPreferences: { video: { pace: "缓慢" }, image: { imageCount: 2 } } } });
    target.value = { ...target.value };
    await vi.waitFor(() => expect(runtime.mediaPreferences.value.video?.pace).toBe("缓慢"));
    runtime.profile.positioning = "新的定位";
    await runtime.saveProfile();
    expect(api.saveProfile.mock.calls[0]?.[0].profile.mediaPreferences.video.pace).toBe("缓慢");
    runtime.mediaPreferences.value = {};
    await runtime.saveProfile();
    expect(api.saveProfile.mock.calls[1]?.[0].profile.mediaPreferences).toEqual({});
  });

  it("同账号ID切换空间后，旧保存响应不能覆盖当前空间", async () => {
    const old = deferred<ReturnType<typeof snapshot>>();
    api.saveProfile.mockReturnValueOnce(old.promise);
    const saving = runtime.saveProfile();
    target.value = { ...target.value, workspaceId: "2" };
    await vi.waitFor(() => expect(runtime.snapshot.value?.workspaceId).toBe("2"));
    old.resolve({ ...snapshot("1"), profileVersion: 99 });
    await saving;
    expect(runtime.snapshot.value?.workspaceId).toBe("2");
    expect(runtime.snapshot.value?.profileVersion).toBe(4);
    expect(runtime.success.value).toBe("");
  });

  it("切换目标会取消旧读取，迟到的旧数据不回写", async () => {
    const old = deferred<ReturnType<typeof snapshot>>();
    api.profile.mockReturnValueOnce(old.promise);
    target.value = { ...target.value, workspaceId: "2" };
    await nextTick();
    const oldSignal = api.profile.mock.calls[1]?.[1] as AbortSignal;
    target.value = { ...target.value, workspaceId: "3" };
    await vi.waitFor(() => expect(runtime.snapshot.value?.workspaceId).toBe("3"));
    expect(oldSignal.aborted).toBe(true);
    old.resolve(snapshot("2"));
    await nextTick();
    expect(runtime.snapshot.value?.workspaceId).toBe("3");
  });

  it("连接证据刷新保留未保存画像和媒体偏好", async () => {
    runtime.profile.positioning = "尚未保存";
    runtime.form.avatarUrl = "https://example.com/unsaved-avatar.png";
    runtime.mediaPreferences.value = { audio: { musicStyle: "轻音乐" } };
    api.identity.mockResolvedValue({ ...identity(), authStatus: "credential_verified" });
    await runtime.reloadIdentity();
    expect(runtime.identity.value?.authStatus).toBe("credential_verified");
    expect(runtime.profile.positioning).toBe("尚未保存");
    expect(runtime.form.avatarUrl).toBe("https://example.com/unsaved-avatar.png");
    expect(runtime.mediaPreferences.value.audio?.musicStyle).toBe("轻音乐");
  });

  it("读取已有账号失败后不可误建新账号，并可以重试恢复", async () => {
    api.identity.mockRejectedValueOnce(new Error("读取失败"));
    runtime.reload();
    await vi.waitFor(() => expect(runtime.error.value).toBe("读取失败"));
    runtime.form.name = "不能误建";
    await runtime.saveRecord();
    expect(api.saveRecord).not.toHaveBeenCalled();
    runtime.reload();
    await vi.waitFor(() => expect(runtime.identity.value?.id).toBe("7"));
    expect(runtime.error.value).toBe("");
  });

  it("连接核实新身份后保留草稿，要求重新核对而不自动采用新身份保存", async () => {
    runtime.profile.positioning = "未保存的定位";
    api.identity.mockResolvedValue({ ...identity(), identityVersion: 3 });
    await runtime.reloadIdentity();
    expect(runtime.profile.positioning).toBe("未保存的定位");
    expect(runtime.error.value).toContain("身份");
    await runtime.saveProfile();
    expect(api.saveProfile).not.toHaveBeenCalled();
  });
});
