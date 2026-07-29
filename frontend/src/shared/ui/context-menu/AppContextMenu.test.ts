import { createApp, h, nextTick, type App } from "vue";
import { FolderInput, Trash2 } from "lucide-vue-next";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

import AppContextMenu from "./AppContextMenu.vue";

interface MountedContextMenu {
  app: App;
  host: HTMLDivElement;
  selected: string[];
}

describe("AppContextMenu", () => {
  beforeEach(() => {
    class ResizeObserverStub {
      disconnect() {}
      observe() {}
      unobserve() {}
    }

    vi.stubGlobal("ResizeObserver", ResizeObserverStub);
  });

  afterEach(() => {
    document.body.innerHTML = "";
    vi.unstubAllGlobals();
  });

  it("opens from the native contextmenu gesture and emits the selected action", async () => {
    const { app, host, selected } = mountContextMenu();

    try {
      host.querySelector<HTMLButtonElement>(".context-trigger")?.dispatchEvent(
        new MouseEvent("contextmenu", {
          bubbles: true,
          clientX: 24,
          clientY: 32,
        })
      );
      await nextTick();
      await new Promise((resolve) => window.setTimeout(resolve, 0));

      expect(document.body.textContent).toContain("移动分类");
      expect(document.body.textContent).toContain("取消订阅");

      const moveItem = Array.from(document.body.querySelectorAll<HTMLElement>("[role='menuitem']")).find((item) =>
        item.textContent?.includes("移动分类")
      );
      moveItem?.click();
      await nextTick();

      expect(selected).toEqual(["move"]);
    } finally {
      app.unmount();
    }
  });
});

function mountContextMenu(): MountedContextMenu {
  const host = document.createElement("div");
  const selected: string[] = [];
  const app = createApp({
    render: () =>
      h(
        AppContextMenu,
        {
          items: [
            { key: "move", label: "移动分类", icon: FolderInput },
            { key: "cancel", label: "取消订阅", icon: Trash2, danger: true },
          ],
          onSelect: (key: string) => selected.push(key),
        },
        {
          default: () => h("button", { class: "context-trigger", type: "button" }, "订阅频道"),
        }
      ),
  });

  document.body.appendChild(host);
  app.mount(host);

  return { app, host, selected };
}
