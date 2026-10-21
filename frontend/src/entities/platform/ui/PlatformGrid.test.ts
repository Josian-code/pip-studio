import { createApp, h, nextTick, type App } from "vue";
import { afterEach, expect, it, vi } from "vitest";
import { platformPickerEntries } from "../config/platforms";
import PlatformGrid from "./PlatformGrid.vue";

let app: App | undefined;
afterEach(() => { app?.unmount(); document.body.innerHTML = ""; });

it("公众号直接选择统一入口，不弹出模式对话框", async () => {
  const host = document.createElement("div");
  document.body.appendChild(host);
  const select = vi.fn();
  app = createApp({ render: () => h(PlatformGrid, { onSelect: select }) });
  app.mount(host);
  expect([...host.querySelectorAll("strong")].map((node) => node.textContent))
    .toEqual(platformPickerEntries.map((entry) => entry.label));
  expect(host.querySelectorAll(".platform-grid-vue-item")).toHaveLength(41);
  host.querySelector<HTMLButtonElement>(".platform-grid-vue-item")!.click();
  await nextTick(); await nextTick();
  expect(document.querySelector('[role="dialog"]')).toBeNull();
  expect(select).toHaveBeenCalledExactlyOnceWith(expect.objectContaining({ key: "wechat-official", platformKey: "wechat_mp" }));
});
