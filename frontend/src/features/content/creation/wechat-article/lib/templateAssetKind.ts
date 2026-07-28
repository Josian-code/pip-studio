import {
  ASSET_TEMPLATE_KINDS as assetTemplateKinds,
  DIRECT_ASSET_TEMPLATE_KINDS as directAssetTemplateKinds,
} from "../config";

export function isAssetTemplateKind(kind: unknown): boolean {
  return assetTemplateKinds.has(String(kind || "").trim());
}

export function isDirectAssetTemplateKind(kind: unknown): boolean {
  return directAssetTemplateKinds.has(String(kind || "").trim());
}
