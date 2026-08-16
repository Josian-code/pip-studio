import { describe, expect, it } from "vitest";

import { resolveShellNavGroups } from "./navigation";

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
