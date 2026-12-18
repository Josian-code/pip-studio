import { createApp, h, nextTick, reactive, type App } from "vue";
import { createPinia } from "pinia";
import { createMemoryHistory, createRouter, RouterView } from "vue-router";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { pagePlatformAccounts, pageWorkspacePlatforms } from "../api/account-directory.api";
import type { PlatformAccountSummary, WorkspacePlatformSummary } from "../api";
import SettingsPageView from "./SettingsPageView.vue";
import { useAccountDirectoryStore } from "../model/state/account-directory.store";

const deletion = vi.hoisted(() => ({ identity: vi.fn(), remove: vi.fn() }));
const creation = vi.hoisted(() => ({ setup: vi.fn(), record: vi.fn(), profile: vi.fn() }));
vi.mock("../api", async (original) => ({
  ...await original<typeof import("../api")>(),
  getPlatformAccountSetup: creation.setup,
  savePlatformAccountRecord: creation.record,
  getAccountProfileSnapshot: creation.profile,
  getAccountContentDomains: vi.fn(async () => []),
}));
vi.mock("../api/account-profile.api", async (original) => ({
  ...await original<typeof import("../api/account-profile.api")>(), getPlatformAccountIdentity: deletion.identity,
}));
vi.mock("../api/platform-account.api", async (original) => ({
  ...await original<typeof import("../api/platform-account.api")>(), deletePlatformAccountRecord: deletion.remove,
}));
vi.mock("../api/account-directory.api", () => ({
  pagePlatformAccounts: vi.fn(), pageWorkspacePlatforms: vi.fn(),
}));

const platform: WorkspacePlatformSummary = {
  platformKey: "linkedin", name: "LinkedIn", catalogAvailable: true, status: "active",
  accountCount: 0, allowAddAccount: true, allowPrepare: true, allowSubmit: true,
};
const account: PlatformAccountSummary = {
  id: "1", workspaceId: "10", platformKey: "linkedin", platformName: "LinkedIn",
  catalogAvailable: true, name: "产品分享", externalIdentityHint: "author", authStatus: "unconfigured",
  active: false, topicPreview: [], topicCount: 0, audienceSummary: "", writingStyleSummary: "",
  configuredProfileDimensions: 0, profileDimensionCount: 3, defaultTheme: "",
  platformDeclaredContentTypes: ["image"],
};
const apps: App[] = [];

async function mountView(platformFilter = "all", canManage = true) {
  const props = reactive({
    workspaceId: "10", accountConfigTab: "wechat" as const, accountForm: {}, accountFormMode: "edit",
    accountListRevision: 0, editorPlatformKey: "", editorPlatformName: "", editorPlatformLoading: false,
    editorPlatformError: "", editorPlatformBlocker: "", accountPlatformFilter: platformFilter,
    accountView: "accounts", activeTab: "accounts", identityForm: { name: "", password: "", confirmPassword: "" },
    personaQuickOptions: [], showAccountEditor: false, themeOptions: [], toneQuickOptions: [],
    state: { error: "", loading: false, payload: null, savingAccount: false, savingIdentity: false },
  });
  const onSelect = vi.fn();
  const onEdit = vi.fn();
  const onCancel = vi.fn();
  const view = { render: () => h(SettingsPageView, {
    ...props, "onOpen-platform-account": onSelect, "onEdit-account": onEdit, "onCancel-new-account": onCancel,
  }) };
  const router = createRouter({ history: createMemoryHistory(), routes: [{ path: "/", component: view }] });
  await router.push("/");
  const app = createApp({ render: () => h(RouterView) });
  apps.push(app);
  const pinia = createPinia();
  app.use(pinia);
  app.use(router);
  app.provide("shellSession", { permissions: canManage ? ["account.manage"] : ["account.read"] });
  const host = document.createElement("div");
  document.body.appendChild(host);
  app.mount(host);
  await flush();
  return { host, props, onSelect, onEdit, onCancel, router, directory: useAccountDirectoryStore(pinia) };
}

async function flush() {
  for (let i = 0; i < 5; i++) { await Promise.resolve(); await nextTick(); }
}

beforeEach(() => {
  vi.mocked(pagePlatformAccounts).mockResolvedValue({ records: [], totalCount: 0 });
  vi.mocked(pageWorkspacePlatforms).mockResolvedValue({ records: [platform], totalCount: 1 });
  deletion.identity.mockResolvedValue({ id: "1", workspaceId: "10", version: "4", workspaceDefault: false });
  deletion.remove.mockResolvedValue(undefined);
});
afterEach(() => {
  apps.splice(0).forEach((app) => app.unmount());
  document.body.innerHTML = "";
  vi.useRealTimers();
  vi.resetAllMocks();
});

describe("前台账号工作区", () => {
  it("新增保存失败保留表单，成功后清空搜索并返回刷新后的账号列表", async () => {
    vi.mocked(pagePlatformAccounts).mockResolvedValue({ records: [account], totalCount: 1 });
    creation.setup.mockResolvedValue({ platformKey: "linkedin", platformVersion: "1", methods: [], platformDeclaredContentTypes: [], platformContentDefaults: {} });
    creation.record.mockResolvedValue({ id: "2", workspaceId: "10", platformKey: "linkedin", name: "新账号", version: "1", identityVersion: 1 });
    creation.profile.mockRejectedValueOnce(new Error("画像读取暂时失败")).mockResolvedValue({
      workspaceId: "10", accountId: "2", identityVersion: 1, profileVersion: 1, schemaVersion: 3,
      profile: { constraints: { mustPreserve: [], avoidTerms: [] } }, platformDeclaredContentTypes: [], platformContentDefaults: {},
    });
    const { host, props, onCancel, onEdit, router, directory } = await mountView();
    const search = host.querySelector<HTMLInputElement>('.settings-account-search input')!;
    search.value = "原搜索条件";
    search.dispatchEvent(new Event("input", { bubbles: true }));
    router.afterEach((to) => { props.showAccountEditor = to.query["mode"] === "new"; });
    onCancel.mockImplementation(() => router.replace({ path: "/", query: { section: "accounts" } }));
    Object.assign(props, { accountFormMode: "new", editorPlatformKey: "linkedin", editorPlatformName: "LinkedIn" });
    await router.replace({ path: "/", query: { section: "accounts", mode: "new", platformKey: "linkedin" } });
    await vi.waitFor(() => expect(creation.setup).toHaveBeenCalled());
    const name = host.querySelector<HTMLInputElement>('input[aria-label="账号名称"]')!;
    name.value = "新账号";
    name.dispatchEvent(new Event("input", { bubbles: true }));
    const save = () => [...host.querySelectorAll("button")].find((button) => button.textContent === "保存账号")!;
    await vi.waitFor(() => expect(save().disabled).toBe(false));
    save().click();
    await vi.waitFor(() => expect(host.textContent).toContain("配置读取失败"));
    expect(router.currentRoute.value.query["mode"]).toBe("new");
    expect(name.value).toBe("新账号");
    expect(onCancel).not.toHaveBeenCalled();

    vi.mocked(pagePlatformAccounts).mockResolvedValue({ records: [{ ...account, id: "2", name: "新账号" }], totalCount: 1 });
    save().click();
    await vi.waitFor(() => expect(router.currentRoute.value.query).toEqual({ section: "accounts" }));
    await vi.waitFor(() => expect(host.querySelector('[aria-label="配置新账号账号"]')).not.toBeNull());
    expect(creation.record).toHaveBeenCalledOnce();
    expect(onEdit).not.toHaveBeenCalled();
    expect(directory.revision).toBe(1);
    expect(host.querySelector<HTMLInputElement>('.settings-account-search input')?.value).toBe("");
    expect(document.querySelector('[role="dialog"]')).toBeNull();
  });

  it("卡片右上角删除先确认，取消和确认均不进入账号配置", async () => {
    vi.mocked(pagePlatformAccounts).mockResolvedValue({ records: [account], totalCount: 1 });
    const { host, onEdit } = await mountView();
    const button = host.querySelector<HTMLButtonElement>('.settings-account-card-top-actions button[aria-label="删除产品分享账号"]')!;
    expect(button).not.toBeNull();
    expect(host.querySelector('.settings-account-card-open')?.getAttribute("aria-label")).toBe("配置产品分享账号");
    button.dispatchEvent(new KeyboardEvent("keydown", { key: "Enter", bubbles: true }));
    button.click();
    await flush();
    expect(onEdit).not.toHaveBeenCalled();
    expect(deletion.remove).not.toHaveBeenCalled();
    const dialog = () => document.querySelector('[role="dialog"]')!;
    expect(dialog().textContent).toContain("删除账号");
    [...dialog().querySelectorAll("button")].find((item) => item.textContent === "取消")!.click();
    await flush();
    expect(deletion.remove).not.toHaveBeenCalled();
    button.click();
    await flush();
    [...dialog().querySelectorAll("button")].find((item) => item.textContent === "确认删除")!.click();
    await flush();
    expect(deletion.remove).toHaveBeenCalledWith({ workspaceId: "10", accountId: "1", expectedVersion: "4", replacementDefaultAccountId: null });
    expect(onEdit).not.toHaveBeenCalled();
  });

  it.each([true, false])("表格直接提供配置和有权限的删除操作，管理权限 %s", async (canManage) => {
    vi.mocked(pagePlatformAccounts).mockResolvedValue({ records: [account], totalCount: 1 });
    const { host, onEdit } = await mountView("all", canManage);
    [...host.querySelectorAll("button")].find((item) => item.textContent?.trim() === "表格")!.click();
    await flush();
    const buttons = [...host.querySelectorAll<HTMLButtonElement>("tbody td:last-child button")];
    expect(buttons.map((item) => item.textContent?.trim())).toEqual(canManage ? ["配置", "删除"] : ["配置"]);
    buttons[0]!.click();
    expect(onEdit).toHaveBeenCalledWith("1");
    onEdit.mockClear();
    if (canManage) {
      buttons[1]!.click();
      await flush();
      const dialog = document.querySelector('[role="dialog"]')!;
      expect(dialog.textContent).toContain("删除账号");
      expect(deletion.remove).not.toHaveBeenCalled();
      [...dialog.querySelectorAll("button")].find((item) => item.textContent === "取消")!.click();
      await flush();
      expect(deletion.remove).not.toHaveBeenCalled();
      expect(onEdit).not.toHaveBeenCalled();
    }
  });

  it.each(["all", "linkedin"])("shows platform entries for an empty workspace, including platform filter %s", async (filter) => {
    const { host, onSelect } = await mountView(filter);
    expect(host.querySelector(".settings-account-search-area")).toBeNull();
    expect(host.querySelector(".settings-account-hub .account-platform-title")?.textContent).toBe("选择平台，添加账号");
    expect(host.querySelector(".settings-account-hub > p")).toBeNull();
    expect(host.querySelector('form[aria-label="搜索发布平台"] button[type="submit"]')?.textContent).toBe("搜索");
    const choice = host.querySelector<HTMLButtonElement>('.account-platform-choice[title="LinkedIn"]')!;
    expect(choice.textContent?.trim()).toBe("LinkedIn");
    expect(choice.querySelector("img")?.getAttribute("src")).toContain("linkedin.com-");
    choice.click();
    await flush();
    expect(onSelect).toHaveBeenCalledWith("linkedin");
  });

  it("defaults to cards with search, keeps search for no matches, and restores onboarding after the last deletion", async () => {
    vi.useFakeTimers();
    vi.mocked(pagePlatformAccounts).mockResolvedValue({ records: [account], totalCount: 1 });
    const { host, props, onEdit } = await mountView();
    expect(host.querySelector(".settings-account-card-grid")).not.toBeNull();
    expect(host.querySelector('form[aria-label="搜索社交账号"] button[type="submit"]')?.textContent).toBe("搜索");
    expect(host.querySelector("table")).toBeNull();
    expect(host.querySelector(".settings-account-hub")).toBeNull();
    host.querySelector<HTMLElement>(".account-summary-card")!.click();
    expect(onEdit).toHaveBeenCalledWith("1");

    vi.mocked(pagePlatformAccounts).mockImplementation(async (query) => query.query
      ? { records: [], totalCount: 0 } : { records: [account], totalCount: 1 });
    const input = host.querySelector<HTMLInputElement>('.settings-account-search input')!;
    input.value = "无匹配";
    input.dispatchEvent(new Event("input", { bubbles: true }));
    await vi.advanceTimersByTimeAsync(300); await flush();
    expect(host.textContent).toContain("没有匹配的账号");
    expect(host.querySelector(".settings-account-search-area")).not.toBeNull();
    expect(host.querySelector(".settings-account-hub")).toBeNull();

    vi.mocked(pagePlatformAccounts).mockResolvedValue({ records: [], totalCount: 0 });
    props.accountListRevision++;
    await flush();
    expect(host.querySelector(".settings-account-hub")).not.toBeNull();
    expect(host.querySelector(".settings-account-search-area")).toBeNull();
  });

  it("keeps account search when only another platform has accounts", async () => {
    vi.mocked(pagePlatformAccounts).mockImplementation(async (query) => query.platformKey
      ? { records: [], totalCount: 0 } : { records: [account], totalCount: 1 });
    const { host } = await mountView("linkedin");
    expect(host.querySelector(".settings-account-search-area")).not.toBeNull();
    expect(host.querySelector(".settings-account-hub")).toBeNull();
  });

  it("平台内新增直接进入该平台表单，搜索区只保留关键词且使用渐变按钮", async () => {
    vi.mocked(pagePlatformAccounts).mockResolvedValue({ records: [account], totalCount: 1 });
    const { host, onSelect } = await mountView("linkedin");
    expect(host.querySelector(".settings-account-toolbar-title")?.textContent?.trim()).toBe("LinkedIn");
    expect(host.querySelector('[aria-label="筛选账号领域"]')).toBeNull();
    expect(host.querySelector('[aria-label="筛选目标受众"]')).toBeNull();
    expect(host.querySelector('[aria-label="筛选连接状态"]')).toBeNull();
    expect(host.querySelector(".settings-account-search-button")?.classList.contains("app-button-primary-gradient")).toBe(true);
    expect(host.querySelector('[aria-label="更多账号操作"]')).toBeNull();
    expect(host.querySelector('.settings-account-card-foot')).toBeNull();
    const card = host.querySelector('.account-summary-card')!;
    expect(card.textContent).not.toContain("未连接");
    expect(card.querySelector('.settings-account-watermark')).not.toBeNull();
    expect(card.querySelector('.settings-account-content-types .bg-violet-50')).not.toBeNull();
    expect(host.textContent).not.toContain("高级筛选");
    host.querySelector<HTMLButtonElement>(".settings-account-add-button")!.click();
    await flush();
    expect(onSelect).toHaveBeenCalledWith("linkedin");
    expect(document.querySelector('[role="dialog"]')).toBeNull();
  });
  it("全部平台的添加账号才打开平台选择器", async () => {
    vi.mocked(pagePlatformAccounts).mockResolvedValue({ records: [account], totalCount: 1 });
    const { host, onSelect } = await mountView();
    host.querySelector<HTMLButtonElement>(".settings-account-add-button")!.click();
    await flush();
    expect(onSelect).not.toHaveBeenCalled();
    expect(document.querySelector('[role="dialog"] .account-platform-choice')).not.toBeNull();
  });

  it("shows platform logos without allowing a read-only member to add accounts", async () => {
    const { host, onSelect } = await mountView("all", false);
    const choice = host.querySelector<HTMLButtonElement>('.account-platform-choice[title="LinkedIn"]')!;
    expect(choice.disabled).toBe(true);
    choice.click();
    await flush();
    expect(onSelect).not.toHaveBeenCalled();
  });

  it("shows retry instead of treating a failed account query as an empty workspace", async () => {
    vi.mocked(pagePlatformAccounts).mockRejectedValue(new Error("账号读取失败"));
    const { host } = await mountView();
    expect(host.textContent).toContain("重新读取账号");
    expect(host.querySelector(".settings-account-hub")).toBeNull();
  });
});
