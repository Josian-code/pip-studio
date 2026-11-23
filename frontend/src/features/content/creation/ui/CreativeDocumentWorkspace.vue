<script setup lang="ts">
import { computed, ref } from "vue";
import type { CreativeArticleWorkbenchActions } from "../model/creative-article-workbench";
import type { NeutralTextSelection } from "@/features/content/rich-editor";
import { AppAlert } from "@/shared/ui";
import type { CreativeBriefPreview } from "../api/creative-brief.api";
import type { ContentDocument } from "../api/content-revision.api";
import type { ImageEditTarget } from "../api/content-image-edit.api";
import { contentWorkspaceRegistry } from "../model/content-workspace-registry";

const props = withDefaults(defineProps<{
  document: ContentDocument;
  brief?: CreativeBriefPreview | undefined;
  accountName?: string | undefined;
  platformKey?: string | undefined;
  workspaceId: string;
  readOnly: boolean;
  saving: boolean;
  baseIdentity?: string;
  saveDisabled?: boolean;
  canConvert?: boolean;
  canEditSelection?: boolean;
  conversionKey?: string;
  itemId?: string;
  contentPlan?: Record<string, unknown> | null;
  active?: boolean;
  status?: string;
  message?: string;
  quality?: Record<string, unknown> | null;
  qualityChecking?: boolean;
  humanizing?: boolean;
  actions?: CreativeArticleWorkbenchActions;
}>(), { baseIdentity: "", saveDisabled: false, canConvert: false, canEditSelection: false, conversionKey: "" });
const emit = defineEmits<{
  change: [document: ContentDocument];
  save: [];
  convert: [document: Extract<ContentDocument, { schemaVersion: 2 | 3 }>];
  editSelection: [selection: NeutralTextSelection, instruction?: string];
  editImage: [target: ImageEditTarget];
  cropImage: [target: ImageEditTarget];
  interactionChange: [interacting: boolean];
}>();
const registration = computed(() => contentWorkspaceRegistry.resolve(props.document));
const workspaceComponent = computed(() => registration.value?.component ?? null);
const editor = ref<{ flush?: () => boolean; openDelivery?: () => Promise<void> } | null>(null);
defineExpose({ flush: () => editor.value?.flush?.() ?? true,
  openDelivery: () => editor.value?.openDelivery?.() });
function editSelection(selection: NeutralTextSelection, instruction?: string) {
  emit("editSelection", selection, instruction);
}
</script>

<template>
  <component
    ref="editor"
    :is="workspaceComponent"
    v-if="registration"
    :key="`${workspaceId}:${registration.contentType}:${document.schemaVersion}:${baseIdentity}`"
    :document="document"
    :brief="brief"
    :account-name="accountName"
    :platform-key="platformKey"
    :workspace-id="workspaceId"
    :read-only="readOnly"
    :saving="saving"
    :save-disabled="saveDisabled"
    :can-convert="canConvert"
    :can-edit-selection="canEditSelection"
    :conversion-key="conversionKey || baseIdentity"
    :item-id="itemId"
    :content-plan="contentPlan ?? document.contentPlan"
    :active="active"
    :status="status"
    :message="message"
    :quality="quality"
    :quality-checking="qualityChecking"
    :humanizing="humanizing"
    :actions="actions"
    @change="emit('change', $event)"
    @save="emit('save')"
    @convert="emit('convert', $event)"
    @edit-selection="editSelection"
    @edit-image="emit('editImage', $event)"
    @crop-image="emit('cropImage', $event)"
    @interaction-change="emit('interactionChange', $event)"
  >
    <template #actions><slot name="actions" /></template>
  </component>
  <AppAlert v-else type="warning" message="当前文档格式没有可用工作区，请保留原稿并核对版本。" />
</template>
