import { computed, nextTick, onBeforeUnmount, ref, watch } from "vue";
import type { Router } from "vue-router";

import { getJobDetail } from "@/features/execution";
import { appMessage as message } from "@/shared/lib/notification";
import {
  createHtmlInspirationSubscription,
  importInspirationOpml,
  previewHtmlInspirationSubscription,
  previewInspirationOpml,
  recognizeInspirationSubscriptionSource,
} from "../../api";
import type {
  InspirationContentType,
  InspirationDiscoveryChannel,
  InspirationHtmlSubscriptionPreview,
  InspirationOpmlPreview,
  InspirationSourceRecognition,
} from "../../api";
import {
  buildSubscriptionTemplateFields as templateFields,
  subscriptionTemplateFieldHelp as templateFieldHelp,
  subscriptionTemplateInputId as templateFieldInputId,
  subscriptionTemplateParameterError as templateParameterError,
  subscriptionTemplateServerPrerequisite as templateServerPrerequisite,
} from "../../lib/subscription-template";
import { useInspirationDiscoveryStore } from "../inspiration.discovery.store";
import { useInspirationFollowStore } from "../inspiration.follow.store";
import { inspirationPath, routeTypeForSubscription } from "../route-state";

type AddRssStep = "source" | "feed" | "template" | "opml" | "html" | "complete";

interface SubscriptionSourceRuntimeOptions {
  defaultContentType: () => InspirationContentType;
  discoveryStore: ReturnType<typeof useInspirationDiscoveryStore>;
  followStore: ReturnType<typeof useInspirationFollowStore>;
  router: Router;
}

/** 自定义 RSS、参数模板、OPML 和 HTML 转 RSS 的统一新增来源流程。 */
export function useSubscriptionSourceRuntime(options: SubscriptionSourceRuntimeOptions) {
  const { defaultContentType, discoveryStore, followStore, router } = options;
  const addRssModalOpen = ref(false);
  const addRssStep = ref<AddRssStep>("source");
  const addRssUrl = ref("");
  const addRssName = ref("");
  const addRssType = ref<InspirationContentType>("article");
  const addRssLoading = ref(false);
  const addRssError = ref("");
  const sourceRecognition = ref<InspirationSourceRecognition | null>(null);
  const templateChannel = ref<InspirationDiscoveryChannel | null>(null);
  const templateType = ref<InspirationContentType>("article");
  const templateValues = ref<Record<string, string>>({});
  const templateCreating = ref(false);
  const templateError = ref("");
  const opmlInputRef = ref<HTMLInputElement | null>(null);
  const opmlFile = ref<File | null>(null);
  const opmlPreview = ref<InspirationOpmlPreview | null>(null);
  const opmlSelectedKeys = ref<string[]>([]);
  const opmlKeyword = ref("");
  const opmlVisibleLimit = ref(200);
  const htmlPreview = ref<InspirationHtmlSubscriptionPreview | null>(null);
  const htmlItemSelector = ref("");
  const htmlTitleSelector = ref("");
  const htmlLinkSelector = ref("");
  const htmlLinkAttribute = ref("href");
  const htmlSummarySelector = ref("");
  const htmlPublishedTimeSelector = ref("");
  const htmlPublishedTimeAttribute = ref("");
  const htmlImageSelector = ref("");
  const htmlImageAttribute = ref("");
  const completionMessage = ref("");
  const opmlImportStatus = ref("");
  let opmlImportPollTimer = 0;
  let opmlImportPollSequence = 0;

  const filteredOpmlItems = computed(() => {
    const items = opmlPreview.value?.items || [];
    const keyword = opmlKeyword.value.trim().toLowerCase();
    if (!keyword) return items;
    return items.filter((item) =>
      [item.title, item.folderPath, item.feedUrl]
        .filter(Boolean)
        .some((value) => String(value).toLowerCase().includes(keyword))
    );
  });
  const visibleOpmlItems = computed(() => filteredOpmlItems.value.slice(0, opmlVisibleLimit.value));
  const hiddenOpmlItemCount = computed(() =>
    Math.max(0, filteredOpmlItems.value.length - visibleOpmlItems.value.length)
  );

  function templateParameters(item: InspirationDiscoveryChannel) {
    return templateFields(item).map((field) => field.title);
  }

  function openTemplateModal(item: InspirationDiscoveryChannel) {
    if (!item.subscriptionAvailable) return;
    resetAddRss();
    const values: Record<string, string> = {};
    templateFields(item).forEach((field) => {
      values[field.key] = field.defaultValue;
    });
    templateChannel.value = item;
    templateType.value = defaultContentType();
    templateValues.value = values;
    templateError.value = "";
    addRssStep.value = "template";
    addRssModalOpen.value = true;
  }

  async function createTemplateFeed() {
    const item = templateChannel.value;
    if (!item || !item.subscriptionAvailable) return;
    const parameterError = templateParameterError(item, templateValues.value);
    if (parameterError) {
      templateError.value = parameterError;
      const focusField = templateFields(item).find((field) => parameterError.includes(field.title));
      void nextTick(() => {
        if (focusField) {
          document.getElementById(templateFieldInputId(focusField.key))?.focus();
        }
      });
      return;
    }
    templateCreating.value = true;
    templateError.value = "";
    try {
      const createdType = templateType.value;
      const follow = await discoveryStore.createTemplateSubscription({
        inspirationType: createdType,
        parameters: Object.fromEntries(
          Object.entries(templateValues.value)
            .map(([key, value]) => [key, value.trim()])
            .filter(([, value]) => value)
        ),
        templateChannelId: item.channelId,
      });
      addRssModalOpen.value = false;
      message.success("模板订阅已创建，首次采集任务已提交");
      await router.push(
        inspirationPath(routeTypeForSubscription(createdType), "subscription", follow.channelId || follow.targetId)
      );
    } catch (error) {
      templateError.value = error instanceof Error ? error.message : "模板订阅创建失败";
    } finally {
      templateCreating.value = false;
    }
  }

  function openCustomModal() {
    resetAddRss();
    addRssType.value = defaultContentType();
    addRssModalOpen.value = true;
  }

  function resetAddRss() {
    clearOpmlImportPolling();
    addRssStep.value = "source";
    addRssUrl.value = "";
    addRssName.value = "";
    addRssType.value = defaultContentType();
    addRssLoading.value = false;
    addRssError.value = "";
    sourceRecognition.value = null;
    templateChannel.value = null;
    templateValues.value = {};
    templateError.value = "";
    opmlFile.value = null;
    opmlPreview.value = null;
    opmlSelectedKeys.value = [];
    opmlKeyword.value = "";
    opmlVisibleLimit.value = 200;
    htmlPreview.value = null;
    htmlItemSelector.value = "";
    htmlTitleSelector.value = "";
    htmlLinkSelector.value = "";
    htmlLinkAttribute.value = "href";
    htmlSummarySelector.value = "";
    htmlPublishedTimeSelector.value = "";
    htmlPublishedTimeAttribute.value = "";
    htmlImageSelector.value = "";
    htmlImageAttribute.value = "";
    completionMessage.value = "";
    opmlImportStatus.value = "";
  }

  function returnToAddRssSource() {
    addRssStep.value = "source";
    addRssError.value = "";
  }

  async function recognizeSource() {
    if (!addRssUrl.value.trim()) {
      addRssError.value = "请输入 RSS、Atom、JSON Feed 或网站地址";
      return;
    }
    addRssLoading.value = true;
    addRssError.value = "";
    try {
      const result = await recognizeInspirationSubscriptionSource({
        inspirationType: addRssType.value,
        name: addRssName.value.trim(),
        url: addRssUrl.value.trim(),
      });
      sourceRecognition.value = result;
      addRssUrl.value = result.normalizedUrl || addRssUrl.value;
      if (!addRssName.value.trim() && result.suggestedName) {
        addRssName.value = result.suggestedName;
      }
      if (result.status === "html_convertible") {
        addRssStep.value = "html";
        return;
      }
      if (result.status === "feed_ready" || result.status === "feed_discovered") {
        addRssStep.value = "feed";
        return;
      }
      addRssError.value = result.message || "暂时无法识别这个来源";
    } catch (error) {
      addRssError.value = error instanceof Error ? error.message : "来源识别失败";
    } finally {
      addRssLoading.value = false;
    }
  }

  async function createCustomFeed() {
    if (!addRssUrl.value.trim()) {
      addRssError.value = "订阅地址不能为空";
      return;
    }
    addRssLoading.value = true;
    addRssError.value = "";
    try {
      const createdType = addRssType.value;
      const follow = await discoveryStore.createCustomSubscription({
        inspirationType: createdType,
        name: addRssName.value.trim(),
        url: addRssUrl.value.trim(),
      });
      addRssModalOpen.value = false;
      message.success("订阅已创建，首次采集任务已提交");
      await router.push(
        inspirationPath(routeTypeForSubscription(createdType), "subscription", follow.channelId || follow.targetId)
      );
    } catch (error) {
      addRssError.value = error instanceof Error ? error.message : "创建订阅失败";
    } finally {
      addRssLoading.value = false;
    }
  }

  function openOpmlStep() {
    addRssStep.value = "opml";
    addRssError.value = "";
  }

  function openHtmlStep() {
    addRssStep.value = "html";
    addRssError.value = "";
  }

  function chooseOpmlFile() {
    opmlInputRef.value?.click();
  }

  function onOpmlFileChange(event: Event) {
    const input = event.target as HTMLInputElement;
    opmlFile.value = input.files?.[0] || null;
    opmlPreview.value = null;
    opmlSelectedKeys.value = [];
    opmlKeyword.value = "";
    opmlVisibleLimit.value = 200;
    addRssError.value = "";
    input.value = "";
  }

  async function previewOpmlFile() {
    if (!opmlFile.value) {
      addRssError.value = "请选择 OPML 或 XML 文件";
      return;
    }
    addRssLoading.value = true;
    addRssError.value = "";
    try {
      const result = await previewInspirationOpml(opmlFile.value);
      opmlPreview.value = result;
      opmlVisibleLimit.value = 200;
      opmlSelectedKeys.value = result.items.filter((item) => item.status !== "duplicate").map((item) => item.itemKey);
    } catch (error) {
      addRssError.value = error instanceof Error ? error.message : "OPML 预览失败";
    } finally {
      addRssLoading.value = false;
    }
  }

  function toggleOpmlItem(itemKey: string) {
    const selected = new Set(opmlSelectedKeys.value);
    if (selected.has(itemKey)) {
      selected.delete(itemKey);
    } else {
      selected.add(itemKey);
    }
    opmlSelectedKeys.value = [...selected];
  }

  function showMoreOpmlItems() {
    opmlVisibleLimit.value += 200;
  }

  async function submitOpmlImport() {
    const preview = opmlPreview.value;
    if (!preview || !opmlSelectedKeys.value.length) {
      addRssError.value = "至少选择一个订阅来源";
      return;
    }
    addRssLoading.value = true;
    addRssError.value = "";
    try {
      const result = await importInspirationOpml({
        inspirationType: addRssType.value,
        previewToken: preview.previewToken,
        selectedKeys: opmlSelectedKeys.value,
      });
      if (!result.jobId || !result.workspaceId) {
        throw new Error("OPML 导入任务没有返回有效的任务标识");
      }
      opmlImportStatus.value = result.status || "queued";
      completionMessage.value = `${result.selectedCount} 个订阅已进入导入队列，正在创建频道和关注关系。`;
      addRssStep.value = "complete";
      startOpmlImportPolling(result.jobId, result.workspaceId);
    } catch (error) {
      addRssError.value = error instanceof Error ? error.message : "OPML 导入提交失败";
    } finally {
      addRssLoading.value = false;
    }
  }

  function clearOpmlImportPolling() {
    opmlImportPollSequence += 1;
    if (opmlImportPollTimer) {
      window.clearTimeout(opmlImportPollTimer);
      opmlImportPollTimer = 0;
    }
  }

  function recordValue(value: unknown): Record<string, unknown> {
    return value && typeof value === "object" && !Array.isArray(value) ? (value as Record<string, unknown>) : {};
  }

  function parsedJsonRecord(value: unknown): Record<string, unknown> {
    if (value && typeof value === "object" && !Array.isArray(value)) {
      return value as Record<string, unknown>;
    }
    if (typeof value !== "string" || !value.trim()) return {};
    try {
      return recordValue(JSON.parse(value));
    } catch {
      return {};
    }
  }

  function latestOpmlProgress(events: unknown) {
    if (!Array.isArray(events)) return {};
    for (let index = events.length - 1; index >= 0; index -= 1) {
      const event = recordValue(events[index]);
      const payload = recordValue(event["payload"]);
      if (Object.keys(payload).length) return payload;
    }
    return {};
  }

  function opmlProgressMessage(detail: Awaited<ReturnType<typeof getJobDetail>>) {
    const job = recordValue(detail?.job);
    const status = String(job["status"] || "");
    const progress = latestOpmlProgress(detail?.events);
    const processed = Number(progress["processed"] || 0);
    const total = Number(progress["total"] || 0);
    const succeeded = Number(progress["succeeded"] || 0);
    const failed = Number(progress["failed"] || 0);
    if (total > 0) {
      return `已处理 ${processed} / ${total} 个，成功 ${succeeded} 个，失败 ${failed} 个。`;
    }
    return status === "running" ? "正在创建订阅频道和关注关系。" : "导入任务正在等待执行。";
  }

  function startOpmlImportPolling(jobId: string | number, workspaceId: string | number) {
    clearOpmlImportPolling();
    const sequence = opmlImportPollSequence;
    const poll = async () => {
      if (sequence !== opmlImportPollSequence) return;
      try {
        const detail = await getJobDetail({ jobId, workspaceId });
        if (sequence !== opmlImportPollSequence) return;
        const job = recordValue(detail?.job);
        const status = String(job["status"] || "");
        opmlImportStatus.value = status;
        if (status === "completed") {
          const output = parsedJsonRecord(job["outputJson"]);
          const succeeded = Number(output["succeeded"] || 0);
          const failed = Number(output["failed"] || 0);
          completionMessage.value =
            failed > 0
              ? `已导入 ${succeeded} 个订阅，另有 ${failed} 个来源失败，可在任务详情查看原因。`
              : `已成功导入 ${succeeded} 个订阅，首次采集将按计划分批执行。`;
          await followStore.loadFollows(true).catch(() => undefined);
          clearOpmlImportPolling();
          return;
        }
        if (status === "failed" || status === "canceled") {
          completionMessage.value = String(
            job["message"] || (status === "canceled" ? "导入任务已取消。" : "OPML 导入失败。")
          );
          clearOpmlImportPolling();
          return;
        }
        completionMessage.value = opmlProgressMessage(detail);
      } catch {
        completionMessage.value = "导入任务仍在后台执行，正在重新获取进度。";
      }
      opmlImportPollTimer = window.setTimeout(poll, 1500);
    };
    opmlImportPollTimer = window.setTimeout(poll, 500);
  }

  function htmlPayload() {
    return {
      imageAttribute: htmlImageAttribute.value.trim(),
      imageSelector: htmlImageSelector.value.trim(),
      inspirationType: addRssType.value,
      itemSelector: htmlItemSelector.value.trim(),
      linkAttribute: htmlLinkAttribute.value.trim() || "href",
      linkSelector: htmlLinkSelector.value.trim(),
      name: addRssName.value.trim(),
      publishedTimeAttribute: htmlPublishedTimeAttribute.value.trim(),
      publishedTimeSelector: htmlPublishedTimeSelector.value.trim(),
      summarySelector: htmlSummarySelector.value.trim(),
      titleSelector: htmlTitleSelector.value.trim(),
      url: addRssUrl.value.trim(),
    };
  }

  async function previewHtmlFeed() {
    if (!addRssUrl.value.trim()) {
      addRssError.value = "请输入要转换的网页地址";
      return;
    }
    addRssLoading.value = true;
    addRssError.value = "";
    try {
      const result = await previewHtmlInspirationSubscription(htmlPayload());
      htmlPreview.value = result;
      addRssUrl.value = result.normalizedUrl || addRssUrl.value;
      if (!addRssName.value.trim()) addRssName.value = result.suggestedName;
      htmlItemSelector.value = result.itemSelector || "";
      htmlTitleSelector.value = result.titleSelector || "";
      htmlLinkSelector.value = result.linkSelector || "";
      htmlLinkAttribute.value = result.linkAttribute || "href";
      htmlSummarySelector.value = result.summarySelector || "";
      htmlPublishedTimeSelector.value = result.publishedTimeSelector || "";
      htmlPublishedTimeAttribute.value = result.publishedTimeAttribute || "";
      htmlImageSelector.value = result.imageSelector || "";
      htmlImageAttribute.value = result.imageAttribute || "";
    } catch (error) {
      addRssError.value = error instanceof Error ? error.message : "网页转 RSS 预览失败";
    } finally {
      addRssLoading.value = false;
    }
  }

  async function createHtmlFeed() {
    if (!htmlPreview.value) {
      await previewHtmlFeed();
      if (!htmlPreview.value) return;
    }
    addRssLoading.value = true;
    addRssError.value = "";
    try {
      const createdType = addRssType.value;
      const follow = await createHtmlInspirationSubscription(htmlPayload());
      followStore.upsertFollow(follow);
      addRssModalOpen.value = false;
      message.success("网页订阅已创建，首次采集任务已提交");
      await router.push(
        inspirationPath(routeTypeForSubscription(createdType), "subscription", follow.channelId || follow.targetId)
      );
    } catch (error) {
      addRssError.value = error instanceof Error ? error.message : "网页订阅创建失败";
    } finally {
      addRssLoading.value = false;
    }
  }

  watch(opmlKeyword, () => {
    opmlVisibleLimit.value = 200;
  });
  onBeforeUnmount(clearOpmlImportPolling);

  return {
    addRssError,
    addRssLoading,
    addRssModalOpen,
    addRssName,
    addRssStep,
    addRssType,
    addRssUrl,
    chooseOpmlFile,
    completionMessage,
    createCustomFeed,
    createHtmlFeed,
    createTemplateFeed,
    filteredOpmlItems,
    hiddenOpmlItemCount,
    htmlImageAttribute,
    htmlImageSelector,
    htmlItemSelector,
    htmlLinkAttribute,
    htmlLinkSelector,
    htmlPreview,
    htmlPublishedTimeAttribute,
    htmlPublishedTimeSelector,
    htmlSummarySelector,
    htmlTitleSelector,
    onOpmlFileChange,
    openCustomModal,
    openHtmlStep,
    openOpmlStep,
    openTemplateModal,
    opmlFile,
    opmlImportStatus,
    opmlInputRef,
    opmlKeyword,
    opmlPreview,
    opmlSelectedKeys,
    previewHtmlFeed,
    previewOpmlFile,
    recognizeSource,
    resetAddRss,
    returnToAddRssSource,
    showMoreOpmlItems,
    sourceRecognition,
    submitOpmlImport,
    templateChannel,
    templateCreating,
    templateError,
    templateFieldHelp,
    templateFieldInputId,
    templateFields,
    templateParameters,
    templateServerPrerequisite,
    templateType,
    templateValues,
    toggleOpmlItem,
    visibleOpmlItems,
  };
}
