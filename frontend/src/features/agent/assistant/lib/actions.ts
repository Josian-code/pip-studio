import { appendQuery } from "@/shared/lib/query";
import type { AssistantAction } from "../api";

export function actionPath(action: AssistantAction) {
  const key = String(action["actionKey"] || "");
  const title = String(action["title"] || "");

  const withQuery = (path: string, values: Record<string, string>) => appendQuery(path, values);

  switch (key) {
    case "openDrafts":
      return "/drafts";
    case "openIdeas":
      return "/ideas";
    case "openRecords":
      return "/publish";
    case "openSettings":
      return "/settings?section=models";
    case "openAccounts":
      return "/settings?section=accounts";
    case "editWork":
      return action.contentItemId && /^[1-9]\d{0,18}$/.test(action.contentItemId)
        ? withQuery("/creation", {itemId:action.contentItemId}) : "";
    case "openAiReducer":
      return "/drafts?tool=ai-reducer";
    case "openTasks":
      return "/tasks";
    case "createArticle":
      return withQuery("/creation", { launchMode: "general", launchMethod: "independent", launchContentType: "article" });
    case "createArticleFromHotspot":
      return withQuery("/creation", { launchMode: "general", launchMethod: "inspiration", launchContentType: "article",
        ...(action.hotspotItemId && /^[1-9]\d{0,18}$/.test(action.hotspotItemId) ? {launchHotspotItemId:action.hotspotItemId} : {}) });
    case "createArticleFromTitle":
      return withQuery("/creation", { launchMode: "general", launchMethod: "independent", launchContentType: "article",
        ...(title.trim().length <= 8000 && title.trim() ? { launchIntent: title.trim() } : {}) });
    case "createStickerFromTitle":
      return withQuery("/creation", { launchMode: "general", launchMethod: "independent", launchContentType: "image",
        ...(title.trim().length <= 8000 && title.trim() ? { launchIntent: title.trim() } : {}) });
    case "editArticle":
      return action["articleId"] ? withQuery("/articles/edit", { contentItemId: String(action["articleId"]) }) : "";
    case "viewArticlePublish":
      return action["articleId"]
        ? withQuery("/publish", { contentItemId: String(action["articleId"]), mode: "view" })
        : "";
    default:
      return "";
  }
}
