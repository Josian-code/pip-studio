import { createApp, h, nextTick, ref, type App } from "vue";
import { createPinia } from "pinia";
import { afterEach, describe, expect, it, vi } from "vitest";
import { gsap } from "gsap";
import { pageWorkspacePlatforms } from "../api/account-directory.api";
import AccountPlatformPicker from "./AccountPlatformPicker.vue";

vi.mock("../api/account-directory.api", () => ({ pageWorkspacePlatforms: vi.fn() }));
vi.mock("gsap", () => ({ gsap: { to: vi.fn(), killTweensOf: vi.fn() } }));
const reducedMotion = ref("no-preference");
vi.mock("@vueuse/core", async (original) => ({
  ...(await original<typeof import("@vueuse/core")>()),
  usePreferredReducedMotion: () => reducedMotion,
}));
let app: App | undefined;

const selected = vi.fn();

async function flush() {
  await Promise.resolve(); await nextTick(); await nextTick();
}

async function mountPicker(readonly = false) {
  vi.mocked(pageWorkspacePlatforms).mockResolvedValue({ records: [
    { platformKey: "wechat_mp", name: "微信公众号", catalogAvailable: true, status: "active", accountCount: 0,
      allowAddAccount: true, allowPrepare: false, allowSubmit: false },
    { platformKey: "linkedin", name: "LinkedIn", catalogAvailable: true, status: "active", accountCount: 0,
      allowAddAccount: true, allowPrepare: false, allowSubmit: false },
    { platformKey: "server_only", name: "后台新增平台", catalogAvailable: true, status: "active", accountCount: 0,
      allowAddAccount: true, allowPrepare: false, allowSubmit: false },
  ], totalCount: 3 });
  const host = document.createElement("div");
  document.body.appendChild(host);
  app = createApp({ render: () => h(AccountPlatformPicker, { workspaceId: "10", visible: true, readonly, onSelect: selected }) });
  app.use(createPinia());
  app.mount(host);
  await Promise.resolve(); await nextTick(); await nextTick();
  return host;
}

function hover(button: HTMLElement, type: "pointerenter" | "pointerleave", pointerType = "mouse") {
  const event = new MouseEvent(type);
  Object.defineProperty(event, "pointerType", { value: pointerType });
  button.dispatchEvent(event);
}

afterEach(() => {
  app?.unmount(); app = undefined;
  document.body.innerHTML = "";
  reducedMotion.value = "no-preference";
  vi.useRealTimers(); vi.clearAllMocks();
});

describe("平台入口搜索和悬浮动效", () => {
  it("uses backend names and order, including server-only entries, and searches the backend", async () => {
    const host = await mountPicker();
    expect([...host.querySelectorAll(".account-platform-choice strong")].map((node) => node.textContent))
      .toEqual(["微信公众号", "LinkedIn", "后台新增平台"]);
    expect(host.querySelectorAll(".account-platform-choice")).toHaveLength(3);
    expect(host.querySelector(".account-platform-group-label")).toBeNull();
    expect(host.querySelector('button[type="submit"]')?.classList.contains("app-button-primary-gradient")).toBe(true);
    expect(pageWorkspacePlatforms).toHaveBeenCalledWith(expect.objectContaining({ onlyMine: false, size: 100, page: 1 }), expect.any(AbortSignal));
    vi.mocked(pageWorkspacePlatforms).mockResolvedValue({ records: [], totalCount: 0 });
    const input = host.querySelector<HTMLInputElement>("input")!;
    input.value = "公众号";
    input.dispatchEvent(new Event("input", { bubbles: true }));
    await nextTick();
    host.querySelector<HTMLButtonElement>('button[type="submit"]')!.click();
    await flush();
    expect(pageWorkspacePlatforms).toHaveBeenLastCalledWith(expect.objectContaining({ query: "公众号", page: 1 }), expect.any(AbortSignal));
    expect(host.textContent).toContain("没有匹配的平台");
  });

  it("checks the selected platform in the current workspace before allowing account creation", async () => {
    const host = await mountPicker();
    host.querySelector<HTMLButtonElement>(".account-platform-choice")!.click();
    await flush();
    expect(pageWorkspacePlatforms).toHaveBeenLastCalledWith(expect.objectContaining({
      workspaceId: "10", platformKey: "wechat_mp", onlyMine: false, size: 1,
    }), expect.any(AbortSignal));
    expect(selected).toHaveBeenCalledWith(expect.objectContaining({ platformKey: "wechat_mp" }));
  });

  it("keeps unconfigured platforms visible and explains why an account cannot be added", async () => {
    const host = await mountPicker();
    vi.mocked(pageWorkspacePlatforms).mockResolvedValue({ records: [], totalCount: 0 });
    host.querySelector<HTMLButtonElement>('button[title="后台新增平台"]')!.click();
    await flush();
    expect(host.textContent).toContain("后台新增平台尚未配置，暂不可新增账号");
    expect(selected).not.toHaveBeenCalled();
    expect(host.querySelectorAll(".account-platform-choice")).toHaveLength(3);
  });

  it("preserves server-side disabled-platform gates", async () => {
    const host = await mountPicker();
    vi.mocked(pageWorkspacePlatforms).mockResolvedValue({ records: [{
      platformKey: "wechat_mp", name: "微信公众号", catalogAvailable: true, status: "disabled", accountCount: 0,
      allowAddAccount: false, allowPrepare: false, allowSubmit: false,
    }], totalCount: 1 });
    host.querySelector<HTMLButtonElement>(".account-platform-choice")!.click();
    await flush();
    await flush();
    expect(host.textContent).toContain("平台已停用");
    expect(selected).not.toHaveBeenCalled();
  });

  it("magnifies only the hovered logo and restores it without animating other logos", async () => {
    const host = await mountPicker();
    const grid = host.querySelector<HTMLElement>(".account-platform-picker-grid")!;
    const buttons = [...grid.querySelectorAll<HTMLButtonElement>("button")];
    const firstLogo = buttons[0]!.querySelector(".platform-logo-vue");
    const secondLogo = buttons[1]!.querySelector(".platform-logo-vue");
    hover(buttons[0]!, "pointerenter");
    expect(gsap.to).toHaveBeenCalledExactlyOnceWith(firstLogo, expect.objectContaining({ scale: 1.45, y: -12 }));
    hover(buttons[0]!, "pointerleave");
    expect(gsap.to).toHaveBeenLastCalledWith(firstLogo, expect.objectContaining({ scale: 1, y: 0 }));
    expect(gsap.to).toHaveBeenCalledTimes(2);

    vi.mocked(gsap.to).mockClear();
    hover(buttons[1]!, "pointerenter");
    expect(gsap.to).toHaveBeenCalledExactlyOnceWith(secondLogo, expect.objectContaining({ scale: 1.45, y: -12 }));
    hover(buttons[1]!, "pointerleave");
    expect(gsap.to).toHaveBeenLastCalledWith(secondLogo, expect.objectContaining({ scale: 1, y: 0 }));
    expect(gsap.to).toHaveBeenCalledTimes(2);

    vi.mocked(gsap.to).mockClear();
    grid.dispatchEvent(new MouseEvent("pointermove", { bubbles: true }));
    buttons[0]!.dispatchEvent(new FocusEvent("focus"));
    expect(gsap.to).not.toHaveBeenCalled();
    vi.mocked(gsap.killTweensOf).mockClear();
    app!.unmount(); app = undefined;
    expect(gsap.killTweensOf).toHaveBeenCalled();
  });

  it("keeps logos static when reduced motion is requested", async () => {
    reducedMotion.value = "reduce";
    const host = await mountPicker();
    const button = host.querySelector<HTMLButtonElement>(".account-platform-choice")!;
    hover(button, "pointerenter");
    hover(button, "pointerleave");
    expect(gsap.to).not.toHaveBeenCalled();
  });

  it("does not magnify disabled logos or respond to touch", async () => {
    const host = await mountPicker(true);
    const button = host.querySelector<HTMLButtonElement>(".account-platform-choice")!;
    hover(button, "pointerenter");
    expect(gsap.to).not.toHaveBeenCalled();
    app!.unmount(); app = undefined;
    const enabledHost = await mountPicker();
    hover(enabledHost.querySelector<HTMLButtonElement>(".account-platform-choice")!, "pointerenter", "touch");
    expect(gsap.to).not.toHaveBeenCalled();
  });
});

it("公众号直接进入账号配置，不弹出三种模式选择", async () => {
  const host = await mountPicker();
  expect(host.querySelector('button[title="贴图号"]')).toBeNull();
  expect(host.querySelector('button[title="微信视频号"]')).toBeNull();
  host.querySelector<HTMLButtonElement>('button[title="微信公众号"]')!.click();
  await flush();
  expect(document.querySelector('[role="dialog"]')).toBeNull();
  expect(selected).toHaveBeenCalledExactlyOnceWith(expect.objectContaining({ platformKey: "wechat_mp" }));
});
