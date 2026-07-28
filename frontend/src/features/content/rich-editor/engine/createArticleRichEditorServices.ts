import { assistArticleContent, generateArticleImage, uploadArticleImage } from "@/features/content/editor";
import type { RichEditorArticleIdSource, RichEditorServices } from "../types";

export function createArticleRichEditorServices(articleIdRef: RichEditorArticleIdSource): RichEditorServices {
  const currentArticleId = () =>
    typeof articleIdRef === "function"
      ? articleIdRef()
      : articleIdRef && typeof articleIdRef === "object"
        ? (articleIdRef.value ?? articleIdRef)
        : articleIdRef;

  return {
    assistText: (payload) => assistArticleContent(currentArticleId(), payload),
    generateImage: (payload) => generateArticleImage(currentArticleId(), payload),
    uploadImage: (formData) => uploadArticleImage(currentArticleId(), formData),
  };
}
