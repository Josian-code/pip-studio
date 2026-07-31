import { describe, expect, it } from "vitest";

import { resolveShellNavGroups } from "./navigation";

describe("shell navigation", () => {
  it("uses workspace navigation for global admin users while the management console is being rebuilt", () => {
    const groups = resolveShellNavGroups({
      authenticated: true,
      user: {
        role: "admin",
      },
    });

    expect(groups.flatMap((group) => group.items).map((item) => item.path)).toContain("/ideas");
    expect(groups.flatMap((group) => group.items).map((item) => item.path)).not.toContain("/admin/inspiration/news");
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
});
