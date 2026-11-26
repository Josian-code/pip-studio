import { createApp, h } from "vue";
import { afterEach, describe, expect, it } from "vitest";

import PlatformAvatar from "./PlatformAvatar.vue";

describe("PlatformAvatar", () => {
  afterEach(() => {
    document.body.innerHTML = "";
  });

  it("resolves bundled platform assets under the application base path", () => {
    const host = document.createElement("div");
    const app = createApp({
      render: () => h(PlatformAvatar, {
        name: "微博",
        src: "assets/images/platform-logos/weibo.png",
      }),
    });
    document.body.appendChild(host);
    app.mount(host);

    expect(host.querySelector("img")?.getAttribute("src"))
      .toBe("/assets/images/platform-logos/weibo.png");
    app.unmount();
  });

  it("uses the subscription icon when the catalog provides a placeholder", () => {
    const host = document.createElement("div");
    const app = createApp({
      render: () => h(PlatformAvatar, { name: "微博", src: "assets/images/platform-logos/platform-default.svg" }),
    });
    document.body.appendChild(host);
    app.mount(host);

    expect(host.querySelector("img")).toBeNull();
    expect(host.querySelector("svg")).not.toBeNull();
    expect(host.textContent).toBe("");
    app.unmount();
  });

  it("tries the platform after the channel icon fails, then uses the subscription icon", async () => {
    const host = document.createElement("div");
    const app = createApp({
      render: () => h(PlatformAvatar, {
        name: "微博",
        src: "assets/images/platform-logos/missing.png",
        fallbackSrc: "platform-logos/weibo.png",
      }),
    });
    document.body.appendChild(host);
    app.mount(host);

    const primaryImage = host.querySelector("img");
    expect(primaryImage?.getAttribute("src"))
      .toBe("/assets/images/platform-logos/missing.png");
    primaryImage?.dispatchEvent(new Event("error"));
    await Promise.resolve();

    expect(host.querySelector("img")?.getAttribute("src")).toBe("/assets/images/platform-logos/weibo.png");
    host.querySelector("img")?.dispatchEvent(new Event("error"));
    await Promise.resolve();
    expect(host.querySelector("img")).toBeNull();
    expect(host.querySelector("svg")).not.toBeNull();
    expect(host.textContent).toBe("");
    app.unmount();
  });
});
