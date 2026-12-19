<script setup lang="ts">
import { computed, onMounted } from "vue";
import { useRoute, useRouter } from "vue-router";
import {
  ArrowLeft,
  Check,
  ChevronRight,
  CirclePlus,
  Download,
  Eye,
  FileUp,
  Globe,
  HelpCircle,
  LoaderCircle,
  Rss,
  Search,
  Settings2,
  Users,
  Wrench,
} from "lucide-vue-next";

import {
  AppAlert,
  AppButton,
  AppEmpty,
  AppInput,
  AppInputPassword,
  AppModal,
  AppSegmented,
  AppSelect,
  AppTooltip,
} from "@/shared/ui";
import { PlatformAvatar } from "@/entities/platform";
import { useInspirationDiscoveryStore } from "../model/inspiration.discovery.store";
import { useInspirationFollowStore } from "../model/inspiration.follow.store";
import { useSubscriptionDiscoveryCatalogRuntime } from "../model/runtime/useSubscriptionDiscoveryCatalogRuntime";
import { useSubscriptionPreviewRuntime } from "../model/runtime/useSubscriptionPreviewRuntime";
import { useSubscriptionSourceRuntime } from "../model/runtime/useSubscriptionSourceRuntime";
import { subscriptionChannelDescription } from "../lib/subscription-channel-description";
import { subscriptionOpml } from "../lib/subscription-opml";
import type { InspirationContentType } from "../api";
import SubscriptionTypePreviewModal from "./SubscriptionTypePreviewModal.vue";
import SubscriptionTypePreview from "./SubscriptionTypePreview.vue";
import SubscriptionSettingsFields from "./SubscriptionSettingsFields.vue";
import {
  SUBSCRIPTION_TYPE_OPTIONS,
  normalizeSubscriptionType,
  subscriptionTypeLabel,
} from "./subscription-type-options";

const route = useRoute();
const router = useRouter();
const discoveryStore = useInspirationDiscoveryStore();
const followStore = useInspirationFollowStore();
const canExportSubscriptions = computed(() =>
  followStore.follows.some((item) => item.followScene === "subscription" && item.sourceUrl?.startsWith("rsshub://"))
);
const TYPE_OPTIONS = SUBSCRIPTION_TYPE_OPTIONS;
const POPULAR_TYPE_OPTIONS = [{ label: "全部", value: "all" }, ...TYPE_OPTIONS];
const DISCOVERY_MODE_OPTIONS = [
  { label: "高热", value: "popular" },
  { label: "分类", value: "category" },
];

const catalogRuntime = useSubscriptionDiscoveryCatalogRuntime({
  discoveryStore,
  route,
  router,
});
const {
  popularType,
  backToPlatforms,
  defaultContentType,
  discoveryHasItems,
  discoveryHasMore,
  discoveryLoaderRef,
  discoveryMode,
  discoverySearchPlaceholder,
  initializeCatalog,
  openPlatform,
  pageHeading,
  routeState,
  searchKeyword,
  selectCategory,
  selectedPlatform,
  showCategoryDirectory,
  showPlatforms,
  submitSearch,
  switchDiscoveryMode,
  switchPopularType,
} = catalogRuntime;

const sourceRuntime = useSubscriptionSourceRuntime({
  defaultContentType,
  discoveryStore,
  followStore,
  router,
});
const {
  addRssError,
  addRssLoading,
  addRssModalOpen,
  addRssName,
  addRssStep,
  addRssType,
  addRssUrl,
  subscriptionSettings,
  subscriptionCategories,
  existingSubscription,
  sourcePreviewItems,
  allFilteredOpmlSelected,
  opmlFallbackCount,
  selectFilteredOpml,
  opmlFailures,
  opmlFailuresTruncated,
  opmlJobId,
  opmlTypeOverrides,
  chooseOpmlFile,
  completionMessage,
  createCustomFeed,
  createTemplateFeed,
  hiddenOpmlItemCount,
  onOpmlFileChange,
  openCustomModal,
  sourceOptions,
  sourceOptionsLoading,
  reloadSourceOptions,
  openOpmlStep,
  openTransformStep,
  transformPage,
  transformRules,
  transformFields,
  openTemplateModal,
  opmlFile,
  opmlImportStatus,
  opmlInputRef,
  opmlKeyword,
  opmlPreview,
  opmlSelectedKeys,
  previewOpmlFile,
  recognizeSource,
  chooseFeed,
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
} = sourceRuntime;

const previewRuntime = useSubscriptionPreviewRuntime({
  defaultContentType,
  discoveryStore,
  followStore,
  openTemplateModal,
  router,
});
const {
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
} = previewRuntime;

function contentType(value: unknown) {
  return normalizeSubscriptionType(value);
}

function typeLabel(value: InspirationContentType | undefined) {
  return subscriptionTypeLabel(value);
}

function exportOpml() {
  const url = URL.createObjectURL(
    new Blob([subscriptionOpml(followStore.follows)], { type: "text/xml;charset=utf-8" })
  );
  const link = document.createElement("a");
  link.href = url;
  link.download = "pip-studio.opml";
  link.click();
  window.setTimeout(() => URL.revokeObjectURL(url), 1000);
}

onMounted(async () => {
  await Promise.all([followStore.loadFollows().catch(() => undefined), initializeCatalog()]);
});
</script>

<template>
  <section class="inspiration-discovery" :aria-busy="discoveryStore.loading">
    <div class="inspiration-discovery-search">
      <div class="inspiration-discovery-search-control studio-workspace-search-group">
        <label class="studio-workspace-search">
          <Search aria-hidden="true" />
          <AppInput
            v-model:value="searchKeyword"
            type="search"
            :placeholder="discoverySearchPlaceholder"
            aria-label="搜索订阅目录"
            @keydown.enter.prevent="submitSearch"
          />
        </label>
        <AppButton
          type="primary"
          class="inspiration-discovery-search-action studio-workspace-button-4char"
          @click="submitSearch"
        >
          搜索
        </AppButton>
      </div>
      <div class="inspiration-discovery-actions flex items-center gap-2">
        <AppButton @click="openCustomModal">
          <Rss aria-hidden="true" />
          添加 RSS
        </AppButton>
        <AppButton :disabled="!canExportSubscriptions" @click="exportOpml">
          <Download aria-hidden="true" />
          导出 OPML
        </AppButton>
      </div>
    </div>

    <div class="inspiration-discovery-controls">
      <div>
        <AppButton v-if="discoveryMode === 'platform'" type="text" @click="backToPlatforms">
          <ArrowLeft aria-hidden="true" />
          返回平台
        </AppButton>
        <AppSegmented
          v-else
          class="inspiration-discovery-mode-tabs"
          aria-label="订阅目录模式"
          :options="DISCOVERY_MODE_OPTIONS"
          :value="discoveryMode === 'search' ? 'category' : discoveryMode"
          @update:value="switchDiscoveryMode"
        />
      </div>
      <div class="inspiration-discovery-heading">
        <strong>{{ pageHeading }}</strong>
        <span v-if="discoveryMode === 'platform'">
          {{ discoveryStore.channelsTotal }} 个 RSS 频道
        </span>
      </div>
    </div>

    <AppSegmented
      v-if="discoveryMode === 'popular' && !routeState.keyword"
      class="inspiration-discovery-type-tabs"
      aria-label="高热 RSS 灵感类型"
      :options="POPULAR_TYPE_OPTIONS"
      :value="popularType"
      @update:value="switchPopularType"
    />

    <AppAlert v-if="discoveryStore.error" type="error" show-icon :message="discoveryStore.error" />
    <div
      v-if="showCategoryDirectory"
      class="inspiration-category-directory"
      :aria-busy="discoveryStore.loading"
    >
      <button
        v-for="category in discoveryStore.categories"
        :key="category.key"
        type="button"
        class="inspiration-category-card"
        @click="selectCategory(category.key)"
      >
        <span>
          <strong>{{ category.label }}</strong>
          <small v-if="routeState.subscriptionTypeKey === category.key" role="status">正在加载平台…</small>
          <small v-else>{{ category.platformCount }} 个平台</small>
        </span>
        <ChevronRight aria-hidden="true" />
      </button>
    </div>

    <template v-else-if="showPlatforms">
      <div v-if="discoveryStore.platforms.length" class="inspiration-platform-directory">
        <button
          v-for="platform in discoveryStore.platforms"
          :key="platform.platformId"
          type="button"
          class="inspiration-platform-card"
          @click="openPlatform(platform)"
        >
          <PlatformAvatar :name="platform.platformName" :src="platform.logoSourceUrl" size="large" />
          <span class="inspiration-platform-copy">
            <strong>{{ platform.platformKey === "rss" ? "独立站点 RSS" : platform.platformName }}</strong>
            <small>{{ platform.channelCount }} 个频道 · {{ platform.subscriberCount }} 个工作区订阅</small>
            <span>
              {{
                platform.subscriptionTypeKeys
                  .map((key) => discoveryStore.categories.find((item) => item.key === key)?.label || key)
                  .join(" / ")
              }}
            </span>
          </span>
          <ChevronRight aria-hidden="true" />
        </button>
      </div>
      <AppEmpty
        v-else-if="!discoveryStore.loading"
        description="没有找到匹配的 RSS 平台，可以调整筛选或添加公开 RSS。"
      />
    </template>

    <template v-else>
      <div v-if="discoveryStore.channels.length" class="inspiration-discovery-list">
        <article v-for="item in discoveryStore.channels" :key="item.channelId" class="inspiration-discovery-item">
          <PlatformAvatar
            :name="item.channelName || item.platformName"
            :src="item.iconSourceUrl"
            :fallback-src="item.logoSourceUrl"
            size="large"
          />
          <div class="inspiration-discovery-copy">
            <div>
              <h2>{{ item.channelName }}</h2>
              <span>{{ !item.subscriptionAvailable ? "暂不可用" : templateParameters(item).length ? "需填参数" : "可直接订阅" }}</span>
              <span v-if="item.subscriptionAvailable && item.followable && !item.hasSnapshot">尚未验证</span>
              <span>{{ typeLabel(item.recommendedType) }}</span>
            </div>
            <p>{{ subscriptionChannelDescription(item) }}</p>
            <small v-if="templateParameters(item).length">
              <template v-if="discoveryMode === 'popular' && !routeState.keyword">
                {{ item.platformName }} · {{ item.subscriberCount }} 个工作区订阅 ·
              </template>
              需要参数：{{ templateParameters(item).join("、") }}
            </small>
            <small v-else> {{ item.platformKey === "rss" ? (item.homeUrl || "独立站点") : item.platformName || "自定义 RSS" }} · {{ item.subscriberCount }} 个工作区订阅 </small>
          </div>
          <div class="inspiration-discovery-actions">
            <AppButton
              v-if="item.followable && item.subscriptionAvailable"
              type="text"
              @click="openSubscribePreview(item)"
            >
              <Eye aria-hidden="true" />
              预览
            </AppButton>
            <AppButton
              :type="
                !item.subscriptionAvailable
                  ? 'default'
                  : item.followed
                    ? 'default'
                    : item.followable || templateFields(item).length === 0
                      ? 'primary'
                      : 'default'
              "
              :disabled="!item.subscriptionAvailable && !discoveryFollow(item)"
              :loading="followOperatingChannelId === String(item.channelId)"
              @click="requestSubscribe(item)"
            >
              <Wrench v-if="!item.subscriptionAvailable" aria-hidden="true" />
              <Check v-else-if="item.followed" aria-hidden="true" />
              <CirclePlus v-else-if="item.followable || templateFields(item).length === 0" aria-hidden="true" />
              <Settings2 v-else aria-hidden="true" />
              {{
                discoveryFollow(item)
                  ? "订阅设置"
                  : !item.subscriptionAvailable
                    ? "维护中"
                    : item.followed
                      ? "已订阅"
                      : item.followable || templateFields(item).length === 0
                        ? "订阅"
                        : "填写参数"
              }}
            </AppButton>
          </div>
        </article>
      </div>
      <AppEmpty
        v-else-if="!discoveryStore.loading"
        :description="
          discoveryMode === 'popular' ? '暂时没有可展示的高热 RSS 频道。' : '该平台暂时没有可展示的 RSS 频道。'
        "
      />
    </template>

    <div
      v-if="!showCategoryDirectory && discoveryHasItems && discoveryHasMore"
      ref="discoveryLoaderRef"
      class="inspiration-infinite-sentinel"
      aria-live="polite"
    >
      <span v-if="discoveryStore.loading">正在加载更多订阅</span>
    </div>

    <SubscriptionTypePreviewModal
      :open="subscribeModalOpen"
      :title="subscribeChannel && discoveryFollow(subscribeChannel) ? '订阅设置' : '预览并订阅'"
      description="系统会推荐展示类型，你可以根据实际内容调整。RSS 频道本身不会重复创建。"
      :confirm-loading="Boolean(followOperatingChannelId)"
      :ok-text="subscribeChannel && discoveryFollow(subscribeChannel) ? '保存设置' : '确认订阅'"
      :channel-name="subscribeChannel?.channelName"
      :platform-name="subscribeChannel?.platformName"
      :icon-source-url="subscribeChannel?.iconSourceUrl"
      :platform-logo-url="subscribeChannel?.logoSourceUrl"
      :channel-meta="`${subscribeChannel?.platformName || 'RSS 频道'} · ${subscribeChannel?.subscriberCount || 0} 个工作区订阅`"
      :recommended-type="subscribeChannel?.recommendedType"
      :recommendation-reason="subscribeChannel?.recommendationReason"
      :selected-type="subscribeType"
      :preview-items="subscribePreviewItems"
      :preview-loading="subscribePreviewLoading"
      :preview-error="subscribePreviewError"
      empty-text="暂时没有已采集样本，订阅后会立即执行首次采集。"
      @confirm="confirmSubscribe"
      @update:selected-type="subscribeType = $event"
      @update:open="subscribeModalOpen = $event"
    >
      <template #settings>
        <SubscriptionSettingsFields
          v-model="subscribeSettings"
          :categories="subscriptionCategories"
          :suggested-name="subscribeChannel?.channelName"
        />
      </template>
    </SubscriptionTypePreviewModal>

    <AppModal
      :open="addRssModalOpen"
      title="添加 RSS"
      size="lg"
      body-class="inspiration-add-rss-modal-body"
      @cancel="resetAddRss"
      @update:open="addRssModalOpen = $event"
    >
      <div class="inspiration-add-rss">
        <template v-if="sourceOptions?.sourceCreationEnabled">
          <button
            v-if="addRssStep !== 'source' && addRssStep !== 'complete'"
            type="button"
            class="inspiration-add-rss-back"
            @click="returnToAddRssSource"
          >
            <ArrowLeft aria-hidden="true" />
            返回添加方式
          </button>

          <div v-if="addRssStep === 'source'" class="inspiration-add-rss-source">
            <label>
              <span>网页、RSS 或 RSSHub 地址</span>
              <div class="inspiration-add-rss-url">
                <AppInput
                  v-model:value="addRssUrl"
                  type="url"
                  placeholder="粘贴网址、RSS / Atom 或 rsshub:// 地址"
                  @keydown.enter.prevent="recognizeSource"
                />
                <AppButton type="primary" :loading="addRssLoading" @click="recognizeSource"> 识别来源 </AppButton>
              </div>
            </label>
            <div v-if="sourceRecognition?.status === 'choose_feed'" class="grid gap-2">
              <strong>此网页提供多个订阅源，请选择一个预览</strong>
              <AppButton v-for="url in sourceRecognition.feedChoices" :key="url" :disabled="addRssLoading"
                class="overflow-hidden" @click="chooseFeed(url)"><span class="truncate">{{ url }}</span></AppButton>
            </div>
            <div class="inspiration-add-rss-alternatives">
              <span>其他添加方式</span>
              <div>
                <button type="button" :disabled="!sourceOptions.webTransformEnabled" @click="openTransformStep">
                  <Globe aria-hidden="true" />
                  <span>
                    <strong>网页转 RSS</strong>
                    <small>{{ sourceOptions.webTransformEnabled ? "用 CSS 选择器订阅网页列表" : "当前实例未开启，仍可自动识别网页订阅源" }}</small>
                  </span>
                  <ChevronRight aria-hidden="true" />
                </button>
                <button v-if="sourceOptions.opmlImportEnabled" type="button" @click="openOpmlStep">
                  <FileUp aria-hidden="true" />
                  <span>
                    <strong>导入 OPML</strong>
                    <small>批量导入 RSS、Atom 和 RSSHub</small>
                  </span>
                  <ChevronRight aria-hidden="true" />
                </button>
              </div>
            </div>
          </div>

          <div v-else-if="addRssStep === 'transform'" class="inspiration-custom-form">
            <div class="inspiration-add-rss-step-heading">
              <strong>网页转 RSS</strong>
              <span>仅需网页地址和列表项。其他选择器在每个列表项内匹配，留空时取列表项文本和首个链接。</span>
            </div>
            <label>
              <span>网页地址</span>
              <AppInput v-model:value="transformPage" type="url" placeholder="https://example.com/news" />
            </label>
            <div class="grid grid-cols-1 gap-3 sm:grid-cols-2">
              <label v-for="field in transformFields" :key="field.key">
                <span>{{ field.label }}{{ field.key === "item" ? "（必填）" : "" }}</span>
                <AppInput
                  v-model:value="transformRules[field.key]"
                  :placeholder="field.example"
                  :maxlength="200"
                  @keydown.enter.prevent="recognizeSource"
                />
              </label>
            </div>
          </div>

          <div v-else-if="addRssStep === 'feed'" class="inspiration-custom-form">
            <AppAlert
              v-if="existingSubscription"
              type="info"
              show-icon
              message="已订阅此来源，本次保存将更新你的订阅设置"
            />
            <label>
              <span>订阅地址</span>
              <AppInput v-model:value="addRssUrl" disabled />
            </label>
            <SubscriptionTypePreview
              :selected-type="addRssType"
              :channel-name="sourceRecognition?.suggestedName"
              :channel-meta="sourceRecognition?.homeUrl || 'RSS 频道'"
              :icon-source-url="sourceRecognition?.iconUrl"
              :recommended-type="sourceRecognition?.recommendedType"
              :preview-items="sourcePreviewItems"
              :preview-error="sourceRecognition?.status === 'feed_pending' ? sourceRecognition.message : ''"
              recommendation-reason=""
              empty-text="此订阅源暂时没有内容，仍可订阅。"
              @update:selected-type="addRssType = $event"
            >
              <template #settings>
                <SubscriptionSettingsFields
                  v-model="subscriptionSettings"
                  :categories="subscriptionCategories"
                  :suggested-name="sourceRecognition?.suggestedName"
                />
              </template>
            </SubscriptionTypePreview>
          </div>

          <div v-else-if="addRssStep === 'template'" class="inspiration-custom-form inspiration-template-form">
            <div class="inspiration-add-rss-step-heading">
              <strong>{{ templateChannel?.channelName }}</strong>
              <span>填写参数后，系统会自动拼接并验证 RSS 地址。</span>
            </div>
            <AppAlert
              v-if="templateServerPrerequisite(templateChannel)"
              type="warning"
              show-icon
              :message="templateServerPrerequisite(templateChannel)"
            />
            <label v-for="field in templateFields(templateChannel)" :key="field.key">
              <span class="inspiration-template-field-label">
                <span>{{ field.title }}</span>
                <small>{{ field.required ? "必填" : field.anyOfRequired ? "任选一项" : "可选" }}</small>
                <AppTooltip :title="templateFieldHelp(field)" placement="right">
                  <button
                    type="button"
                    class="inspiration-template-field-help-trigger"
                    :aria-label="`查看${field.title}填写说明`"
                  >
                    <HelpCircle aria-hidden="true" />
                  </button>
                </AppTooltip>
              </span>
              <AppSelect
                v-if="field.options.length"
                :id="templateFieldInputId(field.key)"
                :value="templateValues[field.key]"
                :options="field.options"
                size="large"
                :placeholder="field.placeholder"
                @update:value="templateValues[field.key] = String($event || '')"
              />
              <AppInput
                v-else-if="!field.sensitive"
                :id="templateFieldInputId(field.key)"
                v-model:value="templateValues[field.key]"
                :placeholder="field.placeholder"
              />
              <AppInputPassword
                v-else
                :id="templateFieldInputId(field.key)"
                v-model:value="templateValues[field.key]"
                :placeholder="field.placeholder"
              />
            </label>
            <label>
              <span>灵感类型</span>
              <AppSelect
                :value="templateType"
                :options="TYPE_OPTIONS"
                size="large"
                @update:value="templateType = contentType($event)"
              />
            </label>
            <AppAlert v-if="templateError" type="error" show-icon :message="templateError" />
          </div>

          <div v-else-if="addRssStep === 'opml'" class="inspiration-add-rss-opml">
            <div class="inspiration-add-rss-step-heading">
              <strong>导入 OPML</strong>
              <span>导入时保留文件中每个订阅的灵感类型，可在预览中逐项调整。</span>
            </div>
            <details class="inspiration-opml-export-help">
              <summary>还没有 OPML 文件？</summary>
              <p>打开原阅读器的设置，搜索“导出”“Import & Export”或“OPML”，导出订阅后回到这里选择文件。</p>
              <ul>
                <li><strong>Folo</strong><span>在设置的导入与导出区域下载 OPML。</span></li>
                <li><strong>Feedly</strong><span>在订阅源管理区域选择导出 OPML。</span></li>
                <li><strong>Inoreader</strong><span>在偏好设置的导入、导出与备份区域导出订阅。</span></li>
              </ul>
            </details>
            <input
              ref="opmlInputRef"
              class="sr-only"
              type="file"
              accept=".opml,.xml,text/xml,application/xml"
              @change="onOpmlFileChange"
            />
            <button type="button" class="inspiration-opml-file" @click="chooseOpmlFile">
              <FileUp aria-hidden="true" />
              <span>
                <strong>{{ opmlFile?.name || "选择 OPML 或 XML 文件" }}</strong>
                <small
                  >文件最大 5 MB<span v-if="sourceOptions"
                    >，单次最多 {{ sourceOptions.opmlMaxFeeds }} 个订阅源</span
                  ></small
                >
              </span>
            </button>
            <div v-if="opmlPreview" class="inspiration-opml-preview">
              <div>
                <strong>{{ opmlPreview.importableCount }} 个可导入</strong>
                <span> 已存在 {{ opmlPreview.existingCount }} 个，重复 {{ opmlPreview.duplicateCount }} 个 </span>
                <span v-if="opmlPreview.invalidCount">无效 {{ opmlPreview.invalidCount }} 个</span>
              </div>
              <AppInput
                v-if="opmlPreview.items.length > 20"
                v-model:value="opmlKeyword"
                type="search"
                placeholder="搜索频道名称、目录或订阅地址"
                aria-label="搜索 OPML 预览条目"
              />
              <label class="inspiration-opml-select-all">
                <input
                  type="checkbox"
                  :checked="allFilteredOpmlSelected"
                  @change="selectFilteredOpml(($event.target as HTMLInputElement).checked)"
                />
                全选当前筛选结果（已选 {{ opmlSelectedKeys.length }}）
              </label>
              <ul>
                <li v-for="item in visibleOpmlItems" :key="`${item.itemKey}-${item.status}`">
                  <label>
                    <input
                      type="checkbox"
                      :checked="opmlSelectedKeys.includes(item.itemKey)"
                      :disabled="!['ready', 'existing'].includes(item.status)"
                      @change="toggleOpmlItem(item.itemKey)"
                    />
                    <span>
                      <strong>{{ item.title }}</strong>
                      <small>{{ item.folderPath || item.feedUrl }}</small>
                      <small v-if="item.reason">{{ item.reason }}</small>
                    </span>
                    <em>
                      {{
                        item.status === "existing"
                          ? "已存在"
                          : item.status === "duplicate"
                            ? "重复"
                            : item.status === "ready"
                              ? "可导入"
                              : "无效"
                      }}
                    </em>
                  </label>
                  <AppSelect
                    v-if="['ready', 'existing'].includes(item.status)"
                    class="inspiration-opml-type"
                    :value="opmlTypeOverrides[item.itemKey] || item.inspirationType || addRssType"
                    :options="TYPE_OPTIONS"
                    :aria-label="`${item.title}的灵感类型`"
                    @update:value="opmlTypeOverrides[item.itemKey] = contentType($event)"
                  />
                </li>
              </ul>
              <button
                v-if="hiddenOpmlItemCount > 0"
                type="button"
                class="inspiration-opml-show-more"
                @click="showMoreOpmlItems"
              >
                再显示 {{ Math.min(200, hiddenOpmlItemCount) }} 条
              </button>
            </div>
            <label v-if="opmlFallbackCount" class="inspiration-add-rss-type">
              <span>为 {{ opmlFallbackCount }} 个未标注类型的订阅选择默认类型</span>
              <AppSelect
                :value="addRssType"
                :options="TYPE_OPTIONS"
                size="large"
                @update:value="addRssType = contentType($event)"
              />
            </label>
          </div>

          <div v-else class="inspiration-add-rss-complete">
            <span>
              <Check v-if="opmlImportStatus === 'completed'" aria-hidden="true" />
              <LoaderCircle
                v-else-if="!['failed', 'canceled'].includes(opmlImportStatus)"
                class="animate-spin"
                aria-hidden="true"
              />
              <Rss v-else aria-hidden="true" />
            </span>
            <strong>
              {{
                opmlImportStatus === "completed"
                  ? "OPML 导入完成"
                  : opmlImportStatus === "failed"
                    ? "OPML 导入失败"
                    : opmlImportStatus === "canceled"
                      ? "OPML 导入已取消"
                      : "正在导入 OPML"
              }}
            </strong>
            <p>{{ completionMessage }}</p>
            <small v-if="opmlImportStatus === 'completed'">导入数量指已保存的订阅。首次采集后，频道内会显示实际读取到的内容。</small>
            <small v-if="opmlJobId">任务 {{ opmlJobId }}</small>
            <small v-if="opmlFailuresTruncated"
              >显示前 {{ opmlFailures.length }} 条失败原因，另有 {{ opmlFailuresTruncated }} 条未展开</small
            >
            <ul v-if="opmlFailures.length" class="inspiration-opml-failures">
              <li v-for="(failure, index) in opmlFailures" :key="index">
                <strong>{{ failure.title }}</strong
                ><span>{{ failure.reason }}</span>
              </li>
            </ul>
          </div>
        </template>
        <div v-else class="inspiration-custom-form">
          <p v-if="sourceOptionsLoading" role="status">正在读取新增渠道设置…</p>
          <AppAlert
            v-else-if="sourceOptions"
            type="info"
            show-icon
            message="管理员已暂停新增渠道，已有订阅仍可正常使用"
          />
          <AppButton v-else @click="reloadSourceOptions">重新加载</AppButton>
        </div>
        <AppAlert v-if="addRssError" type="error" show-icon :message="addRssError" />
      </div>

      <template #footer>
        <AppButton
          v-if="!sourceOptions?.sourceCreationEnabled || addRssStep === 'source'"
          @click="addRssModalOpen = false"
        >
          关闭
        </AppButton>
        <template v-else-if="addRssStep === 'feed'">
          <AppButton @click="returnToAddRssSource">返回</AppButton>
          <AppButton type="primary" :loading="addRssLoading" :disabled="!sourceRecognition" @click="createCustomFeed">
            {{ existingSubscription ? "保存订阅" : "添加并订阅" }}
          </AppButton>
        </template>
        <template v-else-if="addRssStep === 'transform'">
          <AppButton @click="returnToAddRssSource">返回</AppButton>
          <AppButton type="primary" :loading="addRssLoading" @click="recognizeSource">预览转换结果</AppButton>
        </template>
        <template v-else-if="addRssStep === 'template'">
          <AppButton @click="returnToAddRssSource">返回</AppButton>
          <AppButton type="primary" :loading="templateCreating" @click="createTemplateFeed"> 预览来源 </AppButton>
        </template>
        <template v-else-if="addRssStep === 'opml'">
          <AppButton @click="returnToAddRssSource">返回</AppButton>
          <AppButton v-if="!opmlPreview" type="primary" :loading="addRssLoading" @click="previewOpmlFile">
            预览文件
          </AppButton>
          <AppButton
            v-else
            type="primary"
            :loading="addRssLoading"
            :disabled="!opmlSelectedKeys.length"
            @click="submitOpmlImport"
          >
            导入 {{ opmlSelectedKeys.length }} 个订阅
          </AppButton>
        </template>
        <AppButton v-else type="primary" @click="addRssModalOpen = false"> 完成 </AppButton>
      </template>
    </AppModal>
  </section>
</template>
