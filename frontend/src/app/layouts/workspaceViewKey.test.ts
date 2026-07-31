import { describe, expect, it } from "vitest";

import { workspaceViewKey } from "./workspaceViewKey";

describe("workspaceViewKey", () => {
  it("keeps one page instance across query changes", () => {
    expect(
      workspaceViewKey({
        fullPath: "/settings?section=models&modelType=llm",
        name: "Settings",
        path: "/settings",
      })
    ).toBe(
      workspaceViewKey({
        fullPath: "/settings?section=accounts&accountId=12",
        name: "Settings",
        path: "/settings",
      })
    );
  });

  it("changes the page instance when the route record changes", () => {
    expect(
      workspaceViewKey({
        fullPath: "/ideas?type=hotlist",
        name: "Ideas",
        path: "/ideas",
      })
    ).not.toBe(
      workspaceViewKey({
        fullPath: "/ideas/discover?type=article",
        name: "IdeasDiscover",
        path: "/ideas/discover",
      })
    );
  });

  it("uses the path as the identity for unnamed routes", () => {
    expect(
      workspaceViewKey({
        fullPath: "/custom?tab=one",
        path: "/custom",
      })
    ).toBe(
      workspaceViewKey({
        fullPath: "/custom?tab=two",
        path: "/custom",
      })
    );
  });
});
