<script setup lang="ts">
import type {
  AdminConfigSavePayload,
  AdminProfile,
} from '#/features/inspiration/api';
import type { ConfigDraft } from '#/features/inspiration/model/settings-form';
import { computed, ref, watch } from 'vue';
import { useVbenDrawer } from '@vben/common-ui';
import {
  Alert,
  Button,
  Form,
  FormItem,
  InputNumber,
  Switch,
  Tooltip,
} from 'ant-design-vue';
import { Plus, Trash2 } from 'lucide-vue-next';
import {
  configDraft,
  configFieldError,
  configPayload,
} from '#/features/inspiration/model/settings-form';
import ConfigHelp from './config-help.vue';

const props = defineProps<{
  open: boolean;
  profile: AdminProfile | null;
  saving: boolean;
  error: string;
}>();
const emit = defineEmits<{
  'update:open': [boolean];
  submit: [AdminConfigSavePayload];
}>();
const draft = ref<ConfigDraft>({});
const submitted = ref(false);
const groups = computed(() => [
  ...new Set(props.profile?.fields.map((field) => field.group) || []),
]);
const [Drawer, drawerApi] = useVbenDrawer({
  class: 'w-full! sm:w-190! sm:max-w-full!',
  closeOnClickModal: true,
  closeOnPressEscape: true,
  destroyOnClose: true,
  footer: true,
  onBeforeClose: () => !props.saving,
  onOpenChange: (open) => emit('update:open', open),
});

watch(
  () => props.open,
  (open) => {
    if (open && props.profile) {
      draft.value = configDraft(props.profile);
      submitted.value = false;
      drawerApi.setState({ title: `编辑${props.profile.title || '系统配置'}` });
      drawerApi.open();
    } else drawerApi.close();
  },
  { immediate: true },
);

function retries(path: string) {
  const value = draft.value[path];
  return Array.isArray(value) ? value : [];
}

function submit() {
  submitted.value = true;
  const profile = props.profile;
  if (
    !profile ||
    props.saving ||
    profile.fields.some((field) =>
      configFieldError(field, draft.value[field.path]),
    )
  )
    return;
  emit('submit', configPayload(profile, draft.value));
}
</script>

<template>
  <Drawer>
    <Alert v-if="error" :message="error" type="error" show-icon class="mb-4" />
    <div class="mb-5 flex items-center gap-1 text-sm text-muted-foreground">
      生效范围<ConfigHelp label="生效范围" :text="profile?.summary" />
    </div>
    <Form layout="vertical" :disabled="saving" @finish="submit">
      <section v-for="group in groups" :key="group" class="mb-6">
        <h3 class="mb-4 border-b pb-2 text-sm font-semibold">{{ group }}</h3>
        <div class="grid grid-cols-1 gap-x-6 sm:grid-cols-2">
          <FormItem
            v-for="field in profile?.fields.filter(
              (entry) => entry.group === group,
            )"
            :key="field.path"
            :class="{ 'sm:col-span-2': field.type === 'integerList' }"
            :help="
              submitted ? configFieldError(field, draft[field.path]) : undefined
            "
            :validate-status="
              submitted && configFieldError(field, draft[field.path])
                ? 'error'
                : undefined
            "
          >
            <template #label>
              <span class="inline-flex items-center gap-1">
                {{ field.label
                }}<ConfigHelp :label="field.label" :text="field.description" />
              </span>
            </template>
            <Switch
              v-if="field.type === 'boolean'"
              :checked="draft[field.path] === true"
              :aria-label="field.label"
              @update:checked="draft[field.path] = Boolean($event)"
            />
            <InputNumber
              v-else-if="field.type === 'integer'"
              :id="field.path"
              :value="(draft[field.path] ?? undefined) as number | undefined"
              :min="field.min"
              :max="field.max"
              :precision="0"
              class="w-full!"
              :aria-label="field.label"
              @update:value="
                draft[field.path] = $event == null ? null : Number($event)
              "
            />
            <div v-else class="flex flex-col gap-2">
              <div
                v-for="(delay, index) in retries(field.path)"
                :key="index"
                class="flex items-center gap-3"
              >
                <span class="w-20 shrink-0 text-sm">第 {{ index + 1 }} 次</span>
                <InputNumber
                  :value="delay ?? undefined"
                  :min="field.min"
                  :max="field.max"
                  :precision="0"
                  class="min-w-0 flex-1"
                  :aria-label="`第 ${index + 1} 次重试间隔`"
                  @update:value="
                    retries(field.path)[index] =
                      $event == null ? null : Number($event)
                  "
                />
                <span class="text-muted-foreground">秒</span>
                <Tooltip title="删除这次重试">
                  <Button
                    :disabled="saving || retries(field.path).length <= 1"
                    aria-label="删除这次重试"
                    @click="retries(field.path).splice(index, 1)"
                    ><Trash2 :size="15"
                  /></Button>
                </Tooltip>
              </div>
              <Button
                class="self-start"
                :disabled="saving || retries(field.path).length >= 8"
                @click="
                  retries(field.path).push(retries(field.path).at(-1) || 60)
                "
              >
                <template #icon
                  ><Plus :size="15" class="mr-1 inline-block"
                /></template>
                添加重试
              </Button>
            </div>
          </FormItem>
        </div>
      </section>
    </Form>
    <template #footer>
      <div class="flex w-full flex-wrap items-center justify-between gap-3">
        <Button
          :disabled="saving || !profile"
          @click="profile && (draft = configDraft(profile, true))"
          >恢复默认值</Button
        >
        <div class="flex gap-2">
          <Button :disabled="saving" @click="drawerApi.close()">取消</Button>
          <Button type="primary" :loading="saving" @click="submit">保存</Button>
        </div>
      </div>
    </template>
  </Drawer>
</template>
