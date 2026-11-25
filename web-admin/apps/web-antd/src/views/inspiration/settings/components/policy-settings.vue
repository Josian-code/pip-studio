<script setup lang="ts">
import type { AdminProfile } from '#/features/inspiration/api';
import { computed, ref } from 'vue';
import { queueHeatBackfill } from '#/features/inspiration/api';
import { Button, Empty, message, Select, Spin, Tag, Tooltip } from 'ant-design-vue';
import { Pencil } from 'lucide-vue-next';
import {
  configValue,
  displayConfigValue,
} from '#/features/inspiration/model/settings-form';
import ConfigHelp from './config-help.vue';

const props = defineProps<{ profiles: AdminProfile[]; loading: boolean }>();
defineEmits<{ edit: [AdminProfile] }>();
const selectedType = ref('collection');
const queuing = ref(false);

async function backfill() {
  if (queuing.value) return;
  queuing.value = true;
  try {
    const count = await queueHeatBackfill();
    message.success(`已新增 ${count} 条待重算热点`);
  } catch (error) {
    message.error(error instanceof Error ? error.message : '热度回填提交失败');
  } finally {
    queuing.value = false;
  }
}

const current = computed(
  () =>
    props.profiles.find(
      (profile) => profile.configType === selectedType.value,
    ) || props.profiles[0],
);
const groups = computed(() =>
  [...new Set(current.value?.fields.map((field) => field.group) || [])].map(
    (name) => {
      const fields = current.value!.fields.filter(
        (field) => field.group === name,
      );
      return { name, fields };
    },
  ),
);
</script>

<template>
  <Spin :spinning="loading">
    <div
      v-if="current"
      class="grid min-w-0 gap-6 py-2 md:grid-cols-[180px_minmax(0,1fr)]"
    >
      <nav
        aria-label="策略分类"
        class="hidden flex-col gap-1 border-r pr-4 md:flex"
      >
        <Button
          v-for="profile in profiles"
          :key="profile.configType"
          type="text"
          class="h-10! w-full px-3! text-left!"
          :class="{
            'bg-accent! text-primary!':
              current.configType === profile.configType,
          }"
          :aria-pressed="current.configType === profile.configType"
          @click="selectedType = profile.configType"
          >{{ profile.title }}</Button
        >
      </nav>
      <div class="md:hidden">
        <label for="inspiration-policy-category" class="sr-only"
          >策略分类</label
        >
        <Select
          id="inspiration-policy-category"
          :value="current.configType"
          class="w-full"
          :options="
            profiles.map((profile) => ({
              label: profile.title,
              value: profile.configType,
            }))
          "
          @update:value="selectedType = String($event)"
        />
      </div>
      <section
        :key="current.configType"
        :aria-label="current.title || '当前策略'"
        class="min-w-0 max-w-4xl"
      >
        <header class="mb-4 flex min-h-10 items-center justify-between gap-3">
          <div class="flex min-w-0 flex-wrap items-center gap-2">
            <h2 class="m-0 text-base font-semibold">{{ current.title }}</h2>
            <Button
              v-if="current.configType === 'heat'"
              :loading="queuing"
              @click="backfill"
            >重算近七天热度</Button>
            <ConfigHelp
              :label="current.title || '策略'"
              :text="current.summary"
            />
            <Tag v-if="!current.fields.length" class="m-0!">固定规则</Tag>
          </div>
          <Tooltip v-if="current.fields.length" title="编辑">
            <Button
              :aria-label="`编辑${current.title}`"
              @click="$emit('edit', current)"
            >
              <template #icon
                ><Pencil :size="15" class="mr-1 inline-block" /></template
              >编辑
            </Button>
          </Tooltip>
        </header>
        <section
          v-for="group in groups"
          :key="group.name"
          :aria-label="group.name"
          class="mb-5"
        >
          <h3 class="mb-1 text-sm font-medium text-muted-foreground">
            {{ group.name }}
          </h3>
          <dl class="m-0">
            <div
              v-for="field in group.fields"
              :key="field.path"
              class="grid min-h-12 grid-cols-[minmax(0,1fr)_auto] items-center gap-4 border-b py-3 text-sm"
            >
              <dt class="flex min-w-0 items-center gap-1">
                <span>{{ field.label }}</span>
                <ConfigHelp :label="field.label" :text="field.description" />
              </dt>
              <dd class="m-0 max-w-44 break-words text-right tabular-nums">
                <Tag
                  v-if="field.type === 'boolean'"
                  class="m-0!"
                  :color="
                    configValue(current.values, field.path)
                      ? 'green'
                      : undefined
                  "
                >
                  {{
                    displayConfigValue(configValue(current.values, field.path))
                  }}
                </Tag>
                <template v-else>{{
                  displayConfigValue(configValue(current.values, field.path))
                }}</template>
              </dd>
            </div>
          </dl>
        </section>
        <p
          v-if="!current.fields.length"
          class="max-w-2xl text-sm leading-7 text-muted-foreground"
        >
          {{ current.summary }}
        </p>
      </section>
    </div>
    <Empty
      v-else
      :description="loading ? '加载中' : '暂无配置'"
      class="py-12"
    />
  </Spin>
</template>
