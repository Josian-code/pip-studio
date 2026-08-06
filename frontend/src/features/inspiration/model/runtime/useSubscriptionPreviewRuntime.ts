import { ref } from "vue";
import type { Router } from "vue-router";

import { appMessage as message } from "@/shared/lib/notification";
import { previewInspirationDiscoveryChannel } from "../../api";
import type {
  InspirationContentType,
  InspirationDiscoveryChannel,
  InspirationSubscriptionItem,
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

/** 订阅前预览、直接订阅和取消订阅交互。 */
export function useSubscriptionPreviewRuntime(options: SubscriptionPreviewRuntimeOptions) {
  const {
    defaultContentType,
    discoveryStore,
    followStore,
    openTemplateModal,
    router,
  } = options;
  const subscribeModalOpen = ref(false);
  const subscribeType = ref<InspirationContentType>("article");
  const subscribeChannel = ref<InspirationDiscoveryChannel | null>(null);
  const subscribePreviewItems = ref<InspirationSubscriptionItem[]>([]);
  const subscribePreviewLoading = ref(false);
  const subscribePreviewError = ref("");
  const followOperatingChannelId = ref("");

  function discoveryFollow(item: InspirationDiscoveryChannel) {
    return followStore.follows.find(
      (follow) =>
        follow.followScene === "subscription" && String(follow.channelId || follow.targetId) === String(item.channelId)
    );
  }

  async function openSubscribePreview(item: InspirationDiscoveryChannel) {
    if (!item.subscriptionAvailable) return;
    subscribeChannel.value = item;
    subscribeType.value = normalizeSubscriptionType(item.recommendedType || defaultContentType());
    subscribePreviewItems.value = [];
    subscribePreviewError.value = "";
    subscribeModalOpen.value = true;
    if (!item.followable) return;
    subscribePreviewLoading.value = true;
    try {
      subscribePreviewItems.value = await previewInspirationDiscoveryChannel(item.channelId, 6);
    } catch (error) {
      subscribePreviewError.value = error instanceof Error ? error.message : "频道预览加载失败";
    } finally {
      subscribePreviewLoading.value = false;
    }
  }

  function requestSubscribe(item: InspirationDiscoveryChannel) {
    if (!item.subscriptionAvailable) return;
    const follow = discoveryFollow(item);
    if (follow) {
      void toggleExistingFollow(item, follow.followId);
      return;
    }
    if (!item.followable) {
      openTemplateModal(item);
      return;
    }
    void openSubscribePreview(item);
  }

  async function toggleExistingFollow(item: InspirationDiscoveryChannel, followId: string | number) {
    const channelId = String(item.channelId);
    if (followOperatingChannelId.value === channelId) return;
    followOperatingChannelId.value = channelId;
    try {
      await followStore.cancelFollow(followId);
      discoveryStore.setChannelFollowed(item.channelId, false);
      message.success("已取消订阅");
    } catch (error) {
      message.error(error instanceof Error ? error.message : "取消订阅失败");
    } finally {
      followOperatingChannelId.value = "";
    }
  }

  async function confirmSubscribe() {
    const item = subscribeChannel.value;
    if (!item || !item.subscriptionAvailable) return;
    const channelId = String(item.channelId);
    if (followOperatingChannelId.value === channelId) return;
    followOperatingChannelId.value = channelId;
    try {
      const selectedType = subscribeType.value;
      await followStore.followTarget("channel", item.channelId, "subscription", selectedType);
      discoveryStore.setChannelFollowed(item.channelId, true);
      subscribeModalOpen.value = false;
      message.success("订阅成功，系统将开始采集该频道");
      await router.push(inspirationPath(routeTypeForSubscription(selectedType), "subscription", item.channelId));
    } catch (error) {
      message.error(error instanceof Error ? error.message : "订阅失败");
    } finally {
      followOperatingChannelId.value = "";
    }
  }

  return {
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
  };
}
