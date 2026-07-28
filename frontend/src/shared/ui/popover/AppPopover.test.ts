import { createApp, h, nextTick, type App } from "vue";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

import AppPopover from "./AppPopover.vue";

interface MountedPopover {
  app: App;
  host: HTMLDivElement;
}

describe("AppPopover", () => {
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

  it("opens click-triggered content from the trigger", async () => {
    const { app, host } = mountPopover("click");

    try {
      expect(document.body.textContent).not.toContain("点击内容");

      host.querySelector<HTMLButtonElement>(".popover-trigger")?.click();
      await nextTick();
      await new Promise((resolve) => window.setTimeout(resolve, 0));

      expect(document.body.textContent).toContain("点击内容");
    } finally {
      app.unmount();
    }
  });

  it("keeps hover-triggered content behavior", async () => {
    const { app, host } = mountPopover("hover");

    try {
      host.querySelector<HTMLButtonElement>(".popover-trigger")?.dispatchEvent(
        new MouseEvent("mouseenter", { bubbles: true })
      );
      await nextTick();
      await new Promise((resolve) => window.setTimeout(resolve, 0));

      expect(document.body.textContent).toContain("hover 内容");
    } finally {
      app.unmount();
    }
  });
});

function mountPopover(trigger: "click" | "hover"): MountedPopover {
  const host = document.createElement("div");
  const app = createApp({
    render: () =>
      h(
        AppPopover,
        { trigger },
        {
          default: () => h("button", { class: "popover-trigger", type: "button" }, "打开"),
          content: () => (trigger === "click" ? "点击内容" : "hover 内容"),
        }
      ),
  });

  document.body.appendChild(host);
  app.mount(host);

  return { app, host };
}
