import { createApp, h } from "vue";
import { afterEach, describe, expect, it } from "vitest";

import AppHeader from "./AppHeader.vue";
import AppSidebar from "./AppSidebar.vue";
import { createPinia } from "pinia";

const mountedApps: Array<ReturnType<typeof createApp>> = [];
const mountedHosts: HTMLElement[] = [];

function mountShell(managementConsoleActive: boolean, showWorkspaceSwitch = true) {
  const host = document.createElement("div");
  document.body.appendChild(host);
  const switched: number[] = [];
  const app = createApp({
    render: () => [h(AppHeader), h(AppSidebar, {
      managementConsoleActive,
      showWorkspaceSwitch,
      onSwitchWorkspaceMode: () => switched.push(1),
    })],
  });
  app.use(createPinia());
  app.mount(host);
  mountedApps.push(app);
  mountedHosts.push(host);
  return { host, switched };
}

afterEach(() => {
  mountedApps.splice(0).forEach((app) => app.unmount());
  mountedHosts.splice(0).forEach((host) => host.remove());
});

describe("Workspace navigation", () => {
  it("shows the management console entry in the frontend", () => {
    const { host, switched } = mountShell(false);
    expect(host.querySelector(".studio-header")?.textContent).not.toContain("管理台");
    const button = Array.from(host.querySelectorAll<HTMLButtonElement>('[aria-label="主导航"] button'))
      .find((item) => item.textContent?.includes("管理台"));

    expect(button).toBeTruthy();
    button?.click();
    expect(switched).toHaveLength(1);
  });

  it("shows the frontend return entry in the management console", () => {
    const { host } = mountShell(true);

    expect(host.textContent).toContain("返回前台");
    expect(host.textContent).not.toContain("管理台");
  });

  it("hides the switch for non-admin sessions", () => {
    const { host } = mountShell(false, false);

    expect(host.textContent).not.toContain("管理台");
    expect(host.textContent).not.toContain("返回前台");
  });
});
