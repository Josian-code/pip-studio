import { createApp, h } from "vue";
import { afterEach, describe, expect, it } from "vitest";

import AppWorkspaceLoading from "./AppWorkspaceLoading.vue";

describe("AppWorkspaceLoading", () => {
  afterEach(() => {
    document.body.innerHTML = "";
  });

  it("keeps an accessible loading state without visible animation", () => {
    const host = document.createElement("div");
    const app = createApp({
      render: () => h(AppWorkspaceLoading),
    });
    document.body.appendChild(host);
    app.mount(host);

    expect(host.querySelectorAll('[role="status"]')).toHaveLength(1);
    expect(host.querySelector('[aria-label="工作区加载中"]')).not.toBeNull();
    expect(host.querySelectorAll("svg")).toHaveLength(0);
    expect(host.querySelectorAll(".animate-spin, .animate-pulse")).toHaveLength(0);
    expect(host.querySelector(".app-workspace-loading-label")?.textContent).toBe("工作区加载中");

    app.unmount();
  });

  it("supports a compact content-region loading state", () => {
    const host = document.createElement("div");
    const app = createApp({
      render: () => h(AppWorkspaceLoading, { compact: true }),
    });
    document.body.appendChild(host);
    app.mount(host);

    expect(host.querySelector(".app-workspace-loading")?.classList.contains("is-compact")).toBe(true);

    app.unmount();
  });
});
