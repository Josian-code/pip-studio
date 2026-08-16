<script setup lang="ts">
import { Page } from '@vben/common-ui';

import {
  Alert,
  Image as AntImage,
  Button,
  Card,
  Col,
  Descriptions,
  DescriptionsItem,
  Empty,
  Row,
  Skeleton,
  Space,
  Statistic,
  Tag,
  TypographyParagraph,
  TypographyText,
} from 'ant-design-vue';
import { ArrowLeft, ExternalLink, RefreshCw } from 'lucide-vue-next';

import {
  formatAdminTime,
  labelOf,
} from '#/features/inspiration/model';
import { useAdminChannelItemDetailRuntime } from '#/features/inspiration/model/runtime/useAdminChannelItemDetailRuntime';

const {
  back,
  channel,
  channelId,
  error,
  item,
  itemId,
  load,
  loading,
  openOriginal,
  originalUrl,
} = useAdminChannelItemDetailRuntime();
</script>

<template>
  <Page
    content-class="space-y-4"
    :description="`${channel?.platformName || '未归属平台'} · ${channel?.channelName || channelId}`"
    :title="item?.title || `渠道内容 ${itemId}`"
  >
    <template #extra>
      <Space wrap>
        <Button type="link" @click="back">
          <template #icon><ArrowLeft :size="16" /></template>
          返回渠道详情
        </Button>
        <Button :loading="loading" @click="load">
          <template #icon><RefreshCw :size="16" /></template>
          刷新
        </Button>
        <Button v-if="originalUrl" type="primary" @click="openOriginal">
          <template #icon><ExternalLink :size="16" /></template>
          查看原始内容
        </Button>
      </Space>
    </template>

    <Alert v-if="error" :message="error" show-icon type="error">
      <template #action>
        <Button size="small" @click="load">重新加载</Button>
      </template>
    </Alert>

    <Card v-if="loading && !item">
      <Skeleton active />
    </Card>

    <Card v-else-if="!error && !item">
      <Empty description="没有找到该渠道内容，或内容不属于当前渠道">
        <Button type="primary" @click="back">返回渠道详情</Button>
      </Empty>
    </Card>

    <template v-else-if="item">
      <Row :gutter="[16, 16]">
        <Col :xs="24" :xl="15">
          <Card title="内容事实">
            <Space class="w-full" direction="vertical" :size="16">
              <AntImage
                v-if="item.coverUrl"
                :alt="item.title"
                :src="item.coverUrl"
              />
              <TypographyParagraph v-if="item.summary">
                {{ item.summary }}
              </TypographyParagraph>
              <Empty v-else description="该内容未记录摘要" />
            </Space>
          </Card>
        </Col>

        <Col :xs="24" :xl="9">
          <Card title="基础信息">
            <Descriptions bordered :column="1" size="small">
              <DescriptionsItem label="内容 ID">
                {{ item.itemId || itemId }}
              </DescriptionsItem>
              <DescriptionsItem label="作者">
                {{ item.author || '未记录' }}
              </DescriptionsItem>
              <DescriptionsItem label="内容格式">
                {{ labelOf(item.contentFormat) }}
              </DescriptionsItem>
              <DescriptionsItem label="存在状态">
                <Tag
                  :color="item.presenceStatus === 'present' ? 'green' : 'orange'"
                >
                  {{ labelOf(item.presenceStatus) }}
                </Tag>
              </DescriptionsItem>
              <DescriptionsItem label="发布时间">
                {{ formatAdminTime(item.publishedTime) }}
              </DescriptionsItem>
              <DescriptionsItem label="Feed 时间">
                {{ formatAdminTime(item.feedTime) }}
              </DescriptionsItem>
              <DescriptionsItem label="最近采集">
                {{ formatAdminTime(item.lastSeenTime) }}
              </DescriptionsItem>
              <DescriptionsItem label="事实更新时间">
                {{ formatAdminTime(item.updateTime) }}
              </DescriptionsItem>
            </Descriptions>
          </Card>
        </Col>
      </Row>

      <Card title="热度与来源">
        <Space class="w-full" direction="vertical" :size="16">
          <Row :gutter="[16, 16]">
            <Col :lg="6" :sm="12" :xs="24">
              <Statistic
                title="原始排名"
                :value="item.currentRankNo ?? '未记录'"
              />
            </Col>
            <Col :lg="6" :sm="12" :xs="24">
              <Statistic
                title="热点算法分"
                :value="item.heatScore ?? '未知'"
              />
            </Col>
            <Col :lg="6" :sm="12" :xs="24">
              <Statistic
                title="原始热度"
                :value="
                  item.currentRawHeatText ||
                  item.currentRawHeatValue ||
                  '未记录'
                "
              />
            </Col>
            <Col :lg="6" :sm="12" :xs="24">
              <Statistic
                title="热度证据"
                :value="item.heatAvailable ? '可用' : '不可用'"
              />
            </Col>
          </Row>

          <Descriptions bordered :column="1" size="small">
            <DescriptionsItem label="来源地址">
              <TypographyText v-if="item.sourceUrl" copyable>
                {{ item.sourceUrl }}
              </TypographyText>
              <span v-else>未记录</span>
            </DescriptionsItem>
            <DescriptionsItem label="规范地址">
              <TypographyText v-if="item.canonicalUrl" copyable>
                {{ item.canonicalUrl }}
              </TypographyText>
              <span v-else>未记录</span>
            </DescriptionsItem>
          </Descriptions>
        </Space>
      </Card>
    </template>
  </Page>
</template>
