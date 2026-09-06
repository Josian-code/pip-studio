<script setup lang="ts">
import { ref, watch } from 'vue';
import { Page } from '@vben/common-ui';

import {
  Alert,
  Image as AntImage,
  Button,
  Descriptions,
  DescriptionsItem,
  Empty,
  Skeleton,
  Space,
  Statistic,
  Tag,
  TypographyText,
} from 'ant-design-vue';
import { ArrowLeft, ExternalLink, RefreshCw } from 'lucide-vue-next';

import {
  formatAdminText,
  formatAdminRawHeat,
  formatAdminTime,
  formatCount,
  labelOf,
} from '#/features/inspiration/model';
import { useAdminChannelItemDetailRuntime } from '#/features/inspiration/model/runtime/useAdminChannelItemDetailRuntime';
import ChannelFieldLabel from './components/channel-field-label.vue';
import HeatTrend from '../hotspots/heat-trend.vue';

const { back, channel, error, item, load, loading, openOriginal, originalUrl } =
  useAdminChannelItemDetailRuntime();
const failedMedia = ref<Record<string, boolean>>({});
watch(item, () => {
  failedMedia.value = {};
});
function mediaUrl(value?: string) {
  try {
    const url = new URL(value || '');
    return ['https:', 'http:'].includes(url.protocol) &&
      !url.username &&
      !url.password
      ? url.href
      : '';
  } catch {
    return '';
  }
}
function embedUrl(value?: string) {
  const safe = mediaUrl(value);
  if (!safe) return '';
  const url = new URL(safe);
  if (
    ![
      'www.youtube-nocookie.com',
      'player.bilibili.com',
      'player.vimeo.com',
    ].includes(url.hostname)
  )
    return '';
  url.searchParams.set('autoplay', '0');
  return url.href;
}
</script>

<template>
  <Page
    content-class="min-w-0"
    header-class="flex-col items-stretch gap-3 sm:flex-row sm:items-start [&>div:first-child]:min-w-0"
  >
    <template #title>
      <h1 class="mb-2 text-lg font-semibold [overflow-wrap:anywhere]">
        {{ item?.title || '渠道内容详情' }}
      </h1>
    </template>
    <template #extra>
      <Space wrap>
        <Button type="link" @click="back">
          <template #icon><ArrowLeft :size="16" /></template>
          返回
        </Button>
        <Button :loading="loading" @click="load">
          <template #icon><RefreshCw :size="16" /></template>
          刷新
        </Button>
        <Button v-if="originalUrl" type="primary" @click="openOriginal">
          <template #icon><ExternalLink :size="16" /></template>
          查看原文
        </Button>
      </Space>
    </template>

    <div
      class="item-detail flex min-w-0 flex-col gap-4 [overflow-wrap:anywhere]"
    >
      <Alert v-if="error" :message="error" show-icon type="error">
        <template #action>
          <Button size="small" @click="load">重新加载</Button>
        </template>
      </Alert>

      <section v-if="loading && !item" class="bg-background p-4 sm:p-6">
        <Skeleton active />
      </section>

      <section v-else-if="!error && !item" class="bg-background p-4 sm:p-6">
        <Empty description="没有找到该渠道内容，或内容不属于当前渠道">
          <Button type="primary" @click="back">返回渠道详情</Button>
        </Empty>
      </section>

      <template v-else-if="item">
        <section aria-label="基础信息" class="min-w-0 bg-background p-4 sm:p-6">
          <h2 class="mb-4 text-base font-semibold">基础信息</h2>
          <Descriptions :column="{ xs: 1, sm: 2, xl: 3 }" size="small">
            <DescriptionsItem label="来源平台">
              {{ formatAdminText(channel?.platformName, '未归属平台') }}
            </DescriptionsItem>
            <DescriptionsItem label="来源渠道">
              {{ formatAdminText(channel?.channelName, '未提供渠道名称') }}
            </DescriptionsItem>
            <DescriptionsItem label="作者">
              {{ formatAdminText(item.author) }}
            </DescriptionsItem>
            <DescriptionsItem label="发布时间">
              {{ formatAdminTime(item.publishedTime) }}
            </DescriptionsItem>
            <DescriptionsItem label="来源更新时间">
              {{ formatAdminTime(item.feedTime) }}
            </DescriptionsItem>
            <DescriptionsItem label="最近采集">
              {{ formatAdminTime(item.lastSeenTime) }}
            </DescriptionsItem>
            <DescriptionsItem label="内容格式">
              {{
                item.contentFormat === 'html'
                  ? '网页正文'
                  : labelOf(item.contentFormat, '未提供正文')
              }}
            </DescriptionsItem>
            <DescriptionsItem label="内容状态">
              <Tag
                :color="item.presenceStatus === 'active' ? 'green' : 'default'"
              >
                {{
                  item.presenceStatus === 'active'
                    ? '有效'
                    : labelOf(item.presenceStatus)
                }}
              </Tag>
            </DescriptionsItem>
            <DescriptionsItem label="内容使用">
              {{
                item.complianceStatus === 'allowed'
                  ? '正常使用'
                  : labelOf(item.complianceStatus, '未确认')
              }}
            </DescriptionsItem>
            <DescriptionsItem>
              <template #label>
                <ChannelFieldLabel
                  label="授权信息"
                  help="展示来源内容的授权记录；未确认不等于已获转载或使用授权。"
                />
              </template>
              {{ labelOf(item.rightsStatus, '未确认授权') }}
            </DescriptionsItem>
            <DescriptionsItem label="信息更新时间">
              {{ formatAdminTime(item.updateTime) }}
            </DescriptionsItem>
          </Descriptions>
          <Descriptions class="mt-2" :column="1" size="small">
            <DescriptionsItem label="来源地址">
              <TypographyText
                v-if="originalUrl || formatAdminText(item.sourceUrl, '')"
                class="min-w-0 break-all"
                copyable
              >
                {{ originalUrl || item.sourceUrl }}
              </TypographyText>
              <span v-else>未记录</span>
            </DescriptionsItem>
          </Descriptions>
        </section>

        <section
          v-if="channel?.hotlistEnabled"
          aria-label="热度情况"
          class="min-w-0 bg-background p-4 sm:p-6"
        >
          <div class="mb-4 flex flex-wrap items-center gap-3">
            <h2 class="m-0 text-base font-semibold">热度情况</h2>
            <Tag>{{ labelOf(item.trendStatus, '暂无趋势') }}</Tag>
          </div>
          <div class="grid min-w-0 grid-cols-2 gap-6 xl:grid-cols-5">
            <div class="min-w-0">
              <Statistic
                title="原始排名"
                :value="formatCount(item.currentRankNo)"
              />
            </div>
            <div class="min-w-0">
              <Statistic
                title="渠道热度"
                :value="formatCount(item.heatScore)"
              />
            </div>
            <div class="min-w-0">
              <Statistic
                title="原始热度"
                :value="
                  formatAdminRawHeat(item.currentRawHeatText, item.currentRawHeatValue)
                "
              />
            </div>
            <div class="min-w-0">
              <Statistic
                title="全局热度"
                :value="formatCount(item.globalHeatScore)"
              />
            </div>
            <div class="col-span-2 min-w-0 xl:col-span-1">
              <Statistic :value="formatCount(item.channelCoverageCount)">
                <template #title>
                  <ChannelFieldLabel
                    label="来源覆盖"
                    help="同一热点被多少个渠道收录，以及这些渠道分布在多少个平台；同一平台可以有多个渠道。"
                  />
                </template>
                <template #formatter>
                  <span class="inline-flex flex-wrap items-baseline gap-x-4 gap-y-1">
                    <span>{{ formatCount(item.channelCoverageCount) }} <span class="text-sm">个渠道</span></span>
                    <span>{{ formatCount(item.platformCoverageCount) }} <span class="text-sm">个平台</span></span>
                  </span>
                </template>
              </Statistic>
            </div>
          </div>
        </section>
        <HeatTrend
          v-if="item.hotspotId"
          :hotspot-id="item.hotspotId"
          :channel-key="channel?.channelKey"
        />

        <section aria-label="正文内容" class="min-w-0 bg-background p-4 sm:p-6">
          <article class="min-w-0">
            <h2 class="mb-4 text-base font-semibold">正文内容</h2>
            <div class="flex min-w-0 flex-col gap-4">
              <AntImage
                v-if="!item.media?.length && mediaUrl(item.coverUrl || '')"
                :alt="item.title"
                :src="mediaUrl(item.coverUrl || '')"
                class="max-h-[480px] max-w-full object-contain"
              />
              <p
                v-if="item.summary"
                class="m-0 whitespace-pre-wrap text-sm leading-7 text-muted-foreground"
              >
                {{ item.summary }}
              </p>
              <p
                v-if="item.contentPreviewStatus === 'unavailable'"
                role="status"
                class="text-amber-700"
              >
                正文对象暂不可用，可刷新重试或查看原始内容。
              </p>
              <div
                v-if="item.contentText"
                class="max-h-[640px] overflow-auto whitespace-pre-wrap break-words text-sm leading-7"
              >
                {{ item.contentText }}
              </div>
              <Empty
                v-if="!item.summary && !item.contentText && !item.media?.length"
                description="该内容未记录可预览正文或媒体"
              />
              <div
                v-for="media in item.media || []"
                :key="media.mediaKey"
                class="min-w-0 space-y-2"
              >
                <AntImage
                  v-if="media.type === 'image' && mediaUrl(media.sourceUrl)"
                  :src="mediaUrl(media.sourceUrl)"
                  :alt="media.title || item.title"
                  class="max-h-[480px] max-w-full object-contain"
                />
                <video
                  v-else-if="
                    media.type === 'video' &&
                    media.playbackMode === 'direct' &&
                    mediaUrl(media.playbackUrl) &&
                    !failedMedia[media.mediaKey]
                  "
                  controls
                  playsinline
                  preload="metadata"
                  class="max-h-[480px] w-full"
                  :src="mediaUrl(media.playbackUrl)"
                  :poster="mediaUrl(media.posterUrl)"
                  @error="failedMedia[media.mediaKey] = true"
                />
                <audio
                  v-else-if="
                    media.type === 'audio' &&
                    media.playbackMode === 'direct' &&
                    mediaUrl(media.playbackUrl) &&
                    !failedMedia[media.mediaKey]
                  "
                  controls
                  preload="metadata"
                  class="w-full"
                  :src="mediaUrl(media.playbackUrl)"
                  @error="failedMedia[media.mediaKey] = true"
                />
                <iframe
                  v-else-if="
                    media.playbackMode === 'embed' &&
                    embedUrl(media.playbackUrl)
                  "
                  class="aspect-video w-full border-0"
                  :src="embedUrl(media.playbackUrl)"
                  :title="media.title || item.title"
                  loading="lazy"
                  allowfullscreen
                  sandbox="allow-scripts allow-same-origin allow-presentation"
                  referrerpolicy="no-referrer"
                />
                <p v-else class="text-sm text-muted-foreground">
                  {{
                    failedMedia[media.mediaKey]
                      ? '媒体加载失败'
                      : '暂无站内预览'
                  }}
                </p>
              </div>
            </div>
          </article>
        </section>
      </template>
    </div>
  </Page>
</template>
