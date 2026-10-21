import type { PlatformConnectionMethod } from './social-platform.api';
import type { AccountCanvas, AccountContentDefaults } from './account-content-defaults.types';

/** 长期画像管理快照；编辑时保留版本，只维护长期偏好，不接收本次创作要求。 */
export interface AdminAccountProfileSnapshot {
  workspaceId: string;
  accountId: string;
  identityVersion: number;
  profileVersion: number;
  schemaVersion: number;
  source: null | string;
  platformContentDefaults?: AccountContentDefaults | null;
  platformDeclaredContentTypes?: string[];
  preferredContentTypes?: null | string[];
  profile: null | {
    positioning: null | string;
    domain: null | string;
    topics: null | string[];
    audience: null | string;
    languageTag: null | string;
    writingPersona: null | string;
    writingStyle: null | string;
    visualStyle: null | string;
    constraints: null | {
      tone: null | string;
      notes: null | string;
      avoidTerms: null | string[];
      mustPreserve: null | string[];
    };
    mediaPreferences?: null | {
      text?: null | { structure?: null | string; lengthPreference?: null | string; referenceStyle?: null | string };
      image?: null | { style?: null | string; composition?: null | string; aspectRatio?: null | string; imageCount?: null | number };
      video?: null | { narrativeStyle?: null | string; pace?: null | string; durationPreference?: null | string; subtitleStyle?: null | string };
      audio?: null | { voiceStyle?: null | string; pace?: null | string; durationPreference?: null | string; musicStyle?: null | string };
      code?: null | { languages?: null | string[]; style?: null | string; documentationStyle?: null | string; exampleDepth?: null | string };
    };
    contentDefaults?: AccountContentDefaults | null;
  };
}

/** 原始默认意图；实际生产画布继续由模型和发布规则核验。 */
export type AdminAccountCanvas = AccountCanvas;

export type AdminAccountConnectionMethod = PlatformConnectionMethod & {
  connectionSupported: boolean;
};

/** 仅普通值和逐秘密字段存在标志；不含秘密、凭据引用或秘密摘要。 */
export interface AdminAccountConnectionParameters {
  workspaceId: string;
  accountId: string;
  accountVersion: string;
  identityVersion: number;
  authVersion: number;
  credentialVersion: null | string;
  platformVersion: string;
  selectedMethodKey: null | string;
  methods: AdminAccountConnectionMethod[];
  values: Record<string, string>;
  secretConfigured: Record<string, boolean>;
  connectionConfigVersion?: null | string;
  adoptedConnectionConfigVersion?: null | string;
  definitionChanged?: boolean;
  definitionHash?: null | string;
  adoptedDefinitionHash?: null | string;
  adoptedMethod?: AdminAccountConnectionMethod | null;
}

/** 复用真实本地授权和存储证据；GET 不连接平台或刷新凭据。 */
export interface AdminAccountConnectionState {
  account: {
    id: string;
    workspaceId: string;
    version: string;
    platformKey: string;
    name: string;
    externalAccountId: null | string;
    authorName: null | string;
    avatarUrl: null | string;
    identityVersion: number;
    authVersion: number;
    authStatus: string;
    identityBinding: string;
    verifiedExternalIdentity: null | string;
    scopes: string[];
    authExpiresAt: null | string;
    connectionStrategyKey: null | string;
    credentialConfigured: boolean;
  };
  credential: {
    workspaceId: string;
    accountId: string;
    identityVersion: number;
    authVersion: number;
    credentialVersion: null | string;
    storageStatus: string;
    cipherFormat: null | string;
    keyId: null | string;
    canReadEncrypted: boolean;
  };
  verifiedAt: null | string;
  credentialValidUntil: null | string;
  connectionSupported: boolean;
  manualSecretSupported: boolean;
  credentialCurrentlyValid: boolean;
  providerRevocationSupported: boolean;
  bindingSelectionRequired: boolean;
  productDescription: null | {
    displayName: string;
    description: string;
    identityLabel: string;
    secretLabel: string;
    verificationMeaning: string;
    disconnectMeaning: string;
    supportedOperations: string[];
  };
}
