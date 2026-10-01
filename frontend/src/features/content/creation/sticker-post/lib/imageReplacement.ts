import type { StickerImage } from "../types";

export function createImageReplacementTracker() {
  const requests = new WeakMap<StickerImage, object>();

  return {
    begin(image: StickerImage): () => boolean {
      const token = {};
      requests.set(image, token);
      return () => requests.get(image) === token;
    },
  };
}
