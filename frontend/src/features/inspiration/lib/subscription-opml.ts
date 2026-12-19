import type { InspirationFollow } from "../api/types";

/** Only the current user's active subscriptions are supplied by the follow store. */
export function subscriptionOpml(follows: InspirationFollow[]) {
  const document = window.document.implementation.createDocument(null, "opml");
  const root = document.documentElement;
  root.setAttribute("version", "2.0");
  root.setAttribute("xmlns:pip", "urn:pip-studio:subscription");
  const head = root.appendChild(document.createElement("head"));
  head.appendChild(document.createElement("title")).textContent = "Pip Studio subscriptions";
  const body = root.appendChild(document.createElement("body"));
  const folders = new Map<string, Element>();
  for (const follow of follows) {
    if (follow.followScene !== "subscription" || !follow.sourceUrl?.startsWith("rsshub://")) continue;
    let parent: Element = body;
    let path = "";
    for (const name of (follow.category || "").split(" / ").filter(Boolean)) {
      path += `/${name}`;
      let folder = folders.get(path);
      if (!folder) {
        folder = document.createElement("outline");
        folder.setAttribute("text", name);
        parent.appendChild(folder);
        folders.set(path, folder);
      }
      parent = folder;
    }
    const item = document.createElement("outline");
    item.setAttribute("type", "rss");
    item.setAttribute("text", follow.name);
    item.setAttribute("title", follow.name);
    const prefix = "rsshub://rss/";
    const source = follow.sourceUrl.startsWith(prefix)
      ? decodeURIComponent(follow.sourceUrl.slice(prefix.length))
      : follow.sourceUrl;
    item.setAttribute("xmlUrl", source);
    item.setAttributeNS("urn:pip-studio:subscription", "pip:view", follow.inspirationType);
    item.setAttributeNS("urn:pip-studio:subscription", "pip:isPrivate", String(Boolean(follow.isPrivate)));
    item.setAttributeNS(
      "urn:pip-studio:subscription",
      "pip:hideFromTimeline",
      String(Boolean(follow.hideFromTimeline))
    );
    parent.appendChild(item);
  }
  return `<?xml version="1.0" encoding="UTF-8"?>\n${new XMLSerializer().serializeToString(document)}`;
}
