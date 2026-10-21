import { computed, reactive, ref } from "vue";

import { authenticateAccount, login as loginUser, register as registerUser } from "@/features/user";
import { saveAuthAccount, type AuthAccountSnapshot } from "@/shared/api/auth-token";
import type { UserLoginResult } from "@/features/user";

export type PortalAuthMode = "login" | "register";

export type PortalAuthFormState = {
  name: string;
  password: string;
  confirmPassword: string;
};

export type PortalAuthField = keyof PortalAuthFormState;

export type PortalAuthFormErrors = {
  form: string;
  name: string;
  password: string;
  confirmPassword: string;
};

export type PortalAuthPasswordRule = {
  label: string;
  met: boolean;
};

type RuntimeOptions = {
  flow?: "entry" | "accountAdd" | undefined;
  onAccountAdded?: (() => void) | undefined;
  refreshShellSession?: (() => Promise<unknown> | unknown) | undefined;
  replaceRoute?: ((target: string) => Promise<unknown> | unknown) | undefined;
  /** 登录成功后的站内回跳地址，支持在提交时读取当前路由查询参数。 */
  loginRedirect?: string | (() => string | undefined) | undefined;
};

type RuntimeError = {
  message?: string | undefined;
};

const REGISTER_ACCOUNT_NAME_PATTERN = /^\S{3,64}$/;
const PASSWORD_SPECIAL_PATTERN = /[!@#$%^&*()_+\-=[\]{};':"\\|,.<>/?]/;

function errorMessage(error: unknown, fallback: string): string {
  if (error && typeof error === "object" && "message" in error) {
    const message = (error as RuntimeError).message;
    if (typeof message === "string" && message.trim()) {
      return message;
    }
  }
  return fallback;
}

function replaceHashRoute(target: string): void {
  window.location.hash = target.startsWith("#") ? target : `#${target}`;
}

function safeLoginRedirect(value: unknown): string | undefined {
  if (typeof value !== "string") return undefined;
  const target = value.trim();
  const hasControlCharacter = Array.from(target).some((character) => {
    const code = character.charCodeAt(0);
    return code <= 31 || code === 127;
  });
  if (!target.startsWith("/") || target.startsWith("//") || hasControlCharacter) {
    return undefined;
  }
  return target;
}

function resolveLoginTarget(_result: UserLoginResult | undefined, loginRedirect: string | undefined): string {
  return safeLoginRedirect(loginRedirect) || "/dashboard";
}

function createPasswordRules(password: string): PortalAuthPasswordRule[] {
  return [
    { label: "8 到 32 位", met: password.length >= 8 && password.length <= 32 },
    { label: "包含大写和小写字母", met: /[A-Z]/.test(password) && /[a-z]/.test(password) },
    { label: "包含数字", met: /\d/.test(password) },
    { label: "包含特殊符号", met: PASSWORD_SPECIAL_PATTERN.test(password) },
  ];
}

export function usePortalAuthRuntime(options: RuntimeOptions = {}) {
  const flow = options.flow || "entry";
  const onAccountAdded = options.onAccountAdded || (() => {});
  const refreshShellSession = options.refreshShellSession || (async () => {});
  const replaceRoute = options.replaceRoute || replaceHashRoute;
  const resolveLoginRedirect = () =>
    typeof options.loginRedirect === "function" ? options.loginRedirect() : options.loginRedirect;
  const open = ref(false);
  const mode = ref<PortalAuthMode>("login");
  const submitting = ref(false);
  const form = reactive<PortalAuthFormState>({
    name: "",
    password: "",
    confirmPassword: "",
  });
  const errors = reactive<PortalAuthFormErrors>({
    form: "",
    name: "",
    password: "",
    confirmPassword: "",
  });
  const passwordRules = computed(() => createPasswordRules(form.password));

  function clearErrors(): void {
    errors.form = "";
    errors.name = "";
    errors.password = "";
    errors.confirmPassword = "";
  }

  function resetSensitiveFields(): void {
    form.password = "";
    form.confirmPassword = "";
  }

  function openAuthModal(nextMode: PortalAuthMode): void {
    mode.value = nextMode;
    clearErrors();
    resetSensitiveFields();
    open.value = true;
  }

  function closeAuthModal(): void {
    open.value = false;
    clearErrors();
    resetSensitiveFields();
  }

  function switchAuthMode(nextMode: PortalAuthMode): void {
    if (mode.value === nextMode) return;
    mode.value = nextMode;
    clearErrors();
    resetSensitiveFields();
  }

  function updateAuthField(field: PortalAuthField, value: unknown): void {
    form[field] = String(value ?? "");
    clearErrors();
  }

  function validateAuthForm(): boolean {
    clearErrors();
    const name = form.name.trim();

    if (!name) {
      errors.name = "请输入账号。";
    } else if (mode.value === "register" && !REGISTER_ACCOUNT_NAME_PATTERN.test(name)) {
      errors.name = "账号需 3-64 位，可使用邮箱、字母、数字、下划线和常用符号，不要包含空格。";
    }

    if (!form.password) {
      errors.password = "请输入密码。";
    } else if (mode.value === "register" && !passwordRules.value.every((rule) => rule.met)) {
      errors.password = "密码还没有满足复杂度要求。";
    }

    if (mode.value === "register") {
      if (!form.confirmPassword) {
        errors.confirmPassword = "请再次输入密码。";
      } else if (form.confirmPassword !== form.password) {
        errors.confirmPassword = "两次输入的密码不一致。";
      }
    }

    return !errors.name && !errors.password && !errors.confirmPassword;
  }

  async function submitAuth(): Promise<void> {
    if (!validateAuthForm()) return;

    submitting.value = true;
    try {
      const payload = {
        name: form.name.trim(),
        password: form.password,
      };
      if (flow === "accountAdd") {
        if (mode.value === "register") {
          await registerUser(payload);
        }
        const result = await authenticateAccount(payload);
        saveAddedAccount(result, payload.name);
        onAccountAdded();
        closeAuthModal();
        return;
      }
      if (mode.value === "register") {
        await registerUser(payload);
        mode.value = "login";
        form.name = payload.name;
        clearErrors();
        resetSensitiveFields();
        return;
      } else {
        const result = await loginUser(payload);
        await refreshShellSession();
        closeAuthModal();
        await replaceRoute(resolveLoginTarget(result, resolveLoginRedirect()));
        return;
      }
    } catch (error) {
      errors.form = errorMessage(error, mode.value === "register" ? "注册失败" : "登录失败");
    } finally {
      submitting.value = false;
    }
  }

  return {
    closeAuthModal,
    errors,
    form,
    mode,
    open,
    openAuthModal,
    passwordRules,
    submitting,
    submitAuth,
    switchAuthMode,
    updateAuthField,
  };
}

function saveAddedAccount(result: UserLoginResult, fallbackName: string): void {
  const user = result.session?.user;
  const loginName = user?.name || user?.username || fallbackName;
  const account: Partial<AuthAccountSnapshot> = {
    displayName: user?.nickname || loginName,
    loginName,
  };
  if (user?.avatarUrl) account.avatarUrl = user.avatarUrl;
  if (user?.id !== undefined) account.userId = user.id;
  if (result.tokenName) account.tokenName = result.tokenName;
  if (result.tokenValue) account.tokenValue = result.tokenValue;
  saveAuthAccount(account);
}
