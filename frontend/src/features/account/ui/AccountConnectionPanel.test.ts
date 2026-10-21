import { createApp, h, type App } from "vue";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import AccountConnectionPanel from "./AccountConnectionPanel.vue";

const api = vi.hoisted(() => ({ state: vi.fn(), options: vi.fn(), prepare: vi.fn(), command: vi.fn() }));
vi.mock("../api", async (original) => ({ ...await original<typeof import("../api")>(),
  getAccountConnectionState: api.state, getAccountConnectionOptions: api.options, prepareAccountConnection: api.prepare,
}));
vi.mock("@/features/execution/command", async (original) => ({ ...await original<typeof import("@/features/execution/command")>(),
  getCommandDetail: api.command,
}));
let app: App;
let host: HTMLDivElement;
const state = (configured: boolean) => ({
  account: { id: "7", workspaceId: "1", externalAccountId: configured ? "wx-fixture" : "", credentialConfigured: configured,
    authStatus: configured ? "configured" : "unconfigured", identityVersion: 1, authVersion: 1 },
  credential: { canReadEncrypted: configured, storageStatus: configured ? "encrypted" : "missing", credentialVersion: configured ? "1" : null },
  connectionSupported: true, manualSecretSupported: true, verifiedAt: null, credentialCurrentlyValid: false,
  productDescription: { displayName: "微信公众号", identityLabel: "AppID", secretLabel: "AppSecret", supportedOperations: ["verify", "refresh"],
    verificationMeaning: "检测参数是否有效，不发送作品。" },
});
async function mount(configured: boolean) {
  api.state.mockResolvedValue(state(configured));
  api.options.mockResolvedValue({ records: [], totalCount: 0 });
  host = document.body.appendChild(document.createElement("div"));
  app = createApp({ render: () => h(AccountConnectionPanel, { workspaceId: "1", accountId: "7",
    reportedIdentity: configured ? "wx-fixture" : "", parametersManaged: true }) });
  app.component("RouterLink", { render: () => null });
  app.mount(host);
  await vi.waitFor(() => expect(host.textContent).toContain("检测连接"));
}
beforeEach(() => { vi.clearAllMocks(); sessionStorage.clear(); });
afterEach(() => { app?.unmount(); document.body.innerHTML = ""; });

it("缺少参数时保留检测入口并说明原因，不显示模糊连接状态", async () => {
  await mount(false);
  const button = [...host.querySelectorAll("button")].find((item) => item.textContent?.trim() === "检测连接")!;
  expect(button.disabled).toBe(true);
  expect(host.textContent).toContain("请先填写并保存AppID和AppSecret");
  expect(host.textContent).not.toContain("尚未检查");
  expect(host.textContent).not.toContain("查看连接详情");
  button.click();
  expect(api.prepare).not.toHaveBeenCalled();
});

it("保存参数后检测仍走原确认流程，参数不会因页面加载而发送", async () => {
  api.prepare.mockResolvedValue({ commandId: "9", accountId: "7", operation: "verify", status: "awaitingConfirmation", target: null });
  api.command.mockResolvedValue({ command: { commandId: "9", status: "awaitingConfirmation" } });
  await mount(true);
  expect(host.textContent).toContain("参数已保存，可以检测是否有效");
  expect(api.prepare).not.toHaveBeenCalled();
  [...host.querySelectorAll("button")].find((item) => item.textContent?.trim() === "检测连接")!.click();
  await vi.waitFor(() => expect(api.prepare).toHaveBeenCalledWith(expect.objectContaining({ accountId: "7", workspaceId: "1", operation: "verify" })));
  await vi.waitFor(() => expect(document.querySelector('[role="dialog"]')?.textContent).toContain("确认检查"));
});
