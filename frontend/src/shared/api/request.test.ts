import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

import { readAuthToken, saveAuthToken } from "./auth-token";
import { apiGet } from "./request";

describe("request", () => {
  beforeEach(() => {
    localStorage.clear();
  });

  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it("sends localStorage auth token with configured header and omits cookies", async () => {
    const fetchMock = vi.fn().mockResolvedValue(
      new Response(JSON.stringify({ code: 200, message: "成功", data: { ok: true } }), {
        headers: { "Content-Type": "application/json" },
        status: 200,
      })
    );
    vi.stubGlobal("fetch", fetchMock);
    saveAuthToken("pip_studio_token", "token-123");

    await apiGet("/user/session");

    const init = fetchMock.mock.calls[0]?.[1] as RequestInit;
    expect(init.credentials).toBe("omit");
    expect(new Headers(init.headers).get("pip_studio_token")).toBe("token-123");
  });

  it("clears local auth token when backend returns not-login code", async () => {
    const fetchMock = vi.fn().mockResolvedValue(
      new Response(JSON.stringify({ code: 11001, message: "未登录或登录已过期，请重新登录", data: {} }), {
        headers: { "Content-Type": "application/json" },
        status: 200,
      })
    );
    vi.stubGlobal("fetch", fetchMock);
    saveAuthToken("pip_studio_token", "token-123");

    await expect(apiGet("/user/profile")).rejects.toThrow("未登录或登录已过期，请重新登录");

    expect(readAuthToken()).toBeNull();
  });
});
