<script setup lang="ts">
import { computed } from "vue";
import { AlertTriangle, Info } from "lucide-vue-next";

import AppButton from "../button/AppButton.vue";
import AppModal from "../modal/AppModal.vue";

defineOptions({ name: "AppConfirmModal" });

const open = defineModel("open", {
  type: Boolean,
  default: false,
});

interface AppConfirmModalProps {
  cancelText?: string | undefined;
  confirmLoading?: boolean | undefined;
  description?: string | undefined;
  okText?: string | undefined;
  target?: string | undefined;
  targetLabel?: string | undefined;
  title?: string | undefined;
  tone?: string | undefined;
  width?: number | undefined;
}

const props = withDefaults(defineProps<AppConfirmModalProps>(), {
  cancelText: "取消",
  confirmLoading: false,
  description: "",
  okText: "确认",
  target: "",
  targetLabel: "将要操作",
  title: "",
  tone: "danger",
  width: 360,
});

const emit = defineEmits<{
  cancel: [];
  confirm: [];
}>();

const canCancel = computed(() => !props.confirmLoading);
const hasTarget = computed(() => Boolean(props.target.trim()));
const isDanger = computed(() => props.tone === "danger");
const modalBodyClass = computed(() => (hasTarget.value ? undefined : "hidden"));
const targetText = computed(() => props.target.trim());
const titleText = computed(() => props.title || "确认操作");
const IconComponent = computed(() => (isDanger.value ? AlertTriangle : Info));

function handleCancel() {
  if (!canCancel.value) return;
  open.value = false;
  emit("cancel");
}
</script>

<template>
  <AppModal
    v-model:open="open"
    centered
    class="app-confirm-modal"
    :closable="canCancel"
    :description="description"
    :body-class="modalBodyClass"
    :footer="null"
    :mask-closable="canCancel"
    :title="titleText"
    :width="width"
    @cancel="handleCancel"
  >
    <div v-if="hasTarget" class="app-confirm-modal-body" :class="{ danger: isDanger }">
      <component :is="IconComponent" class="app-confirm-modal-icon" aria-hidden="true" />
      <div class="app-confirm-modal-target">
        <span>{{ targetLabel }}：</span>
        <strong :title="targetText">{{ targetText }}</strong>
      </div>
    </div>
    <template #footer>
      <AppButton :disabled="!canCancel" @click="handleCancel">{{ cancelText }}</AppButton>
      <AppButton :danger="isDanger" type="primary" :loading="confirmLoading" @click="emit('confirm')">
        {{ okText }}
      </AppButton>
    </template>
  </AppModal>
</template>

<style scoped>
.app-confirm-modal-body {
  display: grid;
  grid-template-columns: 22px minmax(0, 1fr);
  gap: 10px;
  align-items: center;
  min-height: 24px;
}

.app-confirm-modal-icon {
  width: 22px;
  height: 22px;
  color: var(--studio-ui-blue);
}

.app-confirm-modal-body.danger .app-confirm-modal-icon {
  color: var(--studio-ui-red);
}

.app-confirm-modal-target {
  width: 100%;
  min-width: 0;
  display: flex;
  align-items: baseline;
  gap: 2px;
  text-align: left;
}

.app-confirm-modal-target span {
  color: var(--studio-ui-text-faint);
  flex: 0 0 auto;
  font-size: 14px;
  font-weight: 500;
  line-height: 20px;
}

.app-confirm-modal-target strong {
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  color: var(--studio-ui-text);
  font-size: 16px;
  font-weight: 600;
  line-height: 24px;
}
</style>
