import { afterEach, describe, expect, it, vi } from "vitest";
import { accountAvatar, xAvatarHandle } from "./social-avatar";

afterEach(() => vi.unstubAllGlobals());

describe("X subscription avatars", () => {
  it("identifies the same account from a timeline, profile or post", () => {
    for (const url of ["rsshub://twitter/user/AI_Xiaomu", "https://twitter.com/ai_xiaomu/", "https://x.com/AI_Xiaomu/status/123?s=2"]) {
      expect(xAvatarHandle(url)).toBe("ai_xiaomu");
    }
    expect(xAvatarHandle("https://example.com/ai_xiaomu")).toBe("");
  });

  it("shares a single profile lookup between posts by the same author", async () => {
    const avatar = "https://pbs.twimg.com/profile_images/123/photo.jpg";
    const fetcher = vi.fn().mockResolvedValue({ ok: true, json: async () => ({ user: { screen_name: "AI_Xiaomu", avatar_url: avatar } }) });
    vi.stubGlobal("fetch", fetcher);
    expect(await Promise.all([accountAvatar("ai_xiaomu"), accountAvatar("ai_xiaomu")])).toEqual([avatar, avatar]);
    expect(fetcher).toHaveBeenCalledTimes(1);
  });

  it("leaves the platform fallback in place on lookup failure or a mismatched profile", async () => {
    vi.stubGlobal("fetch", vi.fn().mockRejectedValueOnce(new Error("offline")).mockResolvedValueOnce({
      ok: true, json: async () => ({ user: { screen_name: "someone_else", avatar_url: "https://pbs.twimg.com/wrong.jpg" } }),
    }));
    expect(await accountAvatar("offline_user")).toBe("");
    expect(await accountAvatar("missing_user")).toBe("");
  });
});
