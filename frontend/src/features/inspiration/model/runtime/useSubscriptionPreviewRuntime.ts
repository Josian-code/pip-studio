import { onBeforeUnmount, ref, watch } from "vue";
import type { Router } from "vue-router";

import { appMessage as message } from "@/shared/lib/notification";
import { previewInspirationDiscoveryChannel } from "../../api";
import type {
  InspirationContentType,
  InspirationDiscoveryChannel,
  InspirationSubscriptionItem,
  InspirationSubscriptionSettings,
} from "../../api";
import { useInspirationDiscoveryStore } from "../inspiration.discovery.store";
import { useInspirationFollowStore } from "../inspiration.follow.store";
import { inspirationPath, routeTypeForSubscription } from "../route-state";
import { normalizeSubscriptionType } from "../../ui/subscription-type-options";

interface SubscriptionPreviewRuntimeOptions {
  defaultContentType: () => InspirationContentType;
  discoveryStore: ReturnType<typeof useInspirationDiscoveryStore>;
  followStore: ReturnType<typeof useInspirationFollowStore>;
  openTemplateModal: (item: InspirationDiscoveryChannel) => void;
  router: Router;
}

/** 订阅前预览与个人订阅设置。 */
export function useSubscriptionPreviewRuntime(options: SubscriptionPreviewRuntimeOptions) {
  const { defaultContentType, discoveryStore, followStore, openTemplateModal, router } = options;
  const subscribeModalOpen = ref(false);
  const subscribeSettings = ref<InspirationSubscriptionSettings>({});
  let previewSequence = 0;
  const subscribeType = ref<InspirationContentType>("article");
  const subscribeChannel = ref<InspirationDiscoveryChannel | null>(null);
  const subscribePreviewItems = ref<InspirationSubscriptionItem[]>([]);
  const subscribePreviewLoading = ref(false);
  const subscribePreviewError = ref("");
  const followOperatingChannelId = ref("");
  const cancelChannel = ref<InspirationDiscoveryChannel | null>(null);

  function discoveryFollow(item: InspirationDiscoveryChannel) {
    return followStore.follows.find(
      (follow) =>
        follow.followScene === "subscription" && String(follow.channelId || follow.targetId) === String(item.channelId)
    );
  }

  async function openSubscribePreview(item: InspirationDiscoveryChannel) {
    if (!item.subscriptionAvailable && !discoveryFollow(item)) return;
    const sequence = ++previewSequence;
    subscribeChannel.value = item;
    const existing = discoveryFollow(item);
    subscribeSettings.value = {
      customTitle: existing?.customTitle || "",
      category: existing?.category || "",
      isPrivate: Boolean(existing?.isPrivate),
      hideFromTimeline: Boolean(existing?.hideFromTimeline),
    };
    subscribeType.value = normalizeSubscriptionType(
      existing?.inspirationType || item.recommendedType || defaultContentType()
    );
    subscribePreviewItems.value = [];
    subscribePreviewError.value = "";
    subscribePreviewLoading.value = false;
    subscribeModalOpen.value = true;
    if (!item.followable) return;
    subscribePreviewLoading.value = true;
    try {
      const items = await previewInspirationDiscoveryChannel(item.channelId);
      if (sequence === previewSequence) subscribePreviewItems.value = items;
    } catch (error) {
      if (sequence === previewSequence)
        subscribePreviewError.value = error instanceof Error ? error.message : "频道预览加载失败";
    } finally {
      if (sequence === previewSequence) subscribePreviewLoading.value = false;
    }
  }

  function requestSubscribe(item: InspirationDiscoveryChannel) {
    if (followOperatingChannelId.value) return;
    if (discoveryFollow(item) || item.followed) {
      cancelChannel.value = item;
      return;
    }
    if (!item.subscriptionAvailable) return;
    if (!item.followable) {
      openTemplateModal(item);
      return;
    }
    void openSubscribePreview(item);
  }

  async function confirmCancelSubscription() {
    const item = cancelChannel.value;
    if (!item || followOperatingChannelId.value) return;
    followOperatingChannelId.value = String(item.channelId);
    try {
      if (!discoveryFollow(item)) await followStore.loadFollows(true);
      if (cancelChannel.value !== item) return;
      const follow = discoveryFollow(item);
      if (follow) await followStore.cancelFollow(follow.followId);
      if (cancelChannel.value !== item) return;
      discoveryStore.setChannelFollowed(item.channelId, false);
      cancelChannel.value = null;
      message.success("已取消订阅");
    } catch (error) {
      if (cancelChannel.value === item) message.error(error instanceof Error ? error.message : "取消订阅失败");
    } finally {
      followOperatingChannelId.value = "";
    }
  }

  async function confirmSubscribe() {
    const item = subscribeChannel.value;
    if (!item) return;
    const existing = discoveryFollow(item);
    if (!item.subscriptionAvailable && !existing) return;
    const channelId = String(item.channelId);
    if (followOperatingChannelId.value === channelId) return;
    const sequence = previewSequence;
    followOperatingChannelId.value = channelId;
    try {
      const selectedType = subscribeType.value;
      if (existing) {
        await followStore.updateSubscription(existing.followId, selectedType, subscribeSettings.value);
      } else {
        await followStore.followTarget(
          "channel",
          item.channelId,
          "subscription",
          selectedType,
          subscribeSettings.value
        );
      }
      if (sequence !== previewSequence) return;
      discoveryStore.setChannelFollowed(item.channelId, true);
      await followStore.prepareFirstPage(item.channelId, selectedType, !!subscribePreviewItems.value.length,
        () => sequence === previewSequence);
      if (sequence !== previewSequence) return;
      subscribeModalOpen.value = false;
      message.success("订阅已保存");
      await router.push(inspirationPath(routeTypeForSubscription(selectedType), "subscription", item.channelId));
    } catch (error) {
      if (sequence === previewSequence) message.error(error instanceof Error ? error.message : "订阅失败");
    } finally {
      followOperatingChannelId.value = "";
    }
  }

  watch(
    subscribeModalOpen,
    (open) => {
      if (!open) {
        previewSequence++;
        subscribePreviewLoading.value = false;
      }
    },
    { flush: "sync" }
  );
  watch(
    () => followStore.workspaceKey,
    () => {
      cancelChannel.value = null;
      subscribeModalOpen.value = false;
    }
  );
  onBeforeUnmount(() => {
    previewSequence++;
  });

  return {
    cancelChannel,
    confirmCancelSubscription,
    confirmSubscribe,
    discoveryFollow,
    followOperatingChannelId,
    openSubscribePreview,
    requestSubscribe,
    subscribeChannel,
    subscribeModalOpen,
    subscribePreviewError,
    subscribePreviewItems,
    subscribePreviewLoading,
    subscribeType,
    subscribeSettings,
  };
}
