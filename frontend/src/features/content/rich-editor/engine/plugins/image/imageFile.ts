type RichEditorImageFileLike = {
  name?: string | undefined;
  type?: string | undefined;
};

export function inferRichEditorImageFileName(fileLike: unknown): string {
  const namedFile = fileLike && typeof fileLike === "object" ? (fileLike as RichEditorImageFileLike) : null;
  if (namedFile?.name) return namedFile.name;
  const mimeType = namedFile?.type || "";
  if (mimeType === "image/jpeg") return "inline-image.jpg";
  if (mimeType === "image/webp") return "inline-image.webp";
  if (mimeType === "image/gif") return "inline-image.gif";
  return "inline-image.png";
}
