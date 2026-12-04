import type { InspirationMedia } from "../api";
import { requiresInspirationMediaStream } from "../api/subscription.api";

/** Only group explicit encodings of the same X media asset, never different videos in one post. */
function encoding(media: InspirationMedia) {
  if (!media.playbackAvailable || !media.sourceUrl || !requiresInspirationMediaStream(media)) return;
  let path: string;
  try {
    path = new URL(media.sourceUrl).pathname;
  } catch {
    return;
  }
  const match = path.match(/^\/(ext_tw_video|amplify_video|tweet_video)\/(\d+)\/[^?#]*?\b(\d+)x(\d+)\//);
  if (match) return { id: match[1] + "/" + match[2], width: Number(match[3]), height: Number(match[4]), size: Math.min(Number(match[3]), Number(match[4])) };
  return undefined;
}

export function videoAspectRatio(media?: InspirationMedia) {
  if (!media) return undefined;
  const dimensions = encoding(media) || media;
  return dimensions.width && dimensions.height && dimensions.width > 0 && dimensions.height > 0
    ? dimensions.width / dimensions.height : undefined;
}

export function xVideoRenditions(media: InspirationMedia, items: InspirationMedia[]) {
  const asset = encoding(media);
  const options = [{ media, size: asset?.size || 0 }];
  if (asset) for (const other of items) {
    const variant = encoding(other);
    if (variant?.id === asset.id && !options.some(row => row.size === variant.size)) {
      options.push({ media: other, size: variant.size });
    }
  }
  return options.sort((a, b) => b.size - a.size);
}

export function distinctVideoAssets(items: InspirationMedia[]) {
  const seen = new Set<string>();
  return items.filter(item => {
    const asset = encoding(item);
    if (!asset) return true;
    if (seen.has(asset.id)) return false;
    seen.add(asset.id);
    return true;
  });
}

/** 返回视频清晰度菜单中的标签。 */
export function xVideoRenditionLabel(media: InspirationMedia) {
  const size = encoding(media)?.size || media.height;
  return size ? `${size}p` : "原始清晰度";
}

/** 为同一条 X 视频的不同编码提供稳定的分组键。 */
export function videoRenditionGroupKey(media: InspirationMedia) {
  return encoding(media)?.id || media.mediaKey;
}

export function canDiscoverXVideoRenditions(media: InspirationMedia) {
  return Boolean(encoding(media));
}
