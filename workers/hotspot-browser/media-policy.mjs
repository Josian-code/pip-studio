export function hasReadableBrowserMedia(media) {
  if (!Array.isArray(media)) return false;
  return media.some((item) => {
    const type = String(item?.type || "").trim().toLowerCase();
    const source = String(item?.source || "").trim().toLowerCase();
    const sourceUrl = String(item?.sourceUrl || "").trim().toLowerCase();
    const publicMediaUrl = sourceUrl.startsWith("https://") || sourceUrl.startsWith("http://");
    if (!publicMediaUrl) return false;
    return type === "video"
      || type === "audio"
      || (type === "image" && source === "page_browser");
  });
}
