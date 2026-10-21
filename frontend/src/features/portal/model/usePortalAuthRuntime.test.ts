import { beforeEach, describe, expect, it, vi } from "vitest";

import { authenticateAccount, login, register } from "@/features/user";
import { saveAuthAccount } from "@/shared/api/auth-token";

import { usePortalAuthRuntime } from "./usePortalAuthRuntime";

vi.mock("@/features/user", () => ({
  authenticateAccount: vi.fn(),
  login: vi.fn(),
  register: vi.fn(),
}));
vi.mock("@/shared/api/auth-token", () => ({
  saveAuthAccount: vi.fn(),
}));

const authenticateAccountMock = vi.mocked(authenticateAccount);
const loginMock = vi.mocked(login);
const registerMock = vi.mocked(register);
const saveAuthAccountMock = vi.mocked(saveAuthAccount);

describe("usePortalAuthRuntime", () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  it("switches to login mode with account prefilled after register succeeds", async () => {
    const replaceRoute = vi.fn();
    const refreshShellSession = vi.fn().mockResolvedValue(undefined);
    registerMock.mockResolvedValue({});
    const runtime = usePortalAuthRuntime({
      refreshShellSession,
      replaceRoute,
    });

    runtime.openAuthModal("register");
    runtime.updateAuthField("name", "creator@example.com");
    runtime.updateAuthField("password", "Password1!");
    runtime.updateAuthField("confirmPassword", "Password1!");

    await runtime.submitAuth();

    expect(runtime.errors.name).toBe("");
    expect(registerMock).toHaveBeenCalledWith({ name: "creator@example.com", password: "Password1!" });
    expect(loginMock).not.toHaveBeenCalled();
    expect(refreshShellSession).not.toHaveBeenCalled();
    expect(replaceRoute).not.toHaveBeenCalled();
    expect(runtime.open.value).toBe(true);
    expect(runtime.mode.value).toBe("login");
    expect(runtime.form.name).toBe("creator@example.com");
    expect(runtime.form.password).toBe("");
    expect(runtime.form.confirmPassword).toBe("");
  });

  it.each(["f", "ab", "creator_name"])("logs in existing account %s without applying registration name rules", async (name) => {
    loginMock.mockResolvedValue({ ok: true });
    const runtime = usePortalAuthRuntime();

    runtime.openAuthModal("login");
    runtime.updateAuthField("name", name);
    runtime.updateAuthField("password", "secret");

    await runtime.submitAuth();

    expect(runtime.errors.name).toBe("");
    expect(loginMock).toHaveBeenCalledWith({ name, password: "secret" });
    expect(registerMock).not.toHaveBeenCalled();
  });

  it.each(["", "   "])("rejects an empty login name %j", async (name) => {
    const runtime = usePortalAuthRuntime();
    runtime.openAuthModal("login");
    runtime.updateAuthField("name", name);
    runtime.updateAuthField("password", "secret");

    await runtime.submitAuth();

    expect(runtime.errors.name).toBe("请输入账号。");
    expect(loginMock).not.toHaveBeenCalled();
  });

  it.each(["f", "ab", "has space", "a".repeat(65)])("still rejects invalid registration name %s", async (name) => {
    const runtime = usePortalAuthRuntime();
    runtime.openAuthModal("register");
    runtime.updateAuthField("name", name);
    runtime.updateAuthField("password", "Password1!");
    runtime.updateAuthField("confirmPassword", "Password1!");

    await runtime.submitAuth();

    expect(runtime.errors.name).toContain("账号需 3-64 位");
    expect(registerMock).not.toHaveBeenCalled();
    expect(loginMock).not.toHaveBeenCalled();
  });

  it("routes global admin users to the workspace while the management console is being rebuilt", async () => {
    const replaceRoute = vi.fn();
    const refreshShellSession = vi.fn().mockResolvedValue(undefined);
    loginMock.mockResolvedValue({
      ok: true,
      session: {
        activePlatformAccount: null,
        authenticated: true,
        platformAccounts: [],
        user: {
          id: 1,
          name: "admin",
          role: "admin",
        },
      },
    });
    const runtime = usePortalAuthRuntime({
      refreshShellSession,
      replaceRoute,
    });

    runtime.openAuthModal("login");
    runtime.updateAuthField("name", "admin");
    runtime.updateAuthField("password", "Password1!");

    await runtime.submitAuth();

    expect(replaceRoute).toHaveBeenCalledWith("/dashboard");
  });

  it("returns to a safe internal route after a deep-link login", async () => {
    const replaceRoute = vi.fn();
    const refreshShellSession = vi.fn().mockResolvedValue(undefined);
    loginMock.mockResolvedValue({ ok: true });
    const runtime = usePortalAuthRuntime({
      loginRedirect: () => "/admin/inspiration/news/channels/channel-1",
      refreshShellSession,
      replaceRoute,
    });

    runtime.openAuthModal("login");
    runtime.updateAuthField("name", "admin");
    runtime.updateAuthField("password", "Password1!");

    await runtime.submitAuth();

    expect(replaceRoute).toHaveBeenCalledWith("/admin/inspiration/news/channels/channel-1");
  });

  it("falls back to the dashboard for an external login redirect", async () => {
    const replaceRoute = vi.fn();
    loginMock.mockResolvedValue({ ok: true });
    const runtime = usePortalAuthRuntime({
      loginRedirect: "https://example.com/phishing",
      replaceRoute,
    });

    runtime.openAuthModal("login");
    runtime.updateAuthField("name", "admin");
    runtime.updateAuthField("password", "Password1!");

    await runtime.submitAuth();

    expect(replaceRoute).toHaveBeenCalledWith("/dashboard");
  });

  it("shows duplicate account message returned by register endpoint", async () => {
    registerMock.mockRejectedValue(new Error("账号已存在"));
    const runtime = usePortalAuthRuntime();

    runtime.openAuthModal("register");
    runtime.updateAuthField("name", "creator@example.com");
    runtime.updateAuthField("password", "Password1!");
    runtime.updateAuthField("confirmPassword", "Password1!");

    await runtime.submitAuth();

    expect(runtime.errors.form).toBe("账号已存在");
  });

  it("adds a registered account without replacing current session or redirecting", async () => {
    const replaceRoute = vi.fn();
    const refreshShellSession = vi.fn();
    const onAccountAdded = vi.fn();
    registerMock.mockResolvedValue({});
    authenticateAccountMock.mockResolvedValue({
      ok: true,
      session: {
        activePlatformAccount: null,
        authenticated: true,
        platformAccounts: [],
        user: {
          id: 2,
          name: "extra@example.com",
          nickname: "Extra",
        },
      },
      tokenName: "pip_studio_token",
      tokenValue: "extra-token",
    });
    const runtime = usePortalAuthRuntime({
      flow: "accountAdd",
      onAccountAdded,
      refreshShellSession,
      replaceRoute,
    });

    runtime.openAuthModal("register");
    runtime.updateAuthField("name", "extra@example.com");
    runtime.updateAuthField("password", "Password1!");
    runtime.updateAuthField("confirmPassword", "Password1!");

    await runtime.submitAuth();

    expect(registerMock).toHaveBeenCalledWith({ name: "extra@example.com", password: "Password1!" });
    expect(authenticateAccountMock).toHaveBeenCalledWith({ name: "extra@example.com", password: "Password1!" });
    expect(loginMock).not.toHaveBeenCalled();
    expect(refreshShellSession).not.toHaveBeenCalled();
    expect(replaceRoute).not.toHaveBeenCalled();
    expect(saveAuthAccountMock).toHaveBeenCalledWith(
      expect.objectContaining({
        displayName: "Extra",
        loginName: "extra@example.com",
        tokenName: "pip_studio_token",
        tokenValue: "extra-token",
        userId: 2,
      })
    );
    expect(onAccountAdded).toHaveBeenCalledTimes(1);
    expect(runtime.open.value).toBe(false);
  });

  it.each(["f", "existing"])("adds existing account %s after login authentication without redirecting", async (name) => {
    const replaceRoute = vi.fn();
    const refreshShellSession = vi.fn();
    authenticateAccountMock.mockResolvedValue({
      ok: true,
      session: {
        activePlatformAccount: null,
        authenticated: true,
        platformAccounts: [],
        user: {
          id: 3,
          name,
        },
      },
      tokenName: "pip_studio_token",
      tokenValue: "existing-token",
    });
    const runtime = usePortalAuthRuntime({
      flow: "accountAdd",
      refreshShellSession,
      replaceRoute,
    });

    runtime.openAuthModal("login");
    runtime.updateAuthField("name", name);
    runtime.updateAuthField("password", "Password1!");

    await runtime.submitAuth();

    expect(authenticateAccountMock).toHaveBeenCalledWith({ name, password: "Password1!" });
    expect(loginMock).not.toHaveBeenCalled();
    expect(registerMock).not.toHaveBeenCalled();
    expect(refreshShellSession).not.toHaveBeenCalled();
    expect(replaceRoute).not.toHaveBeenCalled();
    expect(saveAuthAccountMock).toHaveBeenCalledWith(
      expect.objectContaining({
        displayName: name,
        loginName: name,
        tokenValue: "existing-token",
        userId: 3,
      })
    );
    expect(runtime.open.value).toBe(false);
  });
});
