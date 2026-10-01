<script setup lang="ts">
import { computed } from "vue";
import type { NeutralTextSelection } from "@/features/content/rich-editor";
import { AppAlert } from "@/shared/ui";
import type { ContentDocument } from "../api/content-revision.api";
import type { ImageEditTarget } from "../api/content-image-edit.api";
import { contentWorkspaceRegistry } from "../model/content-workspace-registry";

const props = withDefaults(defineProps<{
  document: ContentDocument;
  workspaceId: string;
  readOnly: boolean;
  saving: boolean;
  baseIdentity?: string;
  saveDisabled?: boolean;
  canConvert?: boolean;
  canEditSelection?: boolean;
  conversionKey?: string;
}>(), { baseIdentity: "", saveDisabled: false, canConvert: false, canEditSelection: false, conversionKey: "" });
const emit = defineEmits<{
  change: [document: ContentDocument];
  save: [];
  convert: [document: Extract<ContentDocument, { schemaVersion: 2 | 3 }>];
  editSelection: [selection: NeutralTextSelection];
  editImage: [target: ImageEditTarget];
  cropImage: [target: ImageEditTarget];
  interactionChange: [interacting: boolean];
}>();
const registration = computed(() => contentWorkspaceRegistry.resolve(props.document));
const workspaceComponent = computed(() => registration.value?.component ?? null);
</script>

<template>
  <component
    :is="workspaceComponent"
    v-if="registration"
    :key="`${workspaceId}:${registration.contentType}:${document.schemaVersion}:${baseIdentity}`"
    :document="document"
    :workspace-id="workspaceId"
    :read-only="readOnly"
    :saving="saving"
    :save-disabled="saveDisabled"
    :can-convert="canConvert"
    :can-edit-selection="canEditSelection"
    :conversion-key="conversionKey || baseIdentity"
    @change="emit('change', $event)"
    @save="emit('save')"
    @convert="emit('convert', $event)"
    @edit-selection="emit('editSelection', $event)"
    @edit-image="emit('editImage', $event)"
    @crop-image="emit('cropImage', $event)"
    @interaction-change="emit('interactionChange', $event)"
  />
  <AppAlert v-else type="warning" message="当前文档格式没有可用工作区，请保留原稿并核对版本。" />
</template>
