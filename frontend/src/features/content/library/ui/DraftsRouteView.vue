<script setup lang="ts">
import { inject } from "vue";
import { appMessage as message } from "@/shared/lib/notification";

import DraftsPageView from "./DraftsPageView.vue";
import { useDraftsPageRuntime } from "../model/runtime/useDraftsPageRuntime";

const refreshShellSession = inject("refreshShellSession", async () => {});
const openCreationLauncher = inject<() => void>("openCreationLauncher", () => {});

const {
  activeFolder,
  activeFolderPath,
  closeFolder,
  closeFolderComposer,
  closeDeleteConfirm,
  closePublishTargetPicker,
  confirmFolderComposer,
  confirmDelete,
  confirmPublishTarget,
  createFolder,
  createWork,
  deleteFolder,
  deleteBusy,
  deleteConfirmDescription,
  deleteConfirmMeta,
  deleteConfirmTitle,
  formatWorkTime,
  handleFolderDragEnter,
  handleFolderDragEnd,
  handleFolderDragLeave,
  handleFolderDragOver,
  handleFolderDragStart,
  handleFolderDrop,
  handleWorkDragEnter,
  handleWorkDragEnd,
  handleWorkDragLeave,
  handleWorkDragOver,
  handleWorkDragStart,
  handleWorkDrop,
  moveWorkToFolder,
  openFolder,
  openDraft,
  openPublishAccountSettings,
  publishWork,
  reviewLegacyWork,
  renameFolder,
  removeDraft,
  state,
  toggleFavoriteWork,
  toggleFolderPinned,
  updateFolderComposerName,
  updatePublishTargetAccount,
  updatePublishTargetCreationType,
  updatePublishTargetPlatform,
  updateSearchText,
  updateWorksSocialContentType,
  updateWorksSocialPlatform,
  updateWorksSortBy,
  updateWorksSortDirection,
  updateWorksViewMode,
  updateWorksCategory,
  worksCategoryTabs,
  worksLibraryEmptyDescription,
  worksLibraryEntries,
} = useDraftsPageRuntime({
  openCreationLauncher,
  refreshShellSession,
  notify: message,
});
</script>

<template>
  <DraftsPageView
    :active-folder="activeFolder"
    :active-folder-path="activeFolderPath"
    :delete-busy="deleteBusy"
    :delete-confirm-description="deleteConfirmDescription"
    :delete-confirm-meta="deleteConfirmMeta"
    :delete-confirm-title="deleteConfirmTitle"
    :format-work-time="formatWorkTime"
    :state="state"
    :works-category-tabs="worksCategoryTabs"
    :works-library-empty-description="worksLibraryEmptyDescription"
    :works-library-entries="worksLibraryEntries"
    @close-folder="closeFolder"
    @close-folder-composer="closeFolderComposer"
    @close-delete-confirm="closeDeleteConfirm"
    @close-publish-target-picker="closePublishTargetPicker"
    @confirm-folder-composer="confirmFolderComposer"
    @confirm-delete="confirmDelete"
    @confirm-publish-target="confirmPublishTarget"
    @create-folder="createFolder"
    @create-work="createWork"
    @delete-folder="deleteFolder"
    @folder-drag-enter="handleFolderDragEnter"
    @folder-drag-end="handleFolderDragEnd"
    @folder-drag-leave="handleFolderDragLeave"
    @folder-drag-over="handleFolderDragOver"
    @folder-drag-start="handleFolderDragStart"
    @folder-drop="handleFolderDrop"
    @open-folder="openFolder"
    @open-draft="openDraft"
    @open-publish-account-settings="openPublishAccountSettings"
    @publish-work="publishWork"
    @review-legacy-work="reviewLegacyWork"
    @rename-folder="renameFolder"
    @move-work-to-folder="moveWorkToFolder"
    @remove-draft="removeDraft"
    @toggle-favorite-work="toggleFavoriteWork"
    @toggle-folder-pinned="toggleFolderPinned"
    @update-folder-composer-name="updateFolderComposerName"
    @update-publish-target-account="updatePublishTargetAccount"
    @update-publish-target-creation-type="updatePublishTargetCreationType"
    @update-publish-target-platform="updatePublishTargetPlatform"
    @update-search="updateSearchText"
    @update-works-social-content-type="updateWorksSocialContentType"
    @update-works-social-platform="updateWorksSocialPlatform"
    @update-sort-by="updateWorksSortBy"
    @update-sort-direction="updateWorksSortDirection"
    @update-view-mode="updateWorksViewMode"
    @update-works-category="updateWorksCategory"
    @work-drag-enter="handleWorkDragEnter"
    @work-drag-end="handleWorkDragEnd"
    @work-drag-leave="handleWorkDragLeave"
    @work-drag-over="handleWorkDragOver"
    @work-drag-start="handleWorkDragStart"
    @work-drop="handleWorkDrop"
  />
</template>
