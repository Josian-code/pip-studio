import { createApp, h, nextTick, type App } from "vue";
import { afterEach, expect, it, vi } from "vitest";
import type { PlatformEntry } from "../model/platform.types";
import PlatformGrid from "./PlatformGrid.vue";

let app: App | undefined;
afterEach(() => { app?.unmount(); document.body.innerHTML = ""; });

it("公众号直接选择统一入口，不弹出模式对话框", async () => {
  const host = document.createElement("div");
  document.body.appendChild(host);
  const select = vi.fn();
  const entries: PlatformEntry[] = [{ key: "wechat_mp", label: "微信公众号", mark: "微", tone: "wechat", description: "" }];
  app = createApp({ render: () => h(PlatformGrid, { entries, onSelect: select }) });
  app.mount(host);
  expect([...host.querySelectorAll("strong")].map((node) => node.textContent))
    .toEqual(["微信公众号"]);
  expect(host.querySelectorAll(".platform-grid-vue-item")).toHaveLength(1);
  host.querySelector<HTMLButtonElement>(".platform-grid-vue-item")!.click();
  await nextTick(); await nextTick();
  expect(document.querySelector('[role="dialog"]')).toBeNull();
  expect(select).toHaveBeenCalledExactlyOnceWith(expect.objectContaining({ key: "wechat_mp" }));
});
