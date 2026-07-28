<script setup lang="ts">
import type { VNodeRef } from "vue";
import { computed } from "vue";
import { Send } from "lucide-vue-next";
import type { HomeRecord } from "../model/state";

interface IntentAction extends HomeRecord {
  label?: string | undefined;
  primary?: boolean | undefined;
}

type AssistantTableColumn = {
  key: string;
  label: string;
};

interface AssistantRow extends HomeRecord {
  id?: string | number | undefined;
  title?: string | undefined;
  actions?: IntentAction[] | undefined;
}

type AssistantCard = {
  title?: string | undefined;
  desc?: string | undefined;
  body?: string | undefined;
  commandId?: string | number | undefined;
  commandStatus?: string | undefined;
  commandType?: string | undefined;
  jobStatus?: string | undefined;
  tone?: string | undefined;
  kind?: string | undefined;
  columns?: AssistantTableColumn[] | undefined;
  rows?: AssistantRow[] | undefined;
  items?: Array<{
    id?: string | number | undefined;
    title?: string | undefined;
    desc?: string | undefined;
    tags?: string[] | undefined;
    tone?: string | undefined;
    actions?: IntentAction[] | undefined;
  }>;
  actions?: IntentAction[] | undefined;
};

type ConversationTurn = {
  id: string | number;
  text?: unknown | undefined;
  statusMessages?: unknown[] | undefined;
  loading?: boolean | undefined;
  assistantText?: string | undefined;
  cards?: AssistantCard[] | undefined;
  error?: string | undefined;
};

type PromptSuggestion = {
  text: string;
  label: string;
};

type DashboardHeroComposerProps = {
  assistantStreaming?: boolean | undefined;
  chatStarted?: boolean | undefined;
  commandText?: string | undefined;
  conversation?: unknown[] | undefined;
  hasRowActions: (card: AssistantCard) => boolean;
  latestStatus: (turn: unknown) => string;
  promptSuggestions?: PromptSuggestion[] | undefined;
  setAssistantBodyRef?: VNodeRef | undefined;
  setComposerInputRef?: VNodeRef | undefined;
  tagClass?: ((tone?: string) => string) | undefined;
};

const props = withDefaults(defineProps<DashboardHeroComposerProps>(), {
  assistantStreaming: false,
  chatStarted: false,
  commandText: "",
  conversation: () => [],
  promptSuggestions: () => [],
  setAssistantBodyRef: () => {},
  setComposerInputRef: () => {},
  tagClass: () => "",
});

const emit = defineEmits<{
  "fill-command": [text: string];
  "open-path": [path: string];
  "resize-composer": [];
  "run-intent-action": [action: IntentAction];
  "send-command": [];
  "update:commandText": [value: string];
}>();

const conversationRows = computed(() => props.conversation as ConversationTurn[]);
const promptSuggestionRows = computed(() => props.promptSuggestions as PromptSuggestion[]);

function handleCommandInput(event: Event) {
  const target = event.target as HTMLTextAreaElement | null;
  emit("update:commandText", target?.value ?? "");
  emit("resize-composer");
}
</script>

<template>
  <section class="creator-hero" :class="{ 'is-chatting': chatStarted }">
    <div class="start-copy">
      <span class="kicker">PIP STUDIO</span>
      <h1>今天想创作什么？</h1>
    </div>

    <div class="creator-chat-area" :class="{ 'has-thread': chatStarted }">
      <div class="composer" :class="{ 'has-thread': chatStarted }">
        <div v-if="chatStarted" :ref="setAssistantBodyRef" class="assistant-thread">
          <div v-for="turn in conversationRows" :key="turn.id" class="conversation-turn">
            <div class="bubble user">{{ turn.text }}</div>

            <div v-if="turn.loading" class="thinking-row">
              <span class="thinking-mark" aria-hidden="true"></span>
              <div>
                <strong>思考中</strong>
                <span>{{ latestStatus(turn) }}</span>
              </div>
            </div>

            <div v-if="turn.assistantText" class="assistant-reply">
              <span class="assistant-avatar">AI</span>
              <div class="bubble assistant">{{ turn.assistantText }}</div>
            </div>

            <div v-if="turn.cards?.length" class="assistant-card-grid">
              <div
                v-for="card in turn.cards"
                :key="`${turn.id}-${card.title}`"
                class="intent-card"
                :class="[card.tone, card.kind]"
              >
                <div class="result-top">
                  <div>
                    <strong>{{ card.title }}</strong>
                    <span v-if="card.desc">{{ card.desc }}</span>
                    <p v-if="card.body" class="assistant-card-body">{{ card.body }}</p>
                    <div v-if="card.commandId || card.jobStatus" class="assistant-command-meta">
                      <span v-if="card.commandType">{{ card.commandType }}</span>
                      <span v-if="card.commandStatus">Command {{ card.commandStatus }}</span>
                      <span v-if="card.commandId">#{{ card.commandId }}</span>
                      <span v-if="card.jobStatus">Job {{ card.jobStatus }}</span>
                    </div>
                  </div>
                </div>

                <div v-if="card.kind === 'table'" class="assistant-table-wrap">
                  <table class="assistant-table">
                    <thead>
                      <tr>
                        <th v-for="column in card.columns || []" :key="column.key">{{ column.label }}</th>
                        <th v-if="hasRowActions(card)">操作</th>
                      </tr>
                    </thead>
                    <tbody>
                      <tr v-for="row in card.rows || []" :key="row.id || row.title">
                        <td v-for="column in card.columns || []" :key="column.key">
                          {{ row[column.key] || "-" }}
                        </td>
                        <td v-if="hasRowActions(card)">
                          <div class="inline table-actions">
                            <button
                              v-for="intentAction in row.actions || []"
                              :key="intentAction.label"
                              type="button"
                              class="home-btn mini"
                              :class="{ primary: intentAction.primary }"
                              @click="emit('run-intent-action', intentAction)"
                            >
                              {{ intentAction.label }}
                            </button>
                          </div>
                        </td>
                      </tr>
                    </tbody>
                  </table>
                  <div v-if="!card.rows?.length" class="assistant-card-empty">没有匹配内容</div>
                </div>

                <div v-else-if="card.items?.length" class="intent-list">
                  <article v-for="item in card.items" :key="item.id || item.title" class="intent-row">
                    <div>
                      <div v-if="item.tags?.length" class="tag-row">
                        <span v-for="tag in item.tags" :key="tag" :class="tagClass(item.tone)">{{ tag }}</span>
                      </div>
                      <strong>{{ item.title }}</strong>
                      <p v-if="item.desc">{{ item.desc }}</p>
                    </div>
                    <div v-if="item.actions?.length" class="inline">
                      <button
                        v-for="intentAction in item.actions"
                        :key="intentAction.label"
                        type="button"
                        class="home-btn"
                        :class="{ primary: intentAction.primary }"
                        @click="emit('run-intent-action', intentAction)"
                      >
                        {{ intentAction.label }}
                      </button>
                    </div>
                  </article>
                </div>

                <div v-if="card.actions?.length" class="inline">
                  <button
                    v-for="intentAction in card.actions"
                    :key="intentAction.label"
                    type="button"
                    class="home-btn"
                    :class="{ primary: intentAction.primary }"
                    @click="emit('run-intent-action', intentAction)"
                  >
                    {{ intentAction.label }}
                  </button>
                </div>
              </div>
            </div>

            <div v-if="turn.error" class="bubble error">{{ turn.error }}</div>
          </div>
        </div>

        <div class="composer-input-row">
          <button class="composer-plus" type="button" aria-label="打开模板" @click="emit('open-path', '/materials')">
            +
          </button>
          <textarea
            :ref="setComposerInputRef"
            :value="commandText"
            aria-label="输入你的创作需求"
            placeholder="说一句你的想法，比如找灵感、起草、翻作品、处理待发布"
            rows="1"
            @input="handleCommandInput"
            @keydown.enter.exact.prevent="emit('send-command')"
          />
          <button class="send-btn" type="button" :disabled="assistantStreaming" @click="emit('send-command')">
            <Send />
          </button>
        </div>
      </div>

      <div class="prompt-suggestions" aria-label="提示词">
        <button
          v-for="item in promptSuggestionRows"
          :key="item.text"
          type="button"
          class="suggestion-pill"
          @click="emit('fill-command', item.text)"
        >
          {{ item.label }}
        </button>
      </div>
    </div>
  </section>
</template>
