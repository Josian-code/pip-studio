import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { createApp, h, nextTick, type App } from "vue";
import { apiGet, apiPostJson } from "@/shared/api/request";
import MemberServiceSettings from "./MemberServiceSettings.vue";
import type { ModelSettingType } from "../config";

vi.mock("@/shared/api/request", () => ({ apiGet: vi.fn(), apiPostJson: vi.fn() }));

describe("个人中心的服务来源", () => {
  let app: App;
  let root: HTMLElement;
  const textChanged = vi.fn();
  const platform = { type: "llm", revision: "", personal: false, configured: true,
    platformModel: "demo", platformStatus: "ready", canManage: true };

  beforeEach(() => {
    vi.resetAllMocks();
    root = document.createElement("div");
    document.body.appendChild(root);
  });
  afterEach(() => {
    app.unmount();
    root.remove();
  });

  async function render(type: ModelSettingType, data: unknown) {
    vi.mocked(apiGet).mockResolvedValue(data);
    app = createApp(() => h(MemberServiceSettings, {
      type, catalog: [], workspaceId: "12", saving: false, onTextModelChanged: textChanged,
    }, { default: () => h("div", "策略与执笔模型库") }));
    app.mount(root);
    await nextTick();
    await vi.waitFor(() => expect(root.querySelector("section")?.getAttribute("aria-busy")).toBe("false"));
  }

  async function click(label: string) {
    const button = Array.from(root.querySelectorAll("button")).find((item) => item.textContent?.trim() === label);
    expect(button).toBeDefined();
    expect(button!.disabled).toBe(false);
    button!.click();
    await nextTick();
    await vi.waitFor(() => expect(root.querySelector("section")?.getAttribute("aria-busy")).toBe("false"));
  }

  it("按当前工作空间切换，保留模型库并在保存成功后更新状态", async () => {
    await render("llm", [platform]);
    expect(root.textContent).toContain("当前使用平台默认");
    expect(root.textContent).not.toContain("策略与执笔模型库");
    vi.mocked(apiPostJson).mockResolvedValueOnce({ ...platform, personal: true, revision: "r1" });
    await click("个人配置");
    expect(apiPostJson).toHaveBeenCalledWith("/ai/memberModels/save", {
      workspaceId: "12", type: "llm", personal: true, clear: false, revision: "",
    });
    expect(root.textContent).toContain("策略与执笔模型库");
    expect(textChanged).toHaveBeenCalledExactlyOnceWith();
    vi.mocked(apiPostJson).mockRejectedValueOnce(new Error("请刷新"));
    await click("平台默认");
    expect(root.textContent).toContain("请刷新");
    expect(root.textContent).toContain("当前使用个人配置");
    expect(textChanged).toHaveBeenCalledTimes(1);
  });

  it("首次填写朱雀密钥时先编辑再启用，切换平台不重传密钥", async () => {
    const item = { ...platform, type: "zhuque", configured: false };
    await render("zhuque", [item]);
    await click("个人配置");
    expect(apiPostJson).not.toHaveBeenCalled();
    const input = root.querySelector("input")!;
    input.value = "sample-key";
    input.dispatchEvent(new Event("input", { bubbles: true }));
    await nextTick();
    vi.mocked(apiPostJson).mockResolvedValueOnce({ ...item, configured: true, personal: true, revision: "r2" });
    await click("保存并启用");
    expect(apiPostJson).toHaveBeenCalledWith("/ai/memberModels/save", expect.objectContaining({ apiKey: "sample-key" }));
    expect(input.value).toBe("");
    expect(textChanged).not.toHaveBeenCalled();
    vi.mocked(apiPostJson).mockResolvedValueOnce({ ...item, configured: true, revision: "r3" });
    await click("平台默认");
    expect(apiPostJson).toHaveBeenLastCalledWith("/ai/memberModels/save", {
      workspaceId: "12", type: "zhuque", personal: false, clear: false, revision: "r2",
    });
  });

  it("连接中心服务时不提交本机代理设置", async () => {
    await render("network", { available: false, enabled: false, host: "", port: 0 });
    expect(root.textContent).toContain("请在本机启动服务");
    expect(root.querySelector("input")).toBeNull();
    expect(apiPostJson).not.toHaveBeenCalled();
  });
});
