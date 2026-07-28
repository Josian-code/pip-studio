import { beforeEach, describe, expect, it } from "vitest";

import { AUTH_TOKEN_STORAGE_KEY } from "@/shared/config";

import { clearAuthToken, readAuthAccounts, readAuthToken, saveAuthAccount, saveAuthToken } from "./auth-token";

describe("auth-token", () => {
  beforeEach(() => {
    localStorage.clear();
  });

  it("stores and reads auth token snapshot from localStorage", () => {
    saveAuthToken("pip_studio_token", "token-123");

    expect(JSON.parse(localStorage.getItem(AUTH_TOKEN_STORAGE_KEY) || "{}")).toEqual({
      tokenName: "pip_studio_token",
      tokenValue: "token-123",
    });
    expect(readAuthToken()).toEqual({
      tokenName: "pip_studio_token",
      tokenValue: "token-123",
    });
  });

  it("clears auth token from localStorage", () => {
    saveAuthToken("pip_studio_token", "token-123");
    clearAuthToken();

    expect(readAuthToken()).toBeNull();
  });

  it("stores added login accounts without replacing the active auth token", () => {
    saveAuthToken("pip_studio_token", "current-token");

    saveAuthAccount({
      displayName: "Second User",
      loginName: "second@example.com",
      tokenName: "pip_studio_token",
      tokenValue: "second-token",
      userId: 2,
    });

    expect(readAuthToken()).toEqual({
      tokenName: "pip_studio_token",
      tokenValue: "current-token",
    });
    expect(readAuthAccounts()).toEqual([
      expect.objectContaining({
        displayName: "Second User",
        loginName: "second@example.com",
        tokenName: "pip_studio_token",
        tokenValue: "second-token",
        userId: 2,
      }),
    ]);
  });
});
