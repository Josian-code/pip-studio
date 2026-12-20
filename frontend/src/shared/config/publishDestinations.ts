import destinations from "./publish-destinations.json";

export interface PublishDestination {
  name: string;
  article?: string;
  image?: string;
  editor: string;
  hint: string;
  download?: string;
}

export const publishDestinations: Readonly<Record<string, PublishDestination>> = destinations;

export function destinationFor(key: string) {
  return Object.prototype.hasOwnProperty.call(publishDestinations, key) ? publishDestinations[key] : undefined;
}

export function handoffDestination(key: string, scene: string) {
  const channel = destinationFor(key);
  const kind = scene === `${key}.article.handoff` ? "article" : scene === `${key}.image.handoff` ? "image" : null;
  if (!kind || !channel?.[kind]) return null;
  return { ...channel, kind, url: channel[kind] };
}

export function destinationLabel(key: string) {
  if (key === "telegram") return "机器人发送";
  if (key === "wechat_mp") return "公众号草稿";
  const channel = destinationFor(key);
  return channel ? channel.editor === "app" ? "客户端交接" : "网页助手" : "";
}
