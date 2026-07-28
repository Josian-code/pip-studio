import { describe, expect, it } from "vitest";

import { resolveShellNavGroups } from "./navigation";

describe("shell navigation", () => {
  it("uses inspiration management navigation for global admin users", () => {
    const groups = resolveShellNavGroups({
      authenticated: true,
      user: {
        role: "admin",
      },
    });

    expect(groups[0]?.label).toBe("管理后台");
    expect(groups.flatMap((group) => group.items).map((item) => item.path)).toEqual(["/admin/inspiration/news"]);
    expect(groups[0]?.items[0]?.label).toBe("灵感管理");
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
