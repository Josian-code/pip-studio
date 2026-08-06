<script setup lang="ts">
import { onMounted } from "vue";
import { useRoute, useRouter } from "vue-router";
import {
  ArrowLeft,
  Check,
  ChevronRight,
  CirclePlus,
  Eye,
  FileUp,
  Globe2,
  HelpCircle,
  LoaderCircle,
  Rss,
  Search,
  Settings2,
  Users,
  WandSparkles,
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
import type { InspirationContentType } from "../api";
import SubscriptionTypePreviewModal from "./SubscriptionTypePreviewModal.vue";
import {
  SUBSCRIPTION_TYPE_OPTIONS,
  normalizeSubscriptionType,
  subscriptionTypeLabel,
} from "./subscription-type-options";

const route = useRoute();
const router = useRouter();
const discoveryStore = useInspirationDiscoveryStore();
const followStore = useInspirationFollowStore();
const TYPE_OPTIONS = SUBSCRIPTION_TYPE_OPTIONS;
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
  activeDiscoveryType,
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
  chooseOpmlFile,
  completionMessage,
  createCustomFeed,
  createHtmlFeed,
  createTemplateFeed,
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
} = previewRuntime;

function contentType(value: unknown) {
  return normalizeSubscriptionType(value);
}

function typeLabel(value: InspirationContentType | undefined) {
  return subscriptionTypeLabel(value);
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
      <AppButton class="inspiration-discovery-add-action" @click="openCustomModal">
        <Rss aria-hidden="true" />
        添加 RSS
      </AppButton>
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
        <span v-if="discoveryMode === 'platform' || discoveryMode === 'popular'">
          {{ discoveryStore.channelsTotal }} 个 RSS 频道
        </span>
      </div>
    </div>

    <AppSegmented
      v-if="discoveryMode === 'popular' && !routeState.keyword"
      class="inspiration-discovery-type-tabs"
      aria-label="高热 RSS 灵感类型"
      :options="TYPE_OPTIONS"
      :value="activeDiscoveryType"
      @update:value="switchPopularType"
    />

    <AppAlert
      v-if="discoveryStore.error"
      type="error"
      show-icon
      :message="discoveryStore.error"
    />
    <div
      v-if="showCategoryDirectory && discoveryStore.categories.length"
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
          <small>{{ category.platformCount }} 个平台</small>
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
            <strong>{{ platform.platformName }}</strong>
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
        <article
          v-for="item in discoveryStore.channels"
          :key="item.channelId"
          class="inspiration-discovery-item"
        >
          <PlatformAvatar
            :name="item.platformName || item.channelName"
            :src="item.iconSourceUrl || item.logoSourceUrl"
            size="large"
          />
          <div class="inspiration-discovery-copy">
            <div>
              <h2>{{ item.channelName }}</h2>
              <span>{{ typeLabel(item.recommendedType) }}</span>
            </div>
            <p>{{ subscriptionChannelDescription(item) }}</p>
            <small v-if="templateParameters(item).length"> 需要参数：{{ templateParameters(item).join("、") }} </small>
            <small v-else> {{ item.platformName || "自定义 RSS" }} · {{ item.subscriberCount }} 个工作区订阅 </small>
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
              :disabled="!item.subscriptionAvailable"
              :loading="followOperatingChannelId === String(item.channelId)"
              @click="requestSubscribe(item)"
            >
              <Wrench v-if="!item.subscriptionAvailable" aria-hidden="true" />
              <Check v-else-if="item.followed" aria-hidden="true" />
              <CirclePlus v-else-if="item.followable || templateFields(item).length === 0" aria-hidden="true" />
              <Settings2 v-else aria-hidden="true" />
              {{
                !item.subscriptionAvailable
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
      title="预览并订阅"
      description="系统会推荐展示类型，你可以根据实际内容调整。RSS 频道本身不会重复创建。"
      :confirm-loading="Boolean(followOperatingChannelId)"
      ok-text="确认订阅"
      :channel-name="subscribeChannel?.channelName"
      :platform-name="subscribeChannel?.platformName"
      :icon-source-url="subscribeChannel?.iconSourceUrl || subscribeChannel?.logoSourceUrl"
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
    />

    <AppModal
      :open="addRssModalOpen"
      title="添加 RSS"
      description="粘贴 RSS 或网站地址，也可以导入 OPML、把列表网页转换为订阅。"
      size="lg"
      body-class="inspiration-add-rss-modal-body"
      @cancel="resetAddRss"
      @update:open="addRssModalOpen = $event"
    >
      <div class="inspiration-add-rss">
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
            <span>RSS 或网站地址</span>
            <div class="inspiration-add-rss-url">
              <AppInput
                v-model:value="addRssUrl"
                type="url"
                placeholder="https://example.com 或 https://example.com/feed.xml"
                @keydown.enter.prevent="recognizeSource"
              />
              <AppButton type="primary" :loading="addRssLoading" @click="recognizeSource"> 识别来源 </AppButton>
            </div>
          </label>
          <div class="inspiration-add-rss-alternatives">
            <span>其他添加方式</span>
            <div>
              <button type="button" @click="openOpmlStep">
                <FileUp aria-hidden="true" />
                <span>
                  <strong>导入 OPML</strong>
                  <small>从 Folo、Feedly、Inoreader 等阅读器迁移</small>
                </span>
                <ChevronRight aria-hidden="true" />
              </button>
              <button type="button" @click="openHtmlStep">
                <Globe2 aria-hidden="true" />
                <span>
                  <strong>HTML 转 RSS</strong>
                  <small>把没有 Feed 的公开列表页转换为订阅</small>
                </span>
                <ChevronRight aria-hidden="true" />
              </button>
            </div>
          </div>
        </div>

        <div v-else-if="addRssStep === 'feed'" class="inspiration-custom-form">
          <AppAlert type="success" show-icon :message="sourceRecognition?.message || '订阅源识别成功'" />
          <label>
            <span>订阅地址</span>
            <AppInput v-model:value="addRssUrl" disabled />
          </label>
          <label>
            <span>频道名称</span>
            <AppInput v-model:value="addRssName" placeholder="留空则使用订阅源标题" />
          </label>
          <label>
            <span>灵感类型</span>
            <AppSelect
              :value="addRssType"
              :options="TYPE_OPTIONS"
              size="large"
              @update:value="addRssType = contentType($event)"
            />
          </label>
          <div v-if="sourceRecognition?.samples.length" class="inspiration-add-rss-samples">
            <span>内容样例</span>
            <ul>
              <li v-for="sample in sourceRecognition.samples" :key="`${sample.url}-${sample.title}`">
                {{ sample.title }}
              </li>
            </ul>
          </div>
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
            <span>支持 .opml 和 .xml。系统会先预览和去重，确认后再分批采集。</span>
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
              <small>文件最大 5 MB，单次最多 5000 个订阅源</small>
            </span>
          </button>
          <div v-if="opmlPreview" class="inspiration-opml-preview">
            <div>
              <strong>{{ opmlPreview.importableCount }} 个可导入</strong>
              <span> 已存在 {{ opmlPreview.existingCount }} 个，重复 {{ opmlPreview.duplicateCount }} 个 </span>
            </div>
            <AppInput
              v-if="opmlPreview.items.length > 20"
              v-model:value="opmlKeyword"
              type="search"
              placeholder="搜索频道名称、目录或订阅地址"
              aria-label="搜索 OPML 预览条目"
            />
            <ul>
              <li v-for="item in visibleOpmlItems" :key="`${item.itemKey}-${item.status}`">
                <label>
                  <input
                    type="checkbox"
                    :checked="opmlSelectedKeys.includes(item.itemKey)"
                    :disabled="item.status === 'duplicate'"
                    @change="toggleOpmlItem(item.itemKey)"
                  />
                  <span>
                    <strong>{{ item.title }}</strong>
                    <small>{{ item.folderPath || item.feedUrl }}</small>
                  </span>
                  <em>
                    {{ item.status === "existing" ? "已存在" : item.status === "duplicate" ? "重复" : "可导入" }}
                  </em>
                </label>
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
          <label class="inspiration-add-rss-type">
            <span>导入到灵感类型</span>
            <AppSelect
              :value="addRssType"
              :options="TYPE_OPTIONS"
              size="large"
              @update:value="addRssType = contentType($event)"
            />
          </label>
        </div>

        <div v-else-if="addRssStep === 'html'" class="inspiration-custom-form">
          <div class="inspiration-add-rss-step-heading">
            <strong>HTML 转 RSS</strong>
            <span>优先自动识别列表结构；识别不准时再展开高级 selector。</span>
          </div>
          <label>
            <span>网页地址</span>
            <AppInput v-model:value="addRssUrl" type="url" placeholder="https://example.com/news" />
          </label>
          <label>
            <span>频道名称</span>
            <AppInput v-model:value="addRssName" placeholder="留空则使用网站名称" />
          </label>
          <label>
            <span>灵感类型</span>
            <AppSelect
              :value="addRssType"
              :options="TYPE_OPTIONS"
              size="large"
              @update:value="addRssType = contentType($event)"
            />
          </label>
          <details class="inspiration-html-advanced">
            <summary>高级 selector</summary>
            <div>
              <label>
                <span>条目容器</span>
                <AppInput v-model:value="htmlItemSelector" placeholder="例如 article 或 .post-item" />
              </label>
              <label>
                <span>标题</span>
                <AppInput v-model:value="htmlTitleSelector" placeholder="例如 h2 a" />
              </label>
              <label>
                <span>链接</span>
                <AppInput v-model:value="htmlLinkSelector" placeholder="例如 a" />
              </label>
              <label>
                <span>链接属性</span>
                <AppInput v-model:value="htmlLinkAttribute" placeholder="href" />
              </label>
              <label>
                <span>摘要</span>
                <AppInput v-model:value="htmlSummarySelector" placeholder="例如 p" />
              </label>
              <label>
                <span>发布时间</span>
                <AppInput v-model:value="htmlPublishedTimeSelector" placeholder="例如 time" />
              </label>
              <label>
                <span>时间属性</span>
                <AppInput v-model:value="htmlPublishedTimeAttribute" placeholder="例如 datetime" />
              </label>
              <label>
                <span>图片</span>
                <AppInput v-model:value="htmlImageSelector" placeholder="例如 img" />
              </label>
              <label>
                <span>图片属性</span>
                <AppInput v-model:value="htmlImageAttribute" placeholder="例如 src 或 data-src" />
              </label>
            </div>
          </details>
          <div v-if="htmlPreview?.samples.length" class="inspiration-add-rss-samples">
            <span>预览结果</span>
            <ul>
              <li v-for="sample in htmlPreview.samples" :key="`${sample.url}-${sample.title}`">
                {{ sample.title }}
              </li>
            </ul>
          </div>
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
        </div>

        <AppAlert v-if="addRssError" type="error" show-icon :message="addRssError" />
      </div>

      <template #footer>
        <AppButton v-if="addRssStep === 'source'" @click="addRssModalOpen = false"> 取消 </AppButton>
        <template v-else-if="addRssStep === 'feed'">
          <AppButton @click="returnToAddRssSource">返回</AppButton>
          <AppButton type="primary" :loading="addRssLoading" @click="createCustomFeed"> 添加并订阅 </AppButton>
        </template>
        <template v-else-if="addRssStep === 'template'">
          <AppButton @click="returnToAddRssSource">返回</AppButton>
          <AppButton type="primary" :loading="templateCreating" @click="createTemplateFeed"> 创建并订阅 </AppButton>
        </template>
        <template v-else-if="addRssStep === 'opml'">
          <AppButton @click="returnToAddRssSource">返回</AppButton>
          <AppButton v-if="!opmlPreview" type="primary" :loading="addRssLoading" @click="previewOpmlFile">
            预览文件
          </AppButton>
          <AppButton v-else type="primary" :loading="addRssLoading" @click="submitOpmlImport">
            导入 {{ opmlSelectedKeys.length }} 个订阅
          </AppButton>
        </template>
        <template v-else-if="addRssStep === 'html'">
          <AppButton @click="returnToAddRssSource">返回</AppButton>
          <AppButton :loading="addRssLoading" @click="previewHtmlFeed">
            <WandSparkles aria-hidden="true" />
            预览
          </AppButton>
          <AppButton v-if="htmlPreview" type="primary" :loading="addRssLoading" @click="createHtmlFeed">
            添加并订阅
          </AppButton>
        </template>
        <AppButton v-else type="primary" @click="addRssModalOpen = false"> 完成 </AppButton>
      </template>
    </AppModal>
  </section>
</template>
