import { describe, expect, it } from "vitest";

import { resolveShellNavGroups } from "./navigation";

describe("shell navigation", () => {
  it("shows only the inspiration management entry for global admin users", () => {
    const groups = resolveShellNavGroups({
      authenticated: true,
      user: {
        role: "admin",
      },
    });

    expect(groups).toHaveLength(1);
    expect(groups.flatMap((group) => group.items).map((item) => ({
      key: item.key,
      label: item.label,
      path: item.path,
    }))).toEqual([
      {
        key: "/admin",
        label: "灵感",
        path: "/admin/inspiration/news/overview",
      },
    ]);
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
    const groups = resolveShellNavGroups({
      authenticated: true,
      user: {
        role: "admin",
      },
    }, "/ideas");

    expect(groups.flatMap((group) => group.items).map((item) => item.path)).toContain("/ideas");
    expect(groups.flatMap((group) => group.items).map((item) => item.path)).not.toContain("/admin");
  });
});
