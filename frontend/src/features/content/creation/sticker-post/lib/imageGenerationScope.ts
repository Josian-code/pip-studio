import type { StickerImage, StickerPlan } from "../types";

export interface StickerImageGenerationScope {
  plan: StickerPlan | null;
  image: StickerImage;
  routeKey: string;
  identity: string;
  workspaceId: string;
  accountId: string;
  activeAccountId: string;
  prompt: string;
  ratio: string;
  contentItemId: string | null;
  url: string;
  mediaAssetId: string | number | null | undefined;
  draftId?: string | undefined;
}

export function sameStickerImageGenerationScope(
  frozen: StickerImageGenerationScope,
  current: StickerImageGenerationScope
): boolean {
  return Boolean(frozen.plan && current.plan === frozen.plan && frozen.plan.images.includes(frozen.image)
    && current.image === frozen.image && current.routeKey === frozen.routeKey
    && current.identity === frozen.identity && current.workspaceId === frozen.workspaceId
    && current.accountId === frozen.accountId && current.activeAccountId === frozen.activeAccountId
    && current.prompt === frozen.prompt && current.ratio === frozen.ratio
    && current.contentItemId === frozen.contentItemId && current.url === frozen.url
    && current.mediaAssetId === frozen.mediaAssetId && current.draftId === frozen.draftId);
}
