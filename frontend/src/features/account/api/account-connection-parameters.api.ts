import { apiGet, apiPostJson } from "@/shared/api/request";
import type { AccountSnapshotQuery } from "./account-profile.api";
import type { AccountContentDefaults } from "./account-profile.api";

/** 新增表单的只读平台定义，不包含用户或系统应用凭据。 */
export interface PlatformAccountSetup {
  platformKey: string;
  platformVersion: string;
  methods: AccountConnectionMethod[];
  platformDeclaredContentTypes: string[];
  platformContentDefaults: AccountContentDefaults;
}

export function getPlatformAccountSetup(query: { workspaceId: string; platformKey: string }, signal?: AbortSignal) {
  return apiGet<PlatformAccountSetup>("/account/platform/setup", { query, signal });
}

export interface AccountConnectionParameterField {
  placeholder?: string | null | undefined;
  helpText?: string | null | undefined;
  key: string;
  label: string;
  inputType: "text" | "password" | "select";
  required: boolean;
  secret: boolean;
  maxLength: number;
  options?: { value: string; label: string }[] | undefined;
  valueOwner?: "account" | "systemApplication" | null | undefined;
}
export interface AccountConnectionMethod {
  guide?: { steps: string[]; helpUrl?: string | null | undefined } | null | undefined;
  key: string;
  type: "token" | "appCredentials" | "oauth" | "qrcode" | "localSession" | "none";
  displayName: string;
  description: string;
  strategyKey?: string | null | undefined;
  connectionSupported: boolean;
  fields: AccountConnectionParameterField[];
  authProtocol?: "oauth1" | "oauth2" | "apiKey" | "appCredentials" | "browserSession" | "none" | null | undefined;
  interaction?: "form" | "redirect" | "qrcode" | "interactiveLogin" | "none" | null | undefined;
  executionModes?: ("serverApi" | "localWorker" | "appHandoff" | "relay")[] | null | undefined;
}
export interface AccountConnectionParameters extends AccountSnapshotQuery {
  accountVersion: string;
  identityVersion: number;
  authVersion: number;
  credentialVersion: string | null;
  platformVersion: string;
  selectedMethodKey: string | null;
  methods: AccountConnectionMethod[];
  values: Record<string, string>;
  /** 只返回秘密是否配置，永不返回秘密或掩码。 */
  secretConfigured: Record<string, boolean>;
  connectionConfigVersion?: string | undefined;
  adoptedConnectionConfigVersion?: string | null | undefined;
  definitionChanged?: boolean | undefined;
  definitionHash?: string | null | undefined;
  adoptedDefinitionHash?: string | null | undefined;
  /** 旧普通值与逐秘密状态只按此已采用方法解释。 */
  adoptedMethod?: AccountConnectionMethod | null | undefined;
}
export interface AccountConnectionParametersPreparePayload extends AccountSnapshotQuery {
  expectedAccountVersion: string;
  expectedIdentityVersion: number;
  expectedAuthVersion: number;
  expectedCredentialVersion: string | null;
  expectedPlatformVersion: string;
  methodKey: string;
  values: Record<string, string>;
  idempotencyKey: string;
  adoptDefinitionChanges?: boolean | undefined;
  expectedMethodDefinitionHash?: string | undefined;
}
export interface AccountConnectionParametersConfirmation extends AccountSnapshotQuery {
  commandId: string;
  status: string;
  confirmationExpiresAt: string;
  methodKey: string;
  methodName: string;
  values: Record<string, string>;
  fields: AccountConnectionParameterField[];
}

export function getAccountConnectionParameters(query: AccountSnapshotQuery, signal?: AbortSignal) {
  return apiGet<AccountConnectionParameters>("/account/connection/parameters", { query, signal });
}
/** Command 只冻结非秘密字段，所有秘密在明确确认后单独提交。 */
export function prepareAccountConnectionParameters(payload: AccountConnectionParametersPreparePayload) {
  return apiPostJson<AccountConnectionParametersConfirmation>("/account/connection/parameters/prepare", payload);
}
export function executeAccountConnectionParameters(payload: {
  workspaceId: string; commandId: string; secretValues: Record<string, string>;
}) {
  return apiPostJson<AccountConnectionParameters>("/account/connection/parameters/execute", payload);
}
export function recoverAccountConnectionParameters(query: { workspaceId: string; idempotencyKey: string }) {
  return apiGet<{ observed: boolean; parameters: AccountConnectionParametersConfirmation | null }>(
    "/account/connection/parameters/recovery", { query },
  );
}
