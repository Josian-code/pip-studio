export type ModelProviderPresetType = "image" | "llm" | "audio" | "video";

export type ModelProviderPreset = {
  type: ModelProviderPresetType;
  key: string;
  bindingKey?: string;
  label: string;
  icon: string;
  protocol: string;
  apiFormat: "openai" | "anthropic";
  baseUrl: string;
  model: string;
  websiteUrl: string;
  modelsUrl?: string;
  custom?: boolean;
  fields: string[];
};

/** Older workspace profiles did not store a catalog key. Match only unambiguous endpoints. */
export function providerForProfile(
  catalog: ModelProviderPreset[],
  type: string,
  profile: {
    presetKey?: string | undefined;
    baseUrl?: string | undefined;
    provider?: string | undefined;
    name?: string | undefined;
  }
) {
  const providers = catalog.filter((row) => row.type === type);
  if (profile.presetKey) return providers.find((row) => row.key === profile.presetKey);
  const matches = providers.filter(
    (row) => !row.custom && row.protocol === profile.provider && row.baseUrl === profile.baseUrl
  );
  return matches.find((row) => row.label === profile.name) ?? (matches.length === 1 ? matches[0] : undefined);
}
