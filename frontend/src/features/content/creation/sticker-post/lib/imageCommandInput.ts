import type { StickerImageCommandInput } from "../types";
import { frozenStickerPlanId } from "./stickerCreator";

/** 旧贴图生图只存提示词摘要，Command 不记录完整提示词。 */
export async function imageCommandInput(
  prompt: string,
  ratio: string,
  contentItemId: string | number | null | undefined
): Promise<StickerImageCommandInput> {
  if (!globalThis.crypto?.subtle) {
    throw new Error("当前环境无法安全核对生图请求，请使用安全连接");
  }
  const bytes = new TextEncoder().encode(prompt.trim());
  const digest = await globalThis.crypto.subtle.digest("SHA-256", bytes);
  const promptHash = Array.from(new Uint8Array(digest), (byte) => byte.toString(16).padStart(2, "0")).join("");
  const frozenId = frozenStickerPlanId(contentItemId);
  return {
    contentItemId: frozenId === null ? null
      : BigInt(frozenId) <= BigInt(Number.MAX_SAFE_INTEGER) ? Number(frozenId) : frozenId,
    promptHash,
    ratio,
  };
}
