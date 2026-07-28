import { describe, expect, it } from "vitest";

import { resolvePortalUserNavSummary } from "./portalSession";

describe("resolvePortalUserNavSummary", () => {
  it("keeps public portal nav in guest state when session is unauthenticated", () => {
    expect(resolvePortalUserNavSummary({ authenticated: false, user: { name: "creator" } })).toEqual({
      accountName: "未登录",
      authenticated: false,
      avatarInitial: "未",
      avatarUrl: "",
    });
  });

  it("uses session user name and avatar for authenticated portal nav", () => {
    expect(
      resolvePortalUserNavSummary({
        authenticated: true,
        user: {
          avatarUrl: "/avatar.png",
          name: "creator@example.com",
        },
      })
    ).toEqual({
      accountName: "creator@example.com",
      authenticated: true,
      avatarInitial: "C",
      avatarUrl: "/avatar.png",
    });
  });

  it("falls back to a generated avatar initial when no avatar is returned", () => {
    expect(
      resolvePortalUserNavSummary({
        authenticated: true,
        user: {
          name: "小明",
        },
      })
    ).toMatchObject({
      accountName: "小明",
      authenticated: true,
      avatarInitial: "小",
      avatarUrl: "",
    });
  });
});
