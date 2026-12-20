<script setup lang="ts">
import { computed, ref } from "vue";
import { useRouter } from "vue-router";
import { AppButton, AppModal } from "@/shared/ui";
import { actionPath } from "../lib/actions";
import { useAssistantStore } from "../model";
import type { AssistantAction, AssistantCard } from "../api";

const props = defineProps<{ card: AssistantCard }>();
const router = useRouter();
const assistant = useAssistantStore();
const approve = ref(false);
const entries = computed(() => props.card.kind === "table" ? props.card.rows : props.card.items);
function run(action: AssistantAction) {
  if (action.command) {
    assistant.appendInstruction(action.command);
    return;
  }
  const path = actionPath(action);
  if (path) void router.push(path);
  else if (action.url && /^https?:\/\//i.test(action.url)) window.open(action.url, "_blank", "noopener,noreferrer");
}
function reference() {
  const card = props.card;
  if (!card.candidateId || !card.replacement) return;
  assistant.cite({ kind: "answer", label: "改稿候选", id: card.candidateId, text: card.replacement });
}
</script>
<template>
  <section class="pip-result">
    <strong>{{ card.title }}</strong>
    <p v-if="card.body || card.desc">{{ card.body || card.desc }}</p>
    <template v-if="card.kind === 'edit'">
      <div class="pip-compare">
        <div><small>原文</small><p class="pip-reply">{{ card.original }}</p></div>
        <div><small>候选</small><p class="pip-reply">{{ card.replacement }}</p></div>
      </div>
      <div class="pip-actions">
        <AppButton size="small" type="primary" :disabled="card.adopted || !assistant.canWrite || assistant.adopting"
          @click="approve = true">{{ card.adopted ? "已采用" : "采用到工作稿" }}</AppButton>
        <button v-if="card.selection && !card.adopted" type="button" class="pip-link"
          :disabled="assistant.busy || !assistant.canWrite" @click="assistant.continueEdit(card)">继续修改</button>
        <button type="button" class="pip-link" @click="reference">引用候选</button>
        <button v-if="card.contentItemId" type="button" class="pip-link"
          @click="run({label:'打开作品',actionKey:'editWork',contentItemId:card.contentItemId})">打开作品</button>
      </div>
      <AppModal :open="approve" title="采用这版修改？" ok-text="采用到工作稿" @cancel="approve = false"
        @ok="approve = false; assistant.adopt(card)">
        只替换原选区。原工作稿保留在历史版本中。
        <p class="pip-reply">{{ card.replacement }}</p>
      </AppModal>
    </template>
    <div v-for="(item,index) in entries" :key="item.id || index" class="pip-entry">
      <small>{{ item.tags?.join(" · ") || [item.account, item.status, item.time].filter(Boolean).join(" · ") }}</small>
      <strong>{{ item.title }}</strong>
      <p v-if="item.desc || item.summary">{{ item.desc || item.summary }}</p>
      <div class="pip-actions">
        <button v-for="action in item.actions" :key="action.label" type="button" class="pip-link"
          @click="run(action)">{{ action.label }}</button>
        <button v-if="item.title && (item.desc || item.summary)" type="button" class="pip-link"
          @click="assistant.cite({ kind: 'excerpt', id: String(item.id || index), label: item.title.slice(0,180),
            text: [item.title,item.desc || item.summary].join('\n') })">引用</button>
      </div>
    </div>
    <div v-if="card.actions?.length" class="pip-actions">
      <AppButton v-for="action in card.actions" :key="action.label" size="small"
        :type="action.primary ? 'primary' : 'default'" @click="run(action)">{{ action.label }}</AppButton>
    </div>
  </section>
</template>
