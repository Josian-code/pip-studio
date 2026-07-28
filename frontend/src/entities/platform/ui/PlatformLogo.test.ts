import { createApp, h } from "vue";
import { describe, expect, it } from "vitest";
import type { PlatformEntry } from "../model/platform.types";
import PlatformLogo from "./PlatformLogo.vue";

const entry: PlatformEntry = {
  key: "test",
  label: "测试平台",
  mark: "测",
  tone: "other",
  description: "测试平台",
};

describe("PlatformLogo", () => {
  it("uses the bundled default logo instead of the platform abbreviation", () => {
    const host = document.createElement("div");
    const app = createApp({
      render: () => h(PlatformLogo, { entry }),
    });
    document.body.appendChild(host);
    app.mount(host);

    expect(host.querySelector("img")?.getAttribute("src"))
      .toBe("/assets/images/platform-logos/platform-default.svg");
    expect(host.textContent).toBe("");
    app.unmount();
  });

  it("switches to the bundled default logo when the configured image fails", async () => {
    const host = document.createElement("div");
    const app = createApp({
      render: () => h(PlatformLogo, {
        entry: {
          ...entry,
          logoSrc: "catalog/missing.png",
        },
      }),
    });
    document.body.appendChild(host);
    app.mount(host);

    const primaryImage = host.querySelector("img");
    expect(primaryImage?.getAttribute("src"))
      .toBe("/assets/images/platform-logos/catalog/missing.png");
    primaryImage?.dispatchEvent(new Event("error"));
    await Promise.resolve();

    expect(host.querySelector("img")?.getAttribute("src"))
      .toBe("/assets/images/platform-logos/platform-default.svg");
    expect(host.textContent).toBe("");
    app.unmount();
  });

  it("keeps a database relative asset path without adding the logo directory twice", () => {
    const host = document.createElement("div");
    const app = createApp({
      render: () => h(PlatformLogo, {
        entry: {
          ...entry,
          logoSrc: "assets/images/platform-logos/catalog/guokr.com-8d101f883e53.png",
        },
      }),
    });
    document.body.appendChild(host);
    app.mount(host);

    expect(host.querySelector("img")?.getAttribute("src"))
      .toBe("/assets/images/platform-logos/catalog/guokr.com-8d101f883e53.png");
    app.unmount();
  });
});
