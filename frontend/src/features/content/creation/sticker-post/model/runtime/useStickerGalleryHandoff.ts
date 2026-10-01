import { computed, onBeforeUnmount, unref, watch, type Ref } from "vue";
import { useRoute, useRouter } from "vue-router";
import type { UserSessionPayload } from "@/features/user";
import { stageLegacyGalleryHandoff } from "../../../api/legacy-gallery-handoff.api";
import type { StickerImage } from "../../types";

/** 旧编辑器只交接完成稿；发布确认、适配和 Job 全部留给统一链。 */
export function useStickerGalleryHandoff(shellSession: unknown) {
  const router = useRouter();
  const route = useRoute();
  const session = computed(() => unref(shellSession as Ref<UserSessionPayload | null> | UserSessionPayload | null));
  const identity = computed(() => session.value?.authenticated
    ? `${session.value.activeWorkspaceId ?? ""}:${session.value.user?.id ?? ""}` : "");
  let loadedIdentity = "";
  let mounted = true;
  onBeforeUnmount(() => { mounted = false; });
  function capture(expected: string) {
    if (!loadedIdentity && expected && expected === identity.value) loadedIdentity = expected;
  }
  watch(identity, () => { loadedIdentity = ""; }, { flush: "sync" });
  async function handoff(input: { contentItemId: string | number | null; title: string; caption: string; images: StickerImage[] }) {
    const current = session.value;
    if (!current?.authenticated || !current.activeWorkspaceId || !current.user?.id
      || !loadedIdentity || loadedIdentity !== identity.value) {
      throw new Error("登录身份或工作空间已变化，请重新打开原编辑器后交接");
    }
    const origin = route.fullPath;
    const transfer = await stageLegacyGalleryHandoff({
      workspaceId: String(current.activeWorkspaceId),
      contentItemId: input.contentItemId ? String(input.contentItemId) : null, title: input.title, caption: input.caption,
      images: input.images.map((image) => ({ reference: image.url || "", name: image.name || "",
        ...(image.mediaAssetId ? { assetId: String(image.mediaAssetId) } : {}) })),
    });
    if (!mounted || !loadedIdentity || loadedIdentity !== identity.value || route.fullPath !== origin) {
      throw new Error("编辑器、登录身份或工作空间已变化，请重新打开原编辑器后交接");
    }
    const failure = await router.push({ path: "/creation/gallery-import",
      query: { workspaceId: String(current.activeWorkspaceId), galleryHandoffId: transfer.id } });
    if (failure) throw new Error("未能进入图片组审阅，原编辑器输入仍保留");
  }
  return { capture, handoff, identity };
}
