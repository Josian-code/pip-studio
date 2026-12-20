<script setup lang="ts">
import { computed, onMounted, ref, watch } from "vue";
import { apiGet, apiPostJson } from "@/shared/api/request";
import { AppButton, AppForm, AppFormItem, AppInput, AppInputPassword, AppSelect, AppSwitch } from "@/shared/ui";
import type { ModelProviderPreset, ModelSettingType } from "../config";

type Media = Pick<ModelProviderPreset, "baseUrl" | "websiteUrl" | "model" | "apiFormat"> & {
  providerKey: string;
  name: string;
};
type Service = {
  type: ModelSettingType;
  revision: string;
  configured: boolean;
  canManage: boolean;
  personal: boolean;
  platformModel: string;
  platformStatus: string;
  media?: Media;
};
type Network = { available: boolean; enabled: boolean; host: string; port: number };
const props = defineProps<{
  type: ModelSettingType;
  workspaceId?: string | number | null | undefined;
  catalog: ModelProviderPreset[];
  saving: boolean;
}>();
const emit = defineEmits<{ "text-model-changed": [] }>();
const service = ref<Service>();
const network = ref<Network>();
const busy = ref(false);
const editing = ref(false);
const confirmClear = ref(false);
const error = ref("");
const notice = ref("");
const key = ref("");
const secret = ref("");
const port = ref("");
const draft = ref<Media>();
const shared = computed(() => props.type === "llm" || props.type === "image");
const media = computed(() => props.type === "audio" || props.type === "video");
const providers = computed(() => props.catalog.filter((item) => item.type === props.type));
const provider = computed(() => providers.value.find((item) => item.key === draft.value?.providerKey));
const providerOptions = computed(() => providers.value.map((item) => ({ label: item.label, value: item.key })));
const labels = { name: "配置名称", websiteUrl: "官网链接", baseUrl: "请求地址", model: "模型名称" };
const platformLabel = computed(() => {
  const item = service.value;
  if (!item || item.platformStatus === "empty") return "平台暂未配置";
  const suffix = item.platformStatus === "needs_price" ? " · 待设置额度" :
    item.platformStatus === "stored" && !media.value ? " · 暂不支持生成" : "";
  return item.platformModel + suffix;
});
const placeholder = computed(() => service.value?.configured ? "已保存，留空保留原密钥" : "请输入密钥");

function selectProvider(value: unknown) {
  const preset = providers.value.find((row) => row.key === value);
  if (!preset) return;
  key.value = secret.value = "";
  draft.value = {
    providerKey: preset.key, name: preset.label, websiteUrl: preset.websiteUrl,
    apiFormat: preset.apiFormat, baseUrl: preset.baseUrl, model: preset.model,
  };
}
watch(providers, (items) => {
  if (media.value && !draft.value && items[0]) selectProvider(items[0].key);
}, { immediate: true });

function apply(item: Service) {
  service.value = item;
  editing.value = item.personal;
  confirmClear.value = false;
  key.value = secret.value = "";
  if (item.media) draft.value = { ...item.media };
  else if (media.value) selectProvider(providers.value[0]?.key);
}

async function run(action: () => Promise<void>) {
  if (busy.value) return;
  busy.value = true;
  notice.value = error.value = "";
  try {
    await action();
  } catch (reason) {
    error.value = reason instanceof Error ? reason.message : "操作失败，请重试";
  } finally {
    busy.value = false;
  }
}
function load() {
  return run(async () => {
    const query = { workspaceId: props.workspaceId };
    if (!query.workspaceId) throw new Error("请先选择工作空间");
    if (props.type === "network") {
      network.value = await apiGet<Network>("/ai/memberModels/proxy", { query });
      port.value = String(network.value.port || "");
    } else {
      const items = await apiGet<Service[]>("/ai/memberModels", { query });
      const current = items.find((item) => item.type === props.type);
      if (!current) throw new Error("未找到此类型的服务配置");
      apply(current);
    }
  });
}
onMounted(load);

function save(personal: boolean, action: "switch" | "edit" | "clear" | "test" = "switch") {
  return run(async () => {
    const current = service.value;
    if (!current) return;
    const change = { workspaceId: props.workspaceId, type: props.type, revision: current.revision,
      personal, clear: action === "clear" };
    if (action === "edit" || action === "test") {
      if (media.value && (!provider.value || !draft.value)) throw new Error("请选择可用的模型厂商");
      Object.assign(change, media.value
        ? { profile: { ...draft.value, revision: current.revision, apiKey: key.value, apiSecret: secret.value } }
        : { apiKey: key.value });
    }
    if (action === "test") {
      const result = await apiPostJson<{ message: string }>("/ai/memberModels/test", change);
      notice.value = result.message;
      return;
    }
    apply(await apiPostJson<Service>("/ai/memberModels/save", change));
    if (change.type === "llm") emit("text-model-changed");
    notice.value = personal ? "已启用个人配置" : "已切换到平台默认";
  });
}

function choose(personal: boolean) {
  if (!service.value) return;
  if (service.value.personal === personal) {
    apply(service.value);
    return;
  }
  if (personal && !shared.value && !service.value.configured) {
    editing.value = true;
    notice.value = error.value = "";
    return;
  }
  void save(personal);
}
function saveNetwork() {
  return run(async () => {
    if (!network.value || !/^\d{1,5}$/.test(port.value)) throw new Error("请输入有效的代理端口");
    const { host, enabled } = network.value;
    network.value = await apiPostJson<Network>("/ai/memberModels/proxy", {
      workspaceId: props.workspaceId, enabled, host: host.trim(), port: Number(port.value),
    });
    notice.value = enabled ? "本机 HTTP 代理已启用" : "本机 HTTP 代理已关闭";
  });
}
</script>

<template>
  <section class="member-service" :aria-busy="busy">
    <template v-if="service">
      <div class="service-row">
        <div>
          <strong>当前使用{{ service.personal ? "个人配置" : "平台默认" }}</strong>
          <p>平台默认 · {{ platformLabel }}</p>
        </div>
        <div class="service-actions">
          <AppButton :type="!editing ? 'primary' : 'default'" :disabled="busy || saving" @click="choose(false)">平台默认</AppButton>
          <AppButton :type="editing ? 'primary' : 'default'" :disabled="busy || saving" @click="choose(true)">个人配置</AppButton>
        </div>
      </div>
      <p v-if="type === 'llm'">平台的策略、执笔和降 AI 共用默认文本模型。自配时可分别指定策略和执笔模型。</p>
      <p v-if="shared && editing && service.canManage">选择仅对你生效。下方模型由当前工作空间共享，修改会影响使用它的成员。</p>
      <p v-if="shared && editing && !service.canManage">
        {{ service.configured ? "已选用本空间的自配模型。" : "当前工作空间尚未配置模型。" }}请联系空间所有者或管理员维护模型库。
      </p>
      <p v-if="media">目前支持保存与测试模型目录，尚未接入生成任务。文件解析和媒体处理由平台统一提供。</p>
      <p v-if="type === 'zhuque'">朱雀用于正文 AI 检测和降 AI 后的复检。切换回平台会保留个人密钥。</p>
      <AppForm v-if="editing && !shared" layout="vertical" class="member-fields">
        <template v-if="media">
          <AppFormItem label="模型厂商">
            <AppSelect :value="draft?.providerKey" :options="providerOptions" @update:value="selectProvider" />
          </AppFormItem>
          <template v-if="draft && provider">
            <template v-for="(label, name) in labels" :key="name">
              <AppFormItem v-if="provider.fields.includes(name)" :label="label">
                <AppInput v-model:value="draft[name]" autocomplete="off" />
              </AppFormItem>
            </template>
            <AppFormItem v-if="provider.fields.includes('apiFormat')" label="API 格式">
              <AppSelect v-model:value="draft.apiFormat" :options="[{label:'OpenAI',value:'openai'},{label:'Anthropic',value:'anthropic'}]" />
            </AppFormItem>
          </template>
        </template>
        <AppFormItem label="API Key">
          <AppInputPassword v-model:value="key" autocomplete="new-password" :placeholder="placeholder" />
        </AppFormItem>
        <AppFormItem v-if="media && provider?.fields.includes('apiSecret')" label="API Secret">
          <AppInputPassword v-model:value="secret" autocomplete="new-password" :placeholder="placeholder" />
        </AppFormItem>
        <div class="service-actions">
          <AppButton type="primary" :disabled="busy" @click="save(true, 'edit')">保存并启用</AppButton>
          <AppButton v-if="media" :disabled="busy" @click="save(true, 'test')">测试模型目录</AppButton>
          <AppButton v-if="service.configured" danger :disabled="busy" @click="confirmClear ? save(false, 'clear') : confirmClear = true">
            {{ confirmClear ? "确认清除并改用平台" : "清除个人配置" }}
          </AppButton>
          <AppButton v-if="confirmClear" @click="confirmClear = false">取消</AppButton>
        </div>
      </AppForm>
    </template>
    <template v-else-if="network">
      <strong>本机 HTTP 代理</strong>
      <p>只用于自配模型、模型测试和个人朱雀检测。平台服务和灵感采集不经过此代理。</p>
      <AppForm v-if="network.available" layout="vertical" class="member-fields">
        <AppFormItem label="启用代理"><AppSwitch v-model:checked="network.enabled" /></AppFormItem>
        <AppFormItem label="代理 IP"><AppInput v-model:value="network.host" placeholder="127.0.0.1" /></AppFormItem>
        <AppFormItem label="代理端口"><AppInput v-model:value="port" inputmode="numeric" placeholder="1–65535" /></AppFormItem>
        <div><AppButton type="primary" :disabled="busy" @click="saveNetwork">保存代理</AppButton></div>
      </AppForm>
      <p v-else>请在本机启动服务并启用本机代理选项。连接中心服务时无法访问你电脑上的代理。</p>
    </template>
    <p v-if="busy" role="status">正在处理…</p>
    <p v-else-if="error" role="alert">{{ error }} <AppButton type="link" @click="load">重新加载</AppButton></p>
    <p v-else-if="notice" role="status">{{ notice }}</p>
  </section>
  <slot v-if="editing && shared && service?.canManage" />
</template>

<style scoped>
.member-service {
  display: grid;
  gap: 12px;
  padding: 18px;
  margin-bottom: 18px;
  border-radius: var(--studio-card-radius);
  background: var(--studio-card-surface);
  box-shadow: var(--studio-card-shadow);
}
.service-row, .service-actions {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px;
}
.service-row { justify-content: space-between; }
.member-service p { margin: 0; color: #64748b; font-size: 13px; line-height: 1.6; }
.member-service p[role="alert"] { color: #b91c1c; }
.member-service p[role="status"] { color: #047857; }
.member-fields { max-width: 620px; }
</style>
