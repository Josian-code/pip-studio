import { createApp, h, nextTick, reactive } from "vue";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import CreationLauncher from "./CreationLauncher.vue";
import type { ShellLayoutSession } from "@/app/layouts/types";
import type { CreativeRecord } from "@/features/content/creation/api/creative-record.api";

const mocks = vi.hoisted(() => ({
  platforms: vi.fn(), accounts: vi.fn(), records: vi.fn(), remove: vi.fn(),
  create: vi.fn(), confirm: vi.fn(), success: vi.fn(), error: vi.fn(),
}));

vi.mock("@/features/account", async () => ({
  pageWorkspacePlatforms: mocks.platforms,
  pagePlatformAccounts: mocks.accounts,
  AccountSummaryCard: (await import("@/features/account/ui/AccountSummaryCard.vue")).default,
  platformDirectoryEntry: (await import("@/features/account/lib/platformDirectory")).platformDirectoryEntry,
}));
vi.mock("@/features/content/creation", async () => ({
  CreationAccountPicker: (await import("@/features/content/creation/ui/CreationAccountPicker.vue")).default,
  useCreationLauncherRuntime: (await import("@/features/content/creation/model/useCreationLauncherRuntime")).useCreationLauncherRuntime,
}));
vi.mock("@/features/content/creation/api/creative-record.api", () => ({
  CREATIVE_RECORD_DELETE_COMMAND: "content.delete_creation_record",
  listCreativeRecords: mocks.records,
  deleteCreativeRecord: mocks.remove,
}));
vi.mock("@/features/execution/command", () => ({
  buildCommandIdempotencyKey: () => "creation-delete:request",
  commandJson: JSON.stringify,
  createCommand: mocks.create,
  confirmCommandForExecution: mocks.confirm,
}));
vi.mock("@/shared/lib/notification", () => ({ appMessage: { success: mocks.success, error: mocks.error } }));

function deferred<T>() {
  let resolve!: (value: T) => void;
  const promise = new Promise<T>((done) => { resolve = done; });
  return { promise, resolve };
}

describe("CreationLauncher", () => {
  let app: ReturnType<typeof createApp>;
  let records: CreativeRecord[];
  let session: ShellLayoutSession;
  let open: { value: boolean };
  let navigate: ReturnType<typeof vi.fn>;
  const observers = new Map<Element, IntersectionObserverCallback>();

  beforeEach(() => {
    vi.clearAllMocks();
    observers.clear();
    vi.stubGlobal("IntersectionObserver", class {
      constructor(private callback: IntersectionObserverCallback) {}
      observe(target: Element) { observers.set(target, this.callback); }
      disconnect() {}
    });
    records = [{ recordId: "40", briefId: "30", contentItemId: "40", label: "图文 A", contentType: "article",
      creationMode: "general", creationMethod: "independent", briefStatus: null,
      hasWorkingBody: true, hasFrozenBody: false, updatedAt: "2026-10-21T09:12:30.123456" }];
    session = reactive({ authenticated: true, activeWorkspaceId: "20", user: { id: "9" }, permissions: ["content.write"] });
    open = reactive({ value: true });
    navigate = vi.fn();
    mocks.records.mockImplementation(async ({ kind }) => ({ records: kind === "work" ? records : [], hasMore: false }));
    mocks.platforms.mockResolvedValue({ records: [
      { platformKey: "wechat_mp", name: "公众号", accountCount: 1, catalogAvailable: true, status: "active" },
      { platformKey: "custom_feed", name: "自定义平台", logoUrl: "/platform-logo.png", accountCount: 1, catalogAvailable: true, status: "active" },
      { platformKey: "empty_feed", name: "未添加账号的平台", accountCount: 0, catalogAvailable: true, status: "active" },
    ], totalCount: 3 });
    mocks.accounts.mockImplementation(async ({ platformKey }) => ({ records: [{
      id: "12", workspaceId: "20", platformKey: platformKey || "wechat_mp", platformName: "公众号", name: "生活账号",
      active: false, accountStatus: "active", catalogAvailable: true, authStatus: "unconfigured", topicPreview: [],
    }], totalCount: 1 }));
    mocks.create.mockResolvedValue({ commandId: "50", status: "awaitingConfirmation" });
    mocks.confirm.mockResolvedValue({ commandId: "50", status: "approved" });
    mocks.remove.mockResolvedValue(undefined);
  });

  afterEach(() => {
    app?.unmount();
    document.body.innerHTML = "";
    vi.unstubAllGlobals();
  });

  async function mount() {
    const host = document.createElement("div"); document.body.append(host);
    app = createApp({ render: () => h(CreationLauncher, {
      open: open.value, session, onNavClick: navigate,
      "onUpdate:open": (value: boolean) => { open.value = value; },
    }) });
    app.mount(host);
    await vi.waitFor(() => expect(document.body.textContent).toContain("图文 A"));
  }

  function button(text: string) {
    const element = Array.from(document.querySelectorAll<HTMLButtonElement>("button"))
      .find((item) => item.textContent?.trim() === text || item.getAttribute("aria-label") === text);
    expect(element, `button: ${text}`).toBeDefined();
    return element!;
  }

  async function click(text: string) {
    button(text).click();
    await nextTick();
  }

  async function scrollDirectory(selector = ".studio-creation-launcher-platforms") {
    const viewport = document.querySelector<HTMLElement>(selector)!;
    Object.defineProperties(viewport, {
      clientHeight: { configurable: true, value: 300 },
      scrollHeight: { configurable: true, value: 1000 },
    });
    await vi.waitFor(() => expect(observers.has(viewport)).toBe(true));
    const rect = viewport.getBoundingClientRect();
    observers.get(viewport)!([{
      isIntersecting: true, target: viewport, time: 1, intersectionRatio: 1,
      boundingClientRect: rect, intersectionRect: rect, rootBounds: null,
    }], {} as IntersectionObserver);
    await nextTick();
    viewport.scrollTop = 700;
    viewport.dispatchEvent(new Event("scroll"));
    await nextTick();
    return viewport;
  }

  it("keeps platform and account selection inside the launcher until an account is chosen", async () => {
    await mount();
    await click("社交媒体");
    expect(open.value).toBe(true);
    expect(navigate).not.toHaveBeenCalled();
    expect(document.querySelector('[aria-label="平台筛选"]')).not.toBeNull();
    expect(document.querySelector('[aria-label="账号列表"]')).not.toBeNull();
    await vi.waitFor(() => expect(document.body.textContent).toContain("生活账号"));
    expect(document.querySelector(".studio-creation-launcher-account-toolbar h3")?.textContent).toBe("全部平台");
    expect(document.body.textContent).not.toContain("先选择平台，再选择这个平台里的账号开始创作");
    expect(document.body.textContent).toContain("自定义平台");
    expect(document.body.textContent).toContain("未添加账号的平台");
    expect(mocks.platforms).toHaveBeenCalledWith(expect.objectContaining({ onlyMine: false }), expect.any(AbortSignal));
    expect(document.querySelector('[aria-label="下一页平台"]')).toBeNull();
    expect(mocks.accounts).toHaveBeenCalledWith(expect.not.objectContaining({ platformKey: expect.anything() }), expect.any(AbortSignal));
    await click("自定义平台");
    await vi.waitFor(() => expect(document.body.textContent).toContain("生活账号"));
    expect(mocks.accounts).toHaveBeenLastCalledWith(expect.objectContaining({ workspaceId: "20", platformKey: "custom_feed" }), expect.any(AbortSignal));
    expect(navigate).not.toHaveBeenCalled();
    expect(document.querySelector(".studio-creation-launcher-account-toolbar h3")?.textContent).toBe("自定义平台");
    expect(document.querySelector('[aria-label="平台筛选"]')?.textContent).toContain("公众号");
    expect(button("选择生活账号账号").disabled).toBe(false);
    expect(document.body.textContent).not.toContain("当前不可用");
    expect(document.body.textContent).toContain("发送前需核对连接");
    await click("选择生活账号账号");
    expect(navigate).toHaveBeenCalledWith("/creation?workspaceId=20&launchMode=social&launchAccountId=12");
    expect(open.value).toBe(false);
  });

  it("shows an empty platform and offers account setup without hiding the other platforms", async () => {
    mocks.accounts.mockResolvedValue({ records: [], totalCount: 0 });
    await mount(); await click("社交媒体"); await click("未添加账号的平台");
    await vi.waitFor(() => expect(document.body.textContent).toContain("这个平台还没有账号"));
    await click("全部平台");
    expect(document.body.textContent).toContain("公众号");
    expect(document.body.textContent).toContain("未添加账号的平台");
  });

  it("appends platforms on scroll and retains loaded entries when the next batch fails", async () => {
    const first = { platformKey: "first", name: "首个平台", accountCount: 0 };
    mocks.platforms.mockResolvedValueOnce({ records: [first], totalCount: 21 })
      .mockRejectedValueOnce(new Error("网络中断"))
      .mockResolvedValue({ records: [first, { platformKey: "last", name: "末个平台", accountCount: 0 }], totalCount: 21 });
    await mount(); await click("社交媒体");
    await scrollDirectory();
    await vi.waitFor(() => expect(document.body.textContent).toContain("网络中断"));
    expect(document.body.textContent).toContain("首个平台");
    expect(mocks.platforms).toHaveBeenCalledTimes(2);
    await click("重新读取平台");
    await vi.waitFor(() => expect(document.body.textContent).toContain("末个平台"));
    expect(document.querySelectorAll(".studio-creation-launcher-platforms .studio-social-menu-item")).toHaveLength(3);
    expect(mocks.platforms).toHaveBeenLastCalledWith(expect.objectContaining({ page: 2, onlyMine: false }), expect.any(AbortSignal));
  });

  it("appends accounts on scroll without duplicate cards and ignores a late batch after returning", async () => {
    const first = { id: "12", name: "首个账号", platformKey: "wechat_mp", topicPreview: [], active: false };
    const second = { ...first, id: "13", name: "第二个账号" };
    const pending = deferred<{ records: typeof first[]; totalCount: number }>();
    mocks.accounts.mockResolvedValueOnce({ records: [first], totalCount: 41 })
      .mockResolvedValueOnce({ records: [first, second], totalCount: 41 })
      .mockReturnValueOnce(pending.promise);
    await mount(); await click("社交媒体");
    await vi.waitFor(() => expect(document.body.textContent).toContain("首个账号"));
    const viewport = await scrollDirectory(".studio-creation-launcher-account-results");
    await vi.waitFor(() => expect(document.querySelectorAll(".account-summary-card")).toHaveLength(2));
    expect(mocks.accounts).toHaveBeenNthCalledWith(2, expect.objectContaining({ page: 2 }), expect.any(AbortSignal));
    expect(document.querySelector('[aria-label="下一页账号"]')).toBeNull();
    await vi.waitFor(() => expect(mocks.accounts).toHaveBeenCalledTimes(3));
    mocks.accounts.mockResolvedValue({ records: [], totalCount: 0 });
    await click("自定义平台");
    expect(viewport.scrollTop).toBe(0);
    pending.resolve({ records: [{ ...first, id: "14", name: "过期账号" }], totalCount: 41 });
    await nextTick();
    expect(document.body.textContent).not.toContain("过期账号");
    expect(mocks.accounts.mock.calls[2]![1].aborted).toBe(true);
  });

  it("switches to all platforms during loading and ignores the late account response", async () => {
    const pending = deferred<{ records: { id: string }[]; totalCount: number }>();
    mocks.accounts.mockReturnValue(pending.promise);
    await mount(); await click("社交媒体"); await click("公众号");
    expect(document.body.textContent).toContain("正在读取账号");
    mocks.accounts.mockResolvedValue({ records: [], totalCount: 0 });
    await click("全部平台");
    pending.resolve({ records: [{ id: "stale" }], totalCount: 1 });
    await nextTick();
    expect(document.querySelector(".studio-creation-launcher-account-toolbar h3")?.textContent).toBe("全部平台");
    expect(document.querySelector(".account-summary-card")).toBeNull();
    expect(mocks.accounts.mock.calls[0]![1].aborted).toBe(true);
  });

  it("requires confirmation and deletes the actual work without opening it", async () => {
    mocks.remove.mockImplementation(async () => { records = []; });
    await mount(); await click("删除图文 A");
    expect(mocks.create).not.toHaveBeenCalled();
    expect(navigate).not.toHaveBeenCalled();
    expect(document.body.textContent).toContain("将删除对应作品或草稿");
    await click("删除");
    await vi.waitFor(() => expect(mocks.remove).toHaveBeenCalledWith({
      workspaceId: "20", kind: "work", recordId: "40", briefId: "30",
      expectedUpdatedAt: "2026-10-21T09:12:30.123456", commandId: "50",
    }));
    expect(mocks.create).toHaveBeenCalledWith(expect.objectContaining({
      workspaceId: "20", commandType: "content.delete_creation_record", requiresConfirmation: true,
    }));
    await vi.waitFor(() => expect(document.body.textContent).not.toContain("图文 A"));
    await click("最近创作");
    expect(document.body.textContent).toContain("暂无最近创作");
    expect(navigate).not.toHaveBeenCalled();
  });

  it("searches platform and account directories independently and reloads accounts in a new workspace", async () => {
    await mount(); await click("社交媒体"); await click("公众号");
    await vi.waitFor(() => expect(document.body.textContent).toContain("生活账号"));
    const accountCalls = mocks.accounts.mock.calls.length;
    const platformSearch = document.querySelector<HTMLInputElement>('[aria-label="搜索平台"]')!;
    platformSearch.value = "自定义";
    platformSearch.dispatchEvent(new Event("input", { bubbles: true }));
    await vi.waitFor(() => expect(mocks.platforms).toHaveBeenLastCalledWith(
      expect.objectContaining({ query: "自定义", page: 1, onlyMine: false }), expect.any(AbortSignal)));
    expect(mocks.accounts).toHaveBeenCalledTimes(accountCalls);
    const platformCalls = mocks.platforms.mock.calls.length;
    const accountSearch = document.querySelector<HTMLInputElement>('[aria-label="搜索账号"]')!;
    accountSearch.value = "生活";
    accountSearch.dispatchEvent(new Event("input", { bubbles: true }));
    await vi.waitFor(() => expect(mocks.accounts).toHaveBeenLastCalledWith(
      expect.objectContaining({ query: "生活", platformKey: "wechat_mp", page: 1 }), expect.any(AbortSignal)));
    expect(mocks.platforms).toHaveBeenCalledTimes(platformCalls);
    session.activeWorkspaceId = "21";
    await nextTick();
    await vi.waitFor(() => expect(mocks.accounts).toHaveBeenLastCalledWith(
      expect.objectContaining({ workspaceId: "21", page: 1 }), expect.any(AbortSignal)));
    expect(mocks.accounts.mock.lastCall![0]).not.toHaveProperty("platformKey");
  });

  it("offers deletion in the recent list and keeps failed records with the same command for retry", async () => {
    mocks.remove.mockRejectedValueOnce(new Error("仍有执行中的任务"));
    await mount(); await click("最近创作"); await click("删除图文 A"); await click("删除");
    await vi.waitFor(() => expect(mocks.error).toHaveBeenCalledWith("仍有执行中的任务"));
    expect(document.body.textContent).toContain("图文 A");
    mocks.remove.mockImplementation(async () => { records = []; });
    await click("删除");
    await vi.waitFor(() => expect(mocks.success).toHaveBeenCalled());
    expect(mocks.create).toHaveBeenCalledTimes(1);
  });

  it("cancels without deleting and disables delete for a read-only member", async () => {
    await mount(); await click("删除图文 A"); await click("取消");
    expect(mocks.remove).not.toHaveBeenCalled();
    expect(mocks.create).not.toHaveBeenCalled();
    session.permissions = ["content.read"]; await nextTick();
    expect(button("删除图文 A").disabled).toBe(true);
  });

  it("does not continue a deletion after switching workspace while creating its command", async () => {
    const pending = deferred<{ commandId: string; status: string }>();
    mocks.create.mockReturnValue(pending.promise);
    await mount(); await click("删除图文 A"); await click("删除");
    session.activeWorkspaceId = "21"; await nextTick();
    pending.resolve({ commandId: "50", status: "awaitingConfirmation" }); await nextTick();
    expect(mocks.confirm).not.toHaveBeenCalled();
    expect(mocks.remove).not.toHaveBeenCalled();
  });

  it.each(["9007199254740993", null])("opens the recent work with its accessible command %s", async (commandId) => {
    records[0]!.commandId = commandId;
    await mount();
    await click("最近创作");
    document.querySelector<HTMLButtonElement>(".studio-creation-launcher-recent-open")!.click();
    const path = "/creation?workspaceId=20&briefId=30&itemId=40";
    expect(navigate).toHaveBeenCalledWith(commandId ? path + "&commandId=" + commandId : path);
  });

  it("loads only started generations instead of auto-saved briefs", async () => {
    await mount();
    expect(mocks.records).toHaveBeenCalledWith({ workspaceId: "20", kind: "work", generatedOnly: true, limit: 8 }, expect.any(AbortSignal));
    expect(mocks.records.mock.calls.every(([query]) => query.generatedOnly && query.kind === "work")).toBe(true);
  });

  function confirmAll() {
    const confirm = document.querySelector<HTMLButtonElement>(".app-confirm-modal button[data-type='primary']")
      ?? [...document.querySelectorAll<HTMLButtonElement>(".app-confirm-modal button")].find((item) => item.textContent?.trim() === "全部删除");
    expect(confirm).toBeDefined();
    confirm!.click();
  }

  it("collects every page before confirming all and deletes records beyond the visible eight", async () => {
    const original = records[0]!;
    records = Array.from({ length: 10 }, (_, i) => ({ ...original, recordId: String(40 + i),
      contentItemId: String(40 + i), briefId: String(30 + i), label: i ? `图文 ${i}` : "图文 A" }));
    mocks.records.mockImplementation(async ({ limit, beforeRecordId }) => {
      const page = limit === 8 ? records.slice(0, 8) : beforeRecordId ? records.slice(6) : records.slice(0, 6);
      return { records: page, hasMore: records.length > 6 && limit !== 8 && !beforeRecordId,
        nextUpdatedAt: original.updatedAt, nextRecordId: "45" };
    });
    mocks.remove.mockImplementation(async ({ recordId }) => { records = records.filter((record) => record.recordId !== recordId); });
    await mount(); await click("全部删除");
    await vi.waitFor(() => expect(document.body.textContent).toContain("当前空间共 10 条最近创作"));
    expect(mocks.remove).not.toHaveBeenCalled();
    confirmAll();
    await vi.waitFor(() => expect(mocks.remove).toHaveBeenCalledTimes(10));
    expect(mocks.success).toHaveBeenCalledWith("已删除 10 条创作");
    expect(navigate).not.toHaveBeenCalled();
  });

  it("retains failed records and retries only them using the same command", async () => {
    records.push({ ...records[0]!, recordId: "41", contentItemId: "41", briefId: "31", label: "图文 B" });
    mocks.remove.mockImplementation(async ({ recordId }) => {
      if (recordId === "41") throw new Error("仍有执行中的任务");
      records = records.filter((record) => record.recordId !== recordId);
    });
    await mount(); await click("全部删除");
    await vi.waitFor(() => expect(document.body.textContent).toContain("当前空间共 2 条最近创作"));
    confirmAll();
    await vi.waitFor(() => expect(mocks.error).toHaveBeenCalledWith("已删除 1 条，剩余 1 条未删除。仍有执行中的任务"));
    expect(document.body.textContent).toContain("图文 B");
    mocks.remove.mockImplementation(async () => { records = []; });
    await vi.waitFor(() => expect(document.querySelector(".app-confirm-modal button[disabled]")).toBeNull());
    confirmAll();
    await vi.waitFor(() => expect(mocks.remove).toHaveBeenCalledTimes(3));
    expect(mocks.create).toHaveBeenCalledTimes(2);
    expect(mocks.remove.mock.calls.map(([payload]) => payload.recordId)).toEqual(["40", "41", "41"]);
  });

  it("advances past deleted-only pages and cancels bulk collection on workspace change", async () => {
    await mount();
    const pending = deferred<{ records: CreativeRecord[]; hasMore: boolean }>();
    mocks.records.mockResolvedValueOnce({ records: [], hasMore: true, nextUpdatedAt: records[0]!.updatedAt, nextRecordId: "60" })
      .mockReturnValueOnce(pending.promise);
    await click("全部删除");
    await vi.waitFor(() => expect(mocks.records).toHaveBeenCalledWith(expect.objectContaining({ beforeRecordId: "60" }), undefined));
    session.activeWorkspaceId = "21";
    await nextTick();
    pending.resolve({ records, hasMore: false });
    await nextTick(); await nextTick();
    expect(document.querySelector(".app-confirm-modal")).toBeNull();
    expect(mocks.create).not.toHaveBeenCalled();
  });
});
