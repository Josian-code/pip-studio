import { createApp, h } from "vue";
import { describe, expect, it } from "vitest";

import { navGroups, resolveShellNavGroups } from "./navigation";

describe("shell navigation", () => {
  it("keeps the C-end navigation separate from the route-scoped admin shell", () => {
    const groups = resolveShellNavGroups({
      authenticated: true,
      user: {
        role: "admin",
      },
    });

    expect(groups.flatMap((group) => group.items).map((item) => item.path)).toContain("/ideas");
    expect(groups.flatMap((group) => group.items).map((item) => item.path)).not.toContain("/admin");
  });

  it("keeps the normal workspace navigation for regular users", () => {
    const groups = resolveShellNavGroups({
      authenticated: true,
      user: {
        role: "user",
      },
    });

    expect(groups.flatMap((group) => group.items).map((item) => item.path)).toContain("/ideas");
    expect(groups.flatMap((group) => group.items).map((item) => item.path)).not.toContain("/admin");
  });

  it("restores the normal workspace navigation when an admin returns to the frontend", () => {
    const groups = resolveShellNavGroups(
      {
        authenticated: true,
        user: {
          role: "admin",
        },
      },
      "/ideas"
    );

    expect(groups.flatMap((group) => group.items).map((item) => item.path)).toContain("/ideas");
    expect(groups.flatMap((group) => group.items).map((item) => item.path)).not.toContain("/admin");
  });

  it("uses matching rounded Heroicons for normal and active states", () => {
    const items = navGroups.flatMap((group) => group.items);
    const host = document.createElement("div");
    const app = createApp({
      render: () =>
        h("div", [
          h(
            "div",
            { class: "normal-icons" },
            items.map((item) => h(item.icon))
          ),
          h(
            "div",
            { class: "active-icons" },
            items.map((item) => h(item.activeIcon))
          ),
        ]),
    });

    app.mount(host);

    const normalIcons = Array.from(host.querySelectorAll(".normal-icons svg"));
    const activeIcons = Array.from(host.querySelectorAll(".active-icons svg"));
    expect(normalIcons).toHaveLength(items.length);
    expect(activeIcons).toHaveLength(items.length);
    expect(items.every((item) => item.icon !== item.activeIcon)).toBe(true);
    normalIcons.forEach((icon) => {
      expect(icon.getAttribute("viewBox")).toBe("0 0 24 24");
      expect(icon.getAttribute("fill")).toBe("none");
      expect(icon.getAttribute("stroke")).toBe("currentColor");
      expect(icon.getAttribute("stroke-width")).toBe("1.5");
      expect(icon.querySelector("path")?.getAttribute("stroke-linecap")).toBe("round");
      expect(icon.querySelector("path")?.getAttribute("stroke-linejoin")).toBe("round");
    });
    activeIcons.forEach((icon) => {
      expect(icon.getAttribute("viewBox")).toBe("0 0 24 24");
      expect(icon.getAttribute("fill")).toBe("currentColor");
      expect(icon.hasAttribute("stroke")).toBe(false);
    });

    app.unmount();
  });
});
