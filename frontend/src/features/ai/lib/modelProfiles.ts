import {
  DEFAULT_TEXT_MODEL_BASE_URLS,
  IMAGE_PROVIDER_DEFAULTS,
  MIMO_TEXT_BASE_URL,
  MIMO_TEXT_MODEL_ALIASES,
} from "../config";
type ProfileInput = object | null | undefined;
type ProfileRecord = Record<string, unknown>;
type MutableProfileRecord = Record<string, unknown>;

export type NormalizedModelProfile = {
  active?: boolean | undefined;
  apiFormat?: string | undefined;
  apiKey: string;
  apiSecret?: string | undefined;
  baseUrl: string;
  executor?: boolean | undefined;
  id: string;
  model: string;
  name: string;
  provider: string;
  presetKey?: string | undefined;
  strategy?: boolean | undefined;
  websiteUrl?: string | undefined;
};

type ModelProfileState = {
  activeImageProfileId?: string | undefined;
  activeLlmProfileId?: string | undefined;
  executorLlmProfileId?: string | undefined;
  imageProfiles: ProfileInput[];
  llmProfiles: ProfileInput[];
  strategyLlmProfileId?: string | undefined;
};

function profileRecord(profile: ProfileInput): ProfileRecord {
  return profile && typeof profile === "object" ? (profile as ProfileRecord) : {};
}

function textValue(value: unknown): string {
  return String(value || "").trim();
}

function profileList(value: unknown): ProfileRecord[] {
  return Array.isArray(value) ? value.map(profileRecord) : [];
}

function imageProviderDefaults(provider: unknown): { baseUrl: string; model: string } {
  return IMAGE_PROVIDER_DEFAULTS[String(provider)] || IMAGE_PROVIDER_DEFAULTS["openai"] || { baseUrl: "", model: "" };
}

export function inferImageProviderFromModel(value: unknown): string {
  const text = String(value || "")
    .trim()
    .toLowerCase();
  if (!text) return "";
  if (text.startsWith("doubao-seedream") || text.includes("seedream")) return "doubao";
  if (text.startsWith("gemini") || text.includes("imagen")) return "gemini";
  if (text.startsWith("qwen-image")) return "dashscope";
  if (text.startsWith("image-01") || text.startsWith("minimax")) return "minimax";
  if (text.startsWith("jimeng")) return "jimeng";
  if (text.startsWith("gpt-image-") || text.startsWith("dall-e")) return "openai";
  return "";
}

export function normalizeTextModelName(value: unknown): string {
  const text = String(value || "").trim();
  if (!text) return "";
  const normalized = text
    .replace(/\s+/g, "-")
    .toLowerCase()
    .replace(/^mimo-v(2(?:\.5)?)-(pro|omni|flash)$/, "mimo-v$1-$2")
    .replace(/^mimo-v(2\.5)-standard$/, "mimo-v$1");
  return MIMO_TEXT_MODEL_ALIASES[normalized] || text;
}

export function inferTextBaseUrlFromModel(value: unknown): string {
  return normalizeTextModelName(value).startsWith("mimo-") ? MIMO_TEXT_BASE_URL : "";
}

export function createClientProfileId(prefix: unknown): string {
  return `${prefix}-${Date.now()}-${Math.random().toString(16).slice(2, 8)}`;
}

export function createDefaultLlmProfile(): NormalizedModelProfile {
  return {
    id: createClientProfileId("llm"),
    name: "默认文本模型",
    provider: "openai",
    apiFormat: "openai",
    websiteUrl: "https://platform.openai.com",
    baseUrl: DEFAULT_TEXT_MODEL_BASE_URLS["openai"] || "",
    model: "gpt-4.1-mini",
    apiKey: "",
  };
}

export function createDefaultImageProfile() {
  return {
    id: createClientProfileId("image"),
    name: "默认图片模型",
    provider: "openai",
    apiFormat: "openai",
    websiteUrl: "https://platform.openai.com",
    baseUrl: imageProviderDefaults("openai").baseUrl,
    model: imageProviderDefaults("openai").model,
    apiKey: "",
    apiSecret: "",
  };
}

export function normalizeLlmProfile(profile: ProfileInput = {}, index = 0): NormalizedModelProfile {
  const source = profileRecord(profile);
  const provider = textValue(source["provider"] || "openai");
  const model = normalizeTextModelName(source["model"] || "gpt-4.1-mini");
  return {
    id: textValue(source["id"]) || createClientProfileId("llm"),
    name: textValue(source["name"]) || `文本模型 ${index + 1}`,
    provider,
    apiFormat: normalizeApiFormat(source["apiFormat"] || source["api_format"] || provider),
    presetKey: textValue(source["presetKey"]),
    websiteUrl: textValue(source["websiteUrl"] || source["website_url"]),
    baseUrl:
      textValue(source["baseUrl"]) ||
      inferTextBaseUrlFromModel(model) ||
      DEFAULT_TEXT_MODEL_BASE_URLS[String(provider)] ||
      DEFAULT_TEXT_MODEL_BASE_URLS["openai"] ||
      "",
    model,
    apiKey: textValue(source["apiKey"]),
  };
}

export function normalizeImageProfile(profile: ProfileInput = {}, index = 0): NormalizedModelProfile {
  const source = profileRecord(profile);
  const provider = textValue(source["provider"]) || inferImageProviderFromModel(source["model"]) || "openai";
  const defaults = imageProviderDefaults(provider);
  return {
    id: textValue(source["id"]) || createClientProfileId("image"),
    name: textValue(source["name"]) || `图片模型 ${index + 1}`,
    provider,
    apiFormat: normalizeApiFormat(source["apiFormat"] || source["api_format"] || provider),
    presetKey: textValue(source["presetKey"]),
    websiteUrl: textValue(source["websiteUrl"] || source["website_url"]),
    baseUrl: textValue(source["baseUrl"]) || defaults["baseUrl"],
    model: textValue(source["model"]) || defaults["model"],
    apiKey: textValue(source["apiKey"]),
    apiSecret: textValue(source["apiSecret"]),
  };
}

export function hydrateModelProfiles(models: ProfileInput = {}) {
  const source = profileRecord(models);
  const llmProfiles = profileList(source["llmProfiles"]).length
    ? profileList(source["llmProfiles"])
    : [createDefaultLlmProfile()];
  const imageProfiles = profileList(source["imageProfiles"]).length
    ? profileList(source["imageProfiles"])
    : [createDefaultImageProfile()];

  const normalizedLlmProfiles = llmProfiles.map(normalizeLlmProfile);
  const normalizedImageProfiles = imageProfiles.map(normalizeImageProfile);
  let activeLlmProfileId =
    textValue(source["activeLlmProfileId"]) ||
    normalizedLlmProfiles.find((item) => item.active)?.id ||
    normalizedLlmProfiles[0]?.id ||
    "";
  let strategyLlmProfileId =
    textValue(source["strategyLlmProfileId"]) ||
    normalizedLlmProfiles.find((item) => item.strategy)?.id ||
    activeLlmProfileId ||
    normalizedLlmProfiles[0]?.id ||
    "";
  let executorLlmProfileId =
    textValue(source["executorLlmProfileId"]) ||
    normalizedLlmProfiles.find((item) => item.executor)?.id ||
    activeLlmProfileId ||
    normalizedLlmProfiles[0]?.id ||
    "";
  if (!normalizedLlmProfiles.some((item) => item.id === strategyLlmProfileId)) {
    strategyLlmProfileId = activeLlmProfileId || normalizedLlmProfiles[0]?.id || "";
  }
  if (!normalizedLlmProfiles.some((item) => item.id === executorLlmProfileId)) {
    executorLlmProfileId = activeLlmProfileId || normalizedLlmProfiles[0]?.id || "";
  }
  activeLlmProfileId = executorLlmProfileId || activeLlmProfileId;

  return {
    llmProfiles: normalizedLlmProfiles,
    imageProfiles: normalizedImageProfiles,
    activeLlmProfileId,
    strategyLlmProfileId,
    executorLlmProfileId,
    activeImageProfileId:
      textValue(source["activeImageProfileId"]) ||
      normalizedImageProfiles.find((item) => item.active)?.id ||
      normalizedImageProfiles[0]?.id ||
      "",
  };
}

export function buildModelProfilePayload(modelState: ModelProfileState) {
  return {
    llmProfiles: modelState.llmProfiles.map((item) => {
      const source = profileRecord(item);
      return {
        id: textValue(source["id"]),
        name: textValue(source["name"]),
        provider: textValue(source["provider"]),
        apiFormat: normalizeApiFormat(source["apiFormat"] || source["api_format"] || source["provider"]),
        presetKey: textValue(source["presetKey"]),
        websiteUrl: textValue(source["websiteUrl"] || source["website_url"]),
        baseUrl: textValue(source["baseUrl"]),
        model: textValue(source["model"]),
        apiKey: textValue(source["apiKey"]),
      };
    }),
    activeLlmProfileId: modelState.executorLlmProfileId || modelState.activeLlmProfileId,
    strategyLlmProfileId: modelState.strategyLlmProfileId || modelState.activeLlmProfileId,
    executorLlmProfileId: modelState.executorLlmProfileId || modelState.activeLlmProfileId,
    imageProfiles: modelState.imageProfiles.map((item) => {
      const source = profileRecord(item);
      return {
        id: textValue(source["id"]),
        name: textValue(source["name"]),
        provider: textValue(source["provider"]),
        apiFormat: normalizeApiFormat(source["apiFormat"] || source["api_format"] || source["provider"]),
        presetKey: textValue(source["presetKey"]),
        websiteUrl: textValue(source["websiteUrl"] || source["website_url"]),
        baseUrl: textValue(source["baseUrl"]),
        model: textValue(source["model"]),
        apiKey: textValue(source["apiKey"]),
        apiSecret: textValue(source["apiSecret"]),
      };
    }),
    activeImageProfileId: modelState.activeImageProfileId,
  };
}

export function profileKeyLabel(profile: ProfileInput): string {
  return textValue(profileRecord(profile)["apiKey"]) ? "API Key 已填写" : "缺少 API Key";
}

export function profileBaseUrlLabel(profile: ProfileInput): string {
  return textValue(profileRecord(profile)["baseUrl"]) || "未填写 Base URL";
}

export function normalizeApiFormat(value: unknown): string {
  return textValue(value).toLowerCase() === "anthropic" ? "anthropic" : "openai";
}

export function syncProtocolBaseUrl(
  target: MutableProfileRecord,
  providerKey: string,
  baseUrlKey: string,
  previousProtocol: unknown
): void {
  const nextProtocol = target[providerKey];
  const previousDefault = DEFAULT_TEXT_MODEL_BASE_URLS[String(previousProtocol)] || "";
  const nextDefault = DEFAULT_TEXT_MODEL_BASE_URLS[String(nextProtocol)] || "";
  const currentBaseUrl = String(target[baseUrlKey] || "").trim();
  if (!currentBaseUrl || currentBaseUrl === previousDefault) {
    target[baseUrlKey] = nextDefault;
  }
}

export function syncImageProfileDefaults(target: MutableProfileRecord, previousProvider: unknown): void {
  const nextProvider = target["provider"];
  const previousDefaults = imageProviderDefaults(previousProvider);
  const nextDefaults = imageProviderDefaults(nextProvider);
  const currentBaseUrl = String(target["baseUrl"] || "").trim();
  const currentModel = String(target["model"] || "").trim();
  if (!currentBaseUrl || currentBaseUrl === previousDefaults.baseUrl) {
    target["baseUrl"] = nextDefaults["baseUrl"];
  }
  if (!currentModel || currentModel === previousDefaults.model) {
    target["model"] = nextDefaults["model"];
  }
}

export function syncLlmProfileDefaultsFromModel(target: MutableProfileRecord): void {
  const normalizedModel = normalizeTextModelName(target["model"]);
  if (normalizedModel && normalizedModel !== target["model"]) {
    target["model"] = normalizedModel;
  }
  const inferredBaseUrl = inferTextBaseUrlFromModel(normalizedModel || target["model"]);
  if (!inferredBaseUrl) return;
  const currentBaseUrl = String(target["baseUrl"] || "").trim();
  if (!currentBaseUrl || Object.values(DEFAULT_TEXT_MODEL_BASE_URLS).includes(currentBaseUrl)) {
    target["baseUrl"] = inferredBaseUrl;
    target["provider"] = "openai";
  }
}

export function syncImageProfileProviderFromModel(target: MutableProfileRecord, previousProvider: unknown): void {
  const inferredProvider = inferImageProviderFromModel(target["model"]);
  if (!inferredProvider || inferredProvider === target["provider"]) {
    return;
  }
  const previousDefaults = imageProviderDefaults(previousProvider);
  const nextDefaults = imageProviderDefaults(inferredProvider);
  const currentBaseUrl = String(target["baseUrl"] || "").trim();
  target["provider"] = inferredProvider;
  if (!currentBaseUrl || currentBaseUrl === previousDefaults.baseUrl) {
    target["baseUrl"] = nextDefaults["baseUrl"];
  }
}
