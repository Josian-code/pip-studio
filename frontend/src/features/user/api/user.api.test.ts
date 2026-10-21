import { beforeEach, describe, expect, it, vi } from "vitest";

import { clearAuthToken, readAuthToken, saveAuthToken } from "@/shared/api/auth-token";
import { apiGet, apiPostJson } from "@/shared/api/request";
import { md5 } from "@/shared/lib/crypto/md5";

import { authenticateAccount, getSession, login, logout, register, updateProfile } from "./user.api";

vi.mock("@/shared/api/request", () => ({
  apiGet: vi.fn(),
  apiPostJson: vi.fn().mockResolvedValue({ ok: true }),
}));
vi.mock("@/shared/api/auth-token", () => ({
  clearAuthToken: vi.fn(),
  readAuthToken: vi.fn(() => null),
  saveAuthToken: vi.fn(),
}));

const postJsonMock = vi.mocked(apiPostJson);
const getMock = vi.mocked(apiGet);
const clearAuthTokenMock = vi.mocked(clearAuthToken);
const saveAuthTokenMock = vi.mocked(saveAuthToken);

describe("user.api", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    vi.mocked(readAuthToken).mockReturnValue(null);
  });

  it("hashes login password with md5 before sending", async () => {
    await login({ name: "creator", password: "Password1!" });

    expect(postJsonMock).toHaveBeenCalledWith("/user/auth/login", {
      name: "creator",
      password: md5("Password1!"),
    });
  });

  it("stores login token returned by backend", async () => {
    postJsonMock.mockResolvedValueOnce({
      ok: true,
      tokenName: "pip_studio_token",
      tokenValue: "token-123",
    });

    await login({ name: "creator", password: "Password1!" });

    expect(saveAuthTokenMock).toHaveBeenCalledWith("pip_studio_token", "token-123");
  });

  it("authenticates an additional account without replacing the active token", async () => {
    postJsonMock.mockResolvedValueOnce({
      ok: true,
      tokenName: "pip_studio_token",
      tokenValue: "token-extra",
    });

    await authenticateAccount({ name: "extra", password: "Password1!" });

    expect(postJsonMock).toHaveBeenCalledWith("/user/auth/login", {
      name: "extra",
      password: md5("Password1!"),
    });
    expect(saveAuthTokenMock).not.toHaveBeenCalled();
  });

  it("clears local login token after logout succeeds", async () => {
    await logout();

    expect(postJsonMock).toHaveBeenCalledWith("/user/auth/logout", {});
    expect(clearAuthTokenMock).toHaveBeenCalledTimes(1);
  });

  it("clears stale local login token when session is anonymous", async () => {
    vi.mocked(readAuthToken).mockReturnValue({ tokenName: "pip_studio_token", tokenValue: "expired-token" });
    getMock.mockResolvedValueOnce({
      activePlatformAccount: null,
      authenticated: false,
      platformAccounts: [],
      user: null,
    });

    await getSession();

    expect(clearAuthTokenMock).toHaveBeenCalledTimes(1);
  });

  it("keeps a newly logged-in token when an earlier anonymous session request finishes", async () => {
    let finishSession!: (value: unknown) => void;
    getMock.mockImplementationOnce(
      () =>
        new Promise((resolve) => {
          finishSession = resolve;
        })
    );

    const pendingSession = getSession();
    vi.mocked(readAuthToken).mockReturnValue({ tokenName: "pip_studio_token", tokenValue: "new-token" });
    finishSession({ authenticated: false, user: null, platformAccounts: [] });
    await pendingSession;

    expect(clearAuthTokenMock).not.toHaveBeenCalled();
  });

  it("hashes register password with md5 before sending", async () => {
    await register({ name: "creator@example.com", password: "Password1!" });

    expect(postJsonMock).toHaveBeenCalledWith("/user/auth/register", {
      name: "creator@example.com",
      password: md5("Password1!"),
    });
  });

  it("hashes profile password before sending", async () => {
    await updateProfile({ password: "NewPassword1!" });

    expect(postJsonMock).toHaveBeenCalledWith("/user/profile", {
      password: md5("NewPassword1!"),
    });
  });
});
