<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from "vue";
import { useRouter } from "vue-router";
import { ArrowUp, ChevronDown, History, MessageSquarePlus, Paperclip, Sparkles, Square, X } from "lucide-vue-next";
import { AppButton, AppModal, AppTextarea } from "@/shared/ui";
import { useAssistantStore, names } from "../model/assistant.store";
import AssistantResult from "./AssistantResult.vue";
import AssistantProviders from "./AssistantProviders.vue";
import type { Reference } from "../api";

const props = defineProps<{ home?: boolean }>();
const store = useAssistantStore();
const router = useRouter();
const chat = computed(() => store.active);
const input = ref<HTMLTextAreaElement>();
const thread = ref<HTMLElement>();
const panel = ref<"history" | "target" | "add" | "reference" | "clear" | null>(null);
const excerpt = ref("");
const reference = ref<Reference | null>(null);
const excerptHint = computed(() => {
  if (chat.value.selection) return "请先移除改稿选区，再添加资料";
  if (chat.value.refs.length >= 8) return "已有 8 份引用，请先移除一份再添加";
  const remaining = store.referenceRoom - excerpt.value.trim().length;
  return remaining < 0 ? `引用总长超出 ${-remaining} 字，请缩短摘录或移除其他引用` : "";
});
const clearing = ref(false);
const compact = computed(() => !props.home || chat.value.turns.length > 0);
const activeShortcut = computed(() => !chat.value.refs.length && !chat.value.selection &&
  chat.value.shortcut && chat.value.shortcut.message === chat.value.draft);
const source = computed(() => {
  if (activeShortcut.value) return "平台查询 · 只读取当前空间资料，无需调用模型";
  if (store.current.deviceId) {
    if (!store.ready(store.current)) return "请检查电脑连接";
    return store.current.provider === "codex" ? "本机默认模型 · 忽略自定义配置，可能联网"
      : "跟随本机配置 · 模型可能联网";
  }
  if (!store.providers) return store.providerError || "读取空间配置中";
  if (!store.providers.platformModel) return "当前文本模型不可用";
  const origin = store.providers.platformSource === "managed" ? "平台托管 · 发送前确认额度" : "我的配置 · 服务商计费";
  return store.providers.platformModel + " · " + origin;
});
const previous = computed(() => [...chat.value.turns].reverse().find(
  turn => turn.status === "completed" && (turn.assistantText || turn.cards?.some(card => card.replacement))));
function focus() {
  void nextTick(() => {
    input.value?.focus({ preventScroll: true });
    input.value?.scrollIntoView?.({ block: "nearest", behavior: "smooth" });
  });
}
function keydown(event: KeyboardEvent) {
  if (event.key !== "Enter" || event.shiftKey || event.ctrlKey || event.altKey || event.metaKey ||
      event.isComposing || event.keyCode === 229) return;
  event.preventDefault();
  void store.prepare();
}
function showRef(item: Reference) {
  reference.value = item;
  panel.value = "reference";
}
function addExcerpt() {
  if (!excerpt.value.trim() || excerptHint.value) return;
  if (!store.cite({ kind: "excerpt", id: crypto.randomUUID(), label: "文字摘录", text: excerpt.value.trim() })) return;
  excerpt.value = "";
  panel.value = null;
}
function usePrevious() {
  const turn = previous.value;
  if (!turn) return;
  if (store.cite({ kind: "answer", id: turn.id, label: "上一版回复", text:
    turn.cards?.find(card => card.replacement)?.replacement || turn.assistantText })) panel.value = null;
}
function go(path: string) {
  panel.value = null;
  void router.push(path);
}
async function older() {
  const el = thread.value;
  if (!el) return;
  const height = el.scrollHeight;
  const position = el.scrollTop;
  await store.open(chat.value.session, true);
  await nextTick();
  el.scrollTop = el.scrollHeight - height + position;
}
function scroll(force = false) {
  const el = thread.value;
  if (!force && el && el.scrollHeight - el.clientHeight - el.scrollTop > 90) return;
  void nextTick(() => { if (thread.value) thread.value.scrollTop = thread.value.scrollHeight; });
}
watch(() => store.focusRequest, focus);
watch(() => chat.value, () => { panel.value = null; reference.value = null; excerpt.value = ""; scroll(true); });
watch(() => [chat.value.turns.length, chat.value.turns.at(-1)?.assistantText, chat.value.turns.at(-1)?.cards?.length],
  () => scroll());
watch(() => chat.value.draft, () => {
  void nextTick(() => {
    if (!input.value) return;
    input.value.style.height = "auto";
    input.value.style.height = Math.min(input.value.scrollHeight, 166) + "px";
  });
}, { immediate: true });
let timer: ReturnType<typeof setInterval>;
onMounted(() => {
  scroll(true);
  timer = setInterval(() => {
    if (!document.hidden && store.current.deviceId && panel.value !== "target") void store.detect();
  }, 16000);
});
onBeforeUnmount(() => clearInterval(timer));
</script>

<template>
  <div class="pip-chat" :class="{ 'pip-chat-home': home, 'pip-chat-panel': !home }">
    <header class="pip-chat-tools">
      <button type="button" aria-label="对话历史" @click="panel = 'history'; store.list()">
        <History :size="16" /><span>{{ chat.session.sessionId ? chat.session.title : "对话历史" }}</span><ChevronDown :size="14" />
      </button>
      <button type="button" aria-label="新对话" @click="store.blank()">
        <MessageSquarePlus :size="16" />新对话
      </button>
    </header>

    <div v-if="chat.turns.length || !home" ref="thread" class="pip-chat-log" role="log" aria-label="对话记录">
      <div v-if="!chat.turns.length" class="pip-chat-empty">
        <Sparkles :size="24" /><strong>今天想完成什么？</strong>
        <p>一起找灵感、打磨文字，或继续上次的创作。</p>
      </div>
      <button v-if="chat.more" class="pip-link" type="button" :disabled="chat.loading" @click="older">查看更早的消息</button>
      <article v-for="turn in chat.turns" :key="turn.id" class="pip-turn">
        <div class="pip-question">{{ turn.userMessage }}</div>
        <small v-if="turn.references?.length" class="pip-source">{{ turn.references.join(" · ") }}</small>
        <div class="pip-author">
          <Sparkles :size="14" />
          <span v-if="turn.shortcut">平台查询</span>
          <span v-else>{{ turn.deviceName || (turn.target?.deviceId ? "本机" : "平台") }} · {{ names[turn.target?.provider || "agentscope"] }}</span>
          <button v-if="turn.jobId" type="button" class="pip-link" @click="go('/tasks/detail?jobId=' + turn.jobId)">查看任务</button>
        </div>
        <small v-if="turn.modelLabel || turn.usage" class="pip-source">{{ [turn.modelLabel, turn.usage].filter(Boolean).join(" · ") }}</small>
        <p v-if="turn.assistantText" class="pip-reply" :class="{ 'pip-warning': ['failed','unknown'].includes(turn.status) }">
          {{ turn.assistantText }}
        </p>
        <p v-if="['running','sending','stopping'].includes(turn.status)" role="status" class="pip-dim">
          {{ turn.status === "stopping" ? "正在停止，等待确认…" : turn.progress || (turn.jobId ? "正在等待结果…" : "处理中…") }}
        </p>
        <AssistantResult v-for="(card, i) in turn.cards" :key="i" :card="card" />
        <button v-if="turn.assistantText && turn.status === 'completed' && !turn.cards?.length"
          type="button" class="pip-link" @click="store.cite({ kind: 'answer', id: turn.id, label: '助手回复', text: turn.assistantText })">引用这条回复</button>
      </article>
    </div>

    <div v-if="chat.error || store.historyError" role="alert" class="pip-warning">
      {{ chat.error || store.historyError }}
      <button type="button" class="pip-link" @click="store.check()">重新查询</button>
    </div>
    <div class="pip-write">
      <div v-if="chat.refs.length || chat.selection" class="pip-citations">
        <div v-for="(item, i) in chat.refs" :key="item.kind + item.id">
          <button type="button" @click="showRef(item)">{{ item.label }}</button>
          <button type="button" :aria-label="'移除' + item.label" @click="chat.refs.splice(i,1)"><X :size="13" /></button>
        </div>
        <div v-if="chat.selection">
          <button type="button" @click="showRef({kind:'excerpt', id:'selection', label:'当前选区', text:chat.selection.selectedText})">
            改写选区 · {{ chat.selection.selectedText.length }} 字
          </button>
          <button type="button" aria-label="移除选区" @click="store.removeSelection()"><X :size="13" /></button>
        </div>
      </div>
      <textarea ref="input" v-model="chat.draft" aria-label="输入你的创作需求" :rows="compact ? 2 : 3"
        :disabled="!store.canWrite" :maxlength="chat.selection ? 1000 : 8000"
        :placeholder="!store.canWrite ? '当前空间需要创作权限' : compact ? '说说接下来想做什么…' : '说一句你的想法，比如找灵感、起草、翻作品、处理待发布'"
        @keydown="keydown" />
      <div class="pip-compose">
        <button type="button" class="pip-cite-button" aria-label="添加引用" @click="panel = 'add'"><Paperclip :size="17" /></button>
        <button type="button" class="pip-picker" aria-label="选择执行器" @click="panel = 'target'">
          <span class="pip-indicator" :class="{ connected: store.ready(store.current) }" />
          <span>{{ store.label(store.current) }}{{ chat.once ? " · 仅本次" : "" }}</span><ChevronDown :size="14" />
        </button>
        <button v-if="store.running" type="button" class="pip-send" aria-label="停止回复"
          :disabled="store.running.status !== 'running'" @click="store.stop()"><Square :size="14" fill="currentColor" /></button>
        <button v-else type="button" class="pip-send" aria-label="发送"
          :disabled="!store.canWrite || !chat.draft.trim() || store.busy" @click="store.prepare()"><ArrowUp :size="19" /></button>
      </div>
      <div class="pip-source">{{ source }}
        <button v-if="!store.current.deviceId && !store.providers?.platformModel && !activeShortcut" type="button"
          class="pip-link" @click="go('/settings?section=models')">模型设置</button>
      </div>
    </div>

    <AssistantProviders v-if="panel === 'target'" @close="panel = null" />
    <AppModal :open="panel === 'history'" title="对话历史" :footer="null" @cancel="panel = null">
      <div class="pip-options">
        <button v-for="(draft, i) in store.drafts" :key="'draft-' + i" type="button"
          @click="panel = null; store.resumeDraft(draft)">
          <strong>{{ draft.draft.slice(0,32) || draft.selection?.selectedText.slice(0,32) || draft.refs[0]?.label || "新对话" }}</strong>
          <span>本页草稿 · {{ store.label(draft.once || draft.session.target) }}</span>
        </button>
        <button v-for="row in store.conversations" :key="row.sessionId || ''" type="button"
          :class="{ chosen: chat.session.sessionId === row.sessionId }" @click="panel = null; store.open(row)">
          <strong>{{ row.title }}</strong>
          <small v-if="store.hasDraft(row.sessionId)">有草稿</small>
          <small v-if="row.status === 'running'">进行中</small>
          <span>{{ row.updatedAt?.slice(0,16).replace("T"," ") }} · {{ store.label(row.target) }}</span>
        </button>
        <p v-if="!store.conversations.length && !store.drafts.length">{{ store.historyError || "发送第一条消息后，会话会保存在这里。" }}</p>
        <AppButton v-if="store.moreSessions" @click="store.list(true)">更多对话</AppButton>
        <AppButton v-if="chat.session.sessionId" :disabled="store.busy" @click="panel = 'clear'">清除当前对话</AppButton>
      </div>
    </AppModal>
    <AppModal :open="panel === 'clear'" title="清除当前对话？" ok-text="确认清除" :confirm-loading="clearing"
      @cancel="panel = null" @ok="clearing = true; store.clear().finally(() => { clearing = false; panel = null; })">
      清除后无法从历史中找回这段对话。其他对话、作品和任务会保留。
    </AppModal>
    <AppModal :open="panel === 'add'" title="添加引用" :footer="null" @cancel="panel = null">
      <div class="pip-options">
        <button v-if="previous" type="button" @click="usePrevious">上一版回复</button>
        <button type="button" @click="go('/dashboard?focus=ideas')">从首页引用灵感或作品摘要</button>
        <button type="button" @click="go('/materials')">从素材库引用模板说明</button>
        <AppTextarea v-model:value="excerpt" aria-label="文字摘录" :rows="4" placeholder="也可以粘贴一段希望助手参考的文字" />
        <p v-if="excerptHint" class="pip-warning" role="alert">{{ excerptHint }}</p>
        <small v-else>本段 {{ excerpt.trim().length }} 字，可添加 {{ store.referenceRoom }} 字。每轮最多引用 8 份资料。</small>
        <AppButton type="primary" :disabled="!excerpt.trim() || Boolean(excerptHint)" @click="addExcerpt">引用这段文字</AppButton>
      </div>
    </AppModal>
    <AppModal :open="panel === 'reference'" :title="reference?.label" :footer="null" @cancel="panel = null">
      <p class="pip-reply">{{ reference?.text }}</p>
    </AppModal>
    <AppModal :open="Boolean(store.preview)" title="确认本轮内容" ok-text="确认发送" cancel-text="返回编辑"
      @cancel="store.preview = null" @ok="store.confirm()">
      <div v-if="store.preview" class="pip-options">
        <strong>{{ store.preview.label }}</strong>
        <p v-if="store.preview.payload.target.deviceId">电脑将收到下列文字。本机助手可能联网，费用由你的模型服务商收取。Pip 会保存本轮对话。</p>
        <p v-else-if="store.preview.quote?.maximumQuotaUnits">本次选区改稿最高使用 {{ store.preview.quote.maximumQuotaUnits }} 额度。</p>
        <template v-else-if="store.preview.model">
          <p>{{ store.preview.model.source === "managed" ? "平台托管" : "我的配置" }} · {{ store.preview.model.model }}
            <span v-if="store.preview.model.planner">，意图识别使用 {{ store.preview.model.planner }}</span>
          </p>
          <p v-if="store.preview.model.maximumUnits">本轮最多调用 {{ store.preview.model.maximumCalls }} 次，最高使用
            <strong>{{ store.preview.model.maximumUnits }} 额度</strong>，按实际用量结算。</p>
          <p v-else>费用由你的模型服务商收取。使用相同配置继续对话时，发送会直接提交。</p>
          <small v-if="store.preview.model.notice">{{ store.preview.model.notice }}</small>
          <details v-if="store.preview.model.context" class="pip-guide">
            <summary>一并提供给模型的上下文</summary>
            <p class="pip-reply">{{ store.preview.model.context }}</p>
          </details>
        </template>
        <p v-else>使用你在模型设置中选择的配置，费用由模型服务商收取。</p>
        <p class="pip-reply">{{ store.preview.payload.message }}</p>
        <div v-for="item in store.preview.payload.contextRefs" :key="item.id">
          <strong>{{ item.label }}</strong><p class="pip-reply">{{ item.text }}</p>
        </div>
        <div v-if="store.preview.payload.selection">
          <strong>待改写选区</strong>
          <p class="pip-reply">{{ store.preview.payload.selection.selectedText }}</p>
          <small v-if="!store.preview.payload.target.deviceId">平台改稿还会参考标题、摘要、选区附近的文字与原创作要求。</small>
          <small>先生成候选，审阅并采用后才会更新工作稿。</small>
        </div>
      </div>
    </AppModal>
  </div>
</template>

<style src="./assistant.css"></style>
