<script setup lang="ts">
import type { SocialPlatform } from '../api/social-platform.api';

import {
  Alert,
  Button,
  Checkbox,
  Modal,
  Pagination,
  Table,
  Tag,
} from 'ant-design-vue';
import { Download, Trash2 } from 'lucide-vue-next';
import { toRef } from 'vue';

import { useSocialPlatformExportRuntime } from '../model/useSocialPlatformExportRuntime';

const props = defineProps<{ platform: SocialPlatform }>();
const runtime = useSocialPlatformExportRuntime(toRef(props, 'platform'));
const {
  open,
  platformSnapshot,
  loadingPlatform,
  scenes,
  scenePage,
  sceneTotal,
  sceneLoading,
  selectedScene,
  rules,
  rulePage,
  ruleTotal,
  ruleLoading,
  selectedRule,
  evidence,
  evidencePage,
  evidenceTotal,
  evidenceLoading,
  evidenceIds,
  selections,
  error,
  exporting,
  canExport,
} = runtime;

const sceneColumns = [
  { title: '场景', dataIndex: 'name', key: 'name', width: 210 },
  { title: '场景标识', dataIndex: 'sceneKey', key: 'sceneKey', width: 240 },
  { title: '形式 / 动作', key: 'delivery', width: 160 },
  { title: '操作', key: 'action', width: 110 },
];
const ruleColumns = [
  { title: '版本', dataIndex: 'versionNo', key: 'versionNo', width: 90 },
  { title: '状态', dataIndex: 'status', key: 'status', width: 110 },
  { title: '连接器', key: 'adapter', width: 180 },
  { title: '摘要', dataIndex: 'ruleHash', key: 'ruleHash', width: 310 },
  { title: '操作', key: 'action', width: 100 },
];
const evidenceColumns = [
  { title: '附带', key: 'select', width: 80 },
  {
    title: '来源',
    dataIndex: 'sourceReference',
    key: 'sourceReference',
    width: 320,
  },
  { title: '规则关联', key: 'bound', width: 160 },
  { title: '查阅时间', dataIndex: 'observedAt', key: 'observedAt', width: 170 },
];

function compatibleEvidence(
  ruleBundleId: null | string,
  ruleHash: null | string,
) {
  return (
    ruleBundleId === null ||
    (ruleBundleId === selectedRule.value?.ruleBundleId &&
      ruleHash === selectedRule.value.ruleHash)
  );
}
</script>

<template>
  <Button @click="runtime.begin()">
    <template #icon><Download :size="16" /></template>
    导出多场景配置
  </Button>
  <Modal
    :open="open"
    :width="1000"
    title="导出平台配置包"
    :closable="!exporting"
    :mask-closable="!exporting"
    @cancel="runtime.close()"
  >
    <div class="grid max-h-[calc(100dvh-220px)] min-w-0 gap-4 overflow-y-auto">
      <Alert
        type="info"
        show-icon
        message="逐场景选择明确规则版本。导出只包含全局规则与选中的公开引用，不包含账号或凭据，也不会激活场景。"
      />
      <p class="break-all text-sm text-muted-foreground">
        {{ platformSnapshot?.name || platform.name }} ·
        {{ platform.platformKey }} · 平台 CAS
        {{ platformSnapshot?.version || '读取中' }}
      </p>
      <Alert v-if="error" type="error" show-icon :message="error" />
      <p v-if="loadingPlatform" role="status">正在读取平台版本…</p>
      <template v-else-if="platformSnapshot">
        <section class="grid min-w-0 gap-2">
          <h3 class="text-base font-semibold">选择场景</h3>
          <Table
            :columns="sceneColumns"
            :data-source="scenes"
            :loading="sceneLoading"
            :pagination="false"
            :scroll="{ x: 720 }"
            row-key="sceneKey"
            size="small"
          >
            <template #bodyCell="{ column, record }">
              <span v-if="column.key === 'delivery'">
                {{ record.contentType }} / {{ record.deliveryAction }}
              </span>
              <Button
                v-else-if="column.key === 'action'"
                type="link"
                :disabled="exporting"
                @click="runtime.chooseScene(record.sceneKey)"
              >
                {{
                  selectedScene?.sceneKey === record.sceneKey ? '已选' : '选择'
                }}
              </Button>
            </template>
          </Table>
          <Pagination
            class="text-right"
            :current="scenePage"
            :page-size="20"
            :total="sceneTotal"
            :show-size-changer="false"
            @change="runtime.loadScenes($event)"
          />
        </section>
        <section
          v-if="selectedScene"
          class="grid min-w-0 gap-2 border-t border-border pt-3"
        >
          <h3 class="break-all text-base font-semibold">
            {{ selectedScene.name }} · 选择规则版本
          </h3>
          <Table
            :columns="ruleColumns"
            :data-source="rules"
            :loading="ruleLoading"
            :pagination="false"
            :scroll="{ x: 770 }"
            row-key="ruleBundleId"
            size="small"
          >
            <template #bodyCell="{ column, record }">
              <span v-if="column.key === 'adapter'">
                {{ record.spec.adapterKey }} v{{
                  record.spec.minAdapterVersion
                }}–{{ record.spec.maxAdapterVersion }}
              </span>
              <code
                v-else-if="column.key === 'ruleHash'"
                class="break-all text-xs"
              >
                {{ record.ruleHash }}
              </code>
              <Button
                v-else-if="column.key === 'action'"
                type="link"
                :disabled="exporting"
                @click="runtime.chooseRule(record.ruleBundleId)"
              >
                {{
                  selectedRule?.ruleBundleId === record.ruleBundleId
                    ? '已选'
                    : '选择'
                }}
              </Button>
            </template>
          </Table>
          <Pagination
            class="text-right"
            :current="rulePage"
            :page-size="20"
            :total="ruleTotal"
            :show-size-changer="false"
            @change="runtime.loadRules($event)"
          />
          <template v-if="selectedRule">
            <p class="break-all text-sm">
              版本 {{ selectedRule.versionNo }} · {{ selectedRule.status }} ·
              {{ selectedRule.ruleHash }}
            </p>
            <details>
              <summary class="cursor-pointer text-sm">
                附带公开证据引用（可选，最多 16 条）
              </summary>
              <Table
                class="mt-2"
                :columns="evidenceColumns"
                :data-source="evidence"
                :loading="evidenceLoading"
                :pagination="false"
                :scroll="{ x: 730 }"
                row-key="id"
                size="small"
              >
                <template #bodyCell="{ column, record }">
                  <Checkbox
                    v-if="column.key === 'select'"
                    :checked="evidenceIds.includes(record.id)"
                    :disabled="
                      exporting ||
                      !compatibleEvidence(record.ruleBundleId, record.ruleHash)
                    "
                    :aria-label="`附带引用 ${record.id}`"
                    @update:checked="runtime.toggleEvidence(record.id, $event)"
                  />
                  <span v-else-if="column.key === 'bound'">
                    {{
                      record.ruleBundleId === null
                        ? '场景通用'
                        : compatibleEvidence(
                              record.ruleBundleId,
                              record.ruleHash,
                            )
                          ? `版本 ${record.ruleBundleId}`
                          : '其他规则版本'
                    }}
                  </span>
                  <span
                    v-else-if="column.key === 'sourceReference'"
                    class="break-all"
                  >
                    {{ record.sourceReference }}
                  </span>
                </template>
              </Table>
              <Pagination
                class="mt-2 text-right"
                :current="evidencePage"
                :page-size="20"
                :total="evidenceTotal"
                :show-size-changer="false"
                @change="runtime.loadEvidence($event)"
              />
            </details>
            <div>
              <Button :disabled="exporting" @click="runtime.addSelection()">
                加入导出清单
              </Button>
              <span class="ml-2 text-sm text-muted-foreground">
                已选 {{ evidenceIds.length }} 条引用
              </span>
            </div>
          </template>
        </section>
        <section class="grid min-w-0 gap-2 border-t border-border pt-3">
          <h3 class="text-base font-semibold">
            导出清单（{{ selections.length }}/16）
          </h3>
          <p v-if="!selections.length" class="text-sm text-muted-foreground">
            尚未加入场景。
          </p>
          <ul v-else class="grid gap-2">
            <li
              v-for="item in selections"
              :key="item.scene.sceneKey"
              class="flex min-w-0 items-center justify-between gap-2 border-b border-border pb-2 text-sm"
            >
              <span class="min-w-0 break-all">
                {{ item.scene.name }} · 版本 {{ item.rule.versionNo }}
                <Tag>{{ item.rule.status }}</Tag>
                · {{ item.evidenceIds.length }} 条引用
              </span>
              <Button
                size="small"
                :disabled="exporting"
                :aria-label="`移除 ${item.scene.name}`"
                @click="runtime.removeSelection(item.scene.sceneKey)"
              >
                <template #icon><Trash2 :size="14" /></template>
              </Button>
            </li>
          </ul>
          <p class="text-sm text-muted-foreground">
            导出前服务端复核平台、场景、规则版本与摘要；冲突时重新读取并选择。
          </p>
        </section>
      </template>
    </div>
    <template #footer>
      <Button :disabled="exporting" @click="runtime.close()">关闭</Button>
      <Button
        type="primary"
        :disabled="!canExport"
        :loading="exporting"
        @click="runtime.exportSelected()"
      >
        导出配置包
      </Button>
    </template>
  </Modal>
</template>
