<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from "vue";
import { useRouter } from "vue-router";
import { Copy, Download, Laptop, RefreshCw } from "lucide-vue-next";
import { AppModal, AppButton } from "@/shared/ui";
import { buildApiUrl } from "@/shared/api/url";
import { buildPublicAssetUrl } from "@/shared/config";
import { appMessage } from "@/shared/lib/notification";
import { pairDevice, updateDevice, type Device, type Pair, type Target } from "../api";
import { desktopAssistant } from "../model/desktop";
import { names, useAssistantStore, type Choice } from "../model/assistant.store";

const props = defineProps<{ devicesOnly?: boolean }>();
const emit = defineEmits<{ close: [] }>();
const store = useAssistantStore();
const router = useRouter();
const scope = ref<Choice>(store.active.once ? "once" : "session");
const selected = computed(() => scope.value === "default" ? store.preference.target
  : scope.value === "session" ? store.active.session.target : store.current);
const desktop = desktopAssistant();
const busy = ref(false);
const localHint = ref("");
const openRequested = ref(0);
let mounted = true;
const pair = ref<Pair | null>(null);
const removing = ref<Device | null>(null);
const error = ref("");
const now = ref(Date.now());
const deviceList = computed(() => store.providers?.devices || []);
const paired = computed(() => deviceList.value.filter(device => device.status !== "pending"));
const pending = computed(() => pair.value && pair.value.expiresAt > now.value && !paired.value.some(d => d.deviceId === pair.value?.deviceId));
const endpoint = new URL(buildApiUrl("/execution/device/client"), location.origin);
const supported = endpoint.protocol === "https:" || ["127.0.0.1","localhost","[::1]"].includes(endpoint.hostname);
const command = computed(() => "node pip-connector.mjs pair " + encodeURIComponent(endpoint.href));
const scopes = [{ value:"session", text:"本对话" }, { value:"once", text:"仅本次" }, { value:"default", text:"我的默认" }] as const;
const state = { ready: "可使用", missing: "未安装", disabled: "未启用", unauthorized: "待登录",
  unverified: "待本机验证", incompatible: "版本不兼容", error: "检测失败" };
const file = buildPublicAssetUrl("assets/connector/pip-connector.mjs");
let poll: ReturnType<typeof setInterval>;
onMounted(() => {
  void store.detect();
  poll = setInterval(() => {
    now.value = Date.now();
    if (!document.hidden && !busy.value) void store.detect();
  }, 4000);
});
onBeforeUnmount(() => { mounted = false; clearInterval(poll); });

async function connectMac(mode: "pair" | "resume" | "setup", device?: Device) {
  if (!desktop || busy.value || !store.canWrite) return;
  const workspaceId = store.workspaceId;
  busy.value = true;
  error.value = "";
  localHint.value = "";
  try {
    const target = device || await pairDevice(workspaceId);
    if (!mounted || workspaceId !== store.workspaceId) return;
    const accepted = await desktop.postMessage({ mode, workspaceId, deviceId: target.deviceId,
      endpoint: endpoint.href, ...("code" in target ? { code: target.code } : {}) });
    if (accepted && mounted && workspaceId === store.workspaceId) {
      localHint.value = "请在 Mac 窗口完成授权，配对时核对标题栏中的 6 位数字。";
      await store.detect();
    }
  } catch (reason) {
    error.value = reason instanceof Error ? reason.message : "本机连接未完成，请检查工作台地址";
  } finally { busy.value = false; }
}

async function select(target: Target) {
  if (await store.choose(target, scope.value)) {
    if (scope.value === "default") appMessage.success("已设为本空间新对话的默认助手");
    emit("close");
  }
}
async function manage(action: "pair" | "confirm" | "refresh" | "revoke", device?: Device) {
  if (busy.value) return;
  busy.value = true;
  error.value = "";
  const workspace = store.workspaceId;
  try {
    if (action === "pair") {
      const generated = await pairDevice(workspace);
      if (mounted && workspace === store.workspaceId) pair.value = generated;
    }
    else if (device) {
      await updateDevice(workspace, device.deviceId, action, device.verification);
      if (action !== "refresh" && pair.value?.deviceId === device.deviceId) pair.value = null;
    }
    if (mounted && workspace === store.workspaceId) await store.detect();
  } catch (reason) {
    error.value = reason instanceof Error ? reason.message : "连接未完成，请重新检测";
  } finally {
    busy.value = false;
    removing.value = null;
  }
}
async function copy(value: string) {
  try { await navigator.clipboard.writeText(value); appMessage.success("已复制"); }
  catch { appMessage.info("请选中文字复制"); }
}
</script>

<template>
  <AppModal :open="true" :title="props.devicesOnly ? '已连接的电脑' : '选择助手'" :footer="null" size="md" @cancel="emit('close')">
    <div class="pip-options">
      <template v-if="!props.devicesOnly">
      <div class="pip-scopes">
        <button v-for="item in scopes" :key="item.value" type="button" :aria-pressed="scope === item.value"
          @click="scope = item.value">{{ item.text }}</button>
      </div>
      <small v-if="scope === 'default'">仅影响你在这个空间下的新对话。当前默认是 {{ store.label(store.preference.target) }}。</small>
      <small v-else-if="scope === 'once'">只用于下一次提问。发送后恢复为 {{ store.label(store.active.session.target) }}，快捷查询不占用这次选择。</small>
      <small v-else>切换后从下一条消息生效。跨助手接续时，可手动引用需要保留的回复。</small>
      <button type="button" :class="{ chosen: selected.provider === 'agentscope' }"
        :disabled="store.choosing || !store.canWrite" @click="select({ provider:'agentscope', deviceId:null })">
        <strong>平台助手 · AgentScope</strong>
        <span>{{ store.providers?.platformModel ? (store.providers.platformSource === "managed" ? "平台托管" : "我的配置") + " · " + store.providers.platformModel : '当前文本模型不可用' }}</span>
      </button>
      <small v-if="store.providers?.platformModel">平台聊天可参考近期对话、账号名称与方向，以及最近作品的标题、状态和更新时间。托管模型按本轮报价确认，自带配置由模型服务商计费。</small>
      <button v-if="!store.providers?.platformModel" type="button" class="pip-link"
        @click="emit('close'); router.push('/settings?section=models')">前往模型设置</button>
      </template>
      <div class="pip-device-head"><Laptop :size="18" /><strong>我的电脑</strong>
        <AppButton size="small" @click="store.detect()"><RefreshCw :size="14" /> 刷新</AppButton>
      </div>
      <p v-if="error || store.providerError" role="alert" class="pip-warning">{{ error || store.providerError }}</p>
      <p v-if="store.providers && !store.providers.installed">当前服务尚未启用连接器，请联系管理员更新数据库。</p>
      <p v-else-if="!supported">请在 HTTPS 站点或本机开发环境配对。</p>
      <template v-else-if="store.providers">
        <template v-if="desktop">
          <AppButton type="primary" :disabled="!store.canWrite" :loading="busy" @click="connectMac('pair')">连接这台 Mac</AppButton>
          <small>{{ localHint || "已内置连接器。首次连接时，请选择允许使用的本机助手。已配对可直接恢复。" }}</small>
        </template>
        <template v-else>
          <p v-if="!paired.length">还没有连接电脑。可以启动已安装的连接器，也可以在下方下载。</p>
          <a class="pip-link" href="pipstudio://connect" @click="openRequested = Date.now()">打开 Mac 桌面端</a>
          <small v-if="openRequested && !paired.some(item => item.online)">{{ now - openRequested > 12000 ?
            "暂未收到连接响应。请打开桌面端连接这台 Mac，或使用下方的独立连接器。" :
            "请在桌面端打开同一工作台，选择「连接这台 Mac」。" }}</small>
        </template>
        <div v-for="device in paired" :key="device.deviceId" class="pip-device">
          <div class="pip-device-head">
            <strong>{{ device.name }}</strong>
            <span>{{ device.status === 'expired' ? '已过期' : device.status === 'proposed' ? '待确认' :
              device.online ? '在线' : '离线' }}</span>
            <button type="button" class="pip-link" @click="removing = device">解除</button>
          </div>
          <template v-if="device.status === 'proposed'">
            <p>请核对电脑上显示的 6 位数字。只确认你本人发起的连接。</p>
            <strong class="pip-code">{{ device.verification }}</strong>
            <AppButton type="primary" :loading="busy" :disabled="!store.canWrite" @click="manage('confirm', device)">数字一致，确认配对</AppButton>
          </template>
          <template v-else-if="device.status === 'paired'">
            <small v-if="device.lastSeenAt && !device.online">最近在线 {{ new Date(device.lastSeenAt).toLocaleString() }}</small>
            <div v-if="desktop" class="pip-actions">
              <AppButton v-if="!device.online" size="small" :disabled="busy || !store.canWrite" @click="connectMac('resume', device)">在本机恢复</AppButton>
              <AppButton size="small" :disabled="busy || !store.canWrite" @click="connectMac('setup', device)">管理本机授权</AppButton>
            </div>
            <p v-if="!desktop && !device.online">请在这台电脑上运行 <code>node pip-connector.mjs start</code> 恢复连接。</p>
            <p v-if="device.online && !device.agents.length">等待电脑上报检测结果…</p>
            <div class="pip-options">
              <button v-for="agent in device.agents" :key="agent.provider" type="button"
                :class="{ chosen: selected.deviceId === device.deviceId && selected.provider === agent.provider }"
                :disabled="props.devicesOnly || !device.online || device.refreshing || agent.status !== 'ready' || store.choosing || !store.canWrite"
                @click="select({provider: agent.provider, deviceId: device.deviceId})">
                <strong>{{ names[agent.provider] }} {{ agent.version }}</strong>
                <span>{{ state[agent.status] }}<template v-if="agent.status === 'ready'"> · {{ agent.provider === "codex" ? "本机默认模型" : "跟随本机配置" }}</template></span>
              </button>
            </div>
            <small v-if="device.checkedAt">最近检测 {{ new Date(device.checkedAt).toLocaleString() }}</small>
            <button type="button" class="pip-link" :disabled="busy || !device.online || device.refreshing"
              @click="manage('refresh', device)">{{ device.refreshing ? "正在检测…" : "重新检测" }}</button>
            <p v-if="device.agents.some(a => a.status !== 'ready')">请在电脑上检查安装、版本和登录状态。<template v-if="!desktop">要修改路径或启用助手，请按 Ctrl+C 暂停，再运行 <code>node pip-connector.mjs setup</code>。</template></p>
            <details v-if="device.agents.length" class="pip-guide">
              <summary>本机助手使用哪个模型？</summary>
              <p>只使用已授权程序的文本功能。切换助手不会修改平台的模型设置。</p>
              <p>Codex 使用本机登录和默认模型，受限模式会忽略自定义配置和规则。</p>
              <p>Claude Code 使用本机登录或受支持的 API 配置。</p>
              <p>DeepSeek Harness 目前支持 0.3.0-rc.3，需要连接器能读取本机的 DEEPSEEK_API_KEY。若从 Finder 打开时显示待登录，可在已配置密钥的终端启动独立连接器。请勿把密钥发到对话里。</p>
            </details>
          </template>
        </div>
        <details :open="(!desktop && !paired.length) || Boolean(pending)" class="pip-guide">
          <summary>{{ desktop ? "连接其他电脑" : "下载连接器并配对" }}</summary>
          <div class="pip-options">
            <p>1. 在目标电脑上使用 Node.js 22 或更高版本，下载后在文件所在目录打开终端。</p>
            <a class="pip-link" :href="file" download="pip-connector.mjs"><Download :size="15" /> 下载 Pip 连接器</a>
            <p>2. 复制并运行这条命令。本机可选择启用哪些助手。</p>
            <button type="button" @click="copy(command)"><code>{{ command }}</code><Copy :size="15" /></button>
            <p>3. 生成配对码，在连接器中输入，再核对两端显示的数字。</p>
            <button v-if="pending && pair" type="button" @click="copy(pair.code)">
              <code>{{ pair.code }}</code><span>5 分钟有效 · 点击复制</span>
            </button>
            <AppButton v-else type="primary" :disabled="busy || !store.canWrite" @click="manage('pair')">生成配对码</AppButton>
          </div>
        </details>
        <small>本机助手使用电脑上的模型配置，可能调用外部收费模型。配对 30 天有效，解除后需要重新配对。</small>
      </template>
    </div>
    <AppModal :open="Boolean(removing)" title="解除电脑连接？" ok-text="解除" :confirm-loading="busy"
      @cancel="removing = null" @ok="removing && manage('revoke', removing)">
      {{ removing?.name }} 将无法领取新任务，执行中的结果也不会再被接收。
    </AppModal>
  </AppModal>
</template>

<style src="./assistant.css"></style>
