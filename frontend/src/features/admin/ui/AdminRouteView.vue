<script setup lang="ts">
import { inject, watch } from "vue";
import { useRoute } from "vue-router";
import { appMessage as message } from "@/shared/lib/notification";

import AdminPageView from "./AdminPageView.vue";
import {
  useAdminPageRuntime,
  type AdminHotspotIndustryCorrectionField,
  type AdminHotspotParserPolicyField,
  type AdminInspirationNewsConfigDraftField,
  type AdminInspirationNewsPlatformFilterField,
} from "../model/runtime/useAdminPageRuntime";

const refreshShellSession = inject("refreshShellSession", async () => {});
const route = useRoute();

const {
  closeInspirationNewsConfigDraft,
  closeHotspotFailureReplay,
  closeHotspotParserPolicy,
  correctHotspotItemIndustries,
  hotspotIndustryCorrectionForm,
  hotspotParserPolicyForm,
  inspirationNewsPlatformFilters,
  inspirationNewsConfigDraftForm,
  hotspotChannelHealthColor,
  hotspotChannelHealthLabel,
  hotspotChannelStatusColor,
  hotspotChannelStatusLabel,
  loadInspirationNewsPlatformDetail,
  loadInspirationNewsPlatformItems,
  loadInspirationNewsPlatforms,
  loadInspirationNewsPlatformRuns,
  loadInspirationNewsConfig,
  openInspirationNewsConfigDraft,
  openHotspotParserPolicy,
  previewInspirationNewsConfigImpact,
  publishInspirationNewsConfigProfile,
  recoverHotspotChannel,
  replayHotspotFailure,
  rollbackInspirationNewsConfigProfile,
  rollbackHotspotParserPolicy,
  saveInspirationNewsConfigDraft,
  saveHotspotParserPolicy,
  state,
  updateHotspotIndustryCorrectionField,
  updateHotspotParserPolicyField,
  updateInspirationNewsConfigDraftField,
  updateInspirationNewsPlatformFilter,
} = useAdminPageRuntime({
  refreshShellSession,
  notify: message,
});

watch(
  () => route.params["platformKey"],
  (platformKey) => {
    const key = Array.isArray(platformKey) ? platformKey[0] : platformKey;
    if (route.name === "AdminInspirationNewsPlatformDetail" && key) {
      void loadInspirationNewsPlatformDetail(String(key));
    }
  },
  { immediate: true },
);

watch(
  () => route.query["tab"],
  (tab) => {
    if (route.name === "AdminInspirationNews" && String(tab || "") === "config") {
      void loadInspirationNewsConfig();
    }
  },
  { immediate: true },
);

function updateInspirationPlatformFilter(field: AdminInspirationNewsPlatformFilterField, value: unknown) {
  void updateInspirationNewsPlatformFilter(field, value);
}

function updateConfigDraftField(field: AdminInspirationNewsConfigDraftField, value: unknown) {
  updateInspirationNewsConfigDraftField(field, value);
}

function updateIndustryCorrectionField(field: AdminHotspotIndustryCorrectionField, value: unknown) {
  updateHotspotIndustryCorrectionField(field, value);
}

function updateParserPolicyField(field: AdminHotspotParserPolicyField, value: unknown) {
  updateHotspotParserPolicyField(field, value);
}

</script>

<template>
  <AdminPageView
    :hotspot-industry-correction-form="hotspotIndustryCorrectionForm"
    :hotspot-parser-policy-form="hotspotParserPolicyForm"
    :inspiration-news-platform-filters="inspirationNewsPlatformFilters"
    :inspiration-news-config-draft-form="inspirationNewsConfigDraftForm"
    :hotspot-channel-health-color="hotspotChannelHealthColor"
    :hotspot-channel-health-label="hotspotChannelHealthLabel"
    :hotspot-channel-status-color="hotspotChannelStatusColor"
    :hotspot-channel-status-label="hotspotChannelStatusLabel"
    :state="state"
    @close-inspiration-news-config-draft="closeInspirationNewsConfigDraft"
    @close-hotspot-failure-replay="closeHotspotFailureReplay"
    @close-hotspot-parser-policy="closeHotspotParserPolicy"
    @correct-hotspot-item-industries="correctHotspotItemIndustries"
    @load-inspiration-news-platform-detail="loadInspirationNewsPlatformDetail"
    @reload-inspiration-news-platform-items="loadInspirationNewsPlatformItems"
    @reload-inspiration-news-platform-runs="loadInspirationNewsPlatformRuns"
    @reload-inspiration-news-settings="loadInspirationNewsConfig"
    @reload-inspiration-news-platforms="loadInspirationNewsPlatforms"
    @open-inspiration-news-config-draft="openInspirationNewsConfigDraft"
    @open-hotspot-parser-policy="openHotspotParserPolicy"
    @preview-inspiration-news-config-impact="previewInspirationNewsConfigImpact"
    @publish-inspiration-news-config-profile="publishInspirationNewsConfigProfile"
    @recover-hotspot-channel="recoverHotspotChannel"
    @replay-hotspot-failure="replayHotspotFailure"
    @save-inspiration-news-config-draft="saveInspirationNewsConfigDraft"
    @rollback-inspiration-news-config-profile="rollbackInspirationNewsConfigProfile"
    @rollback-hotspot-parser-policy="rollbackHotspotParserPolicy"
    @save-hotspot-parser-policy="saveHotspotParserPolicy"
    @update-hotspot-industry-correction-field="updateIndustryCorrectionField"
    @update-hotspot-parser-policy-field="updateParserPolicyField"
    @update-inspiration-news-platform-filter="updateInspirationPlatformFilter"
    @update-inspiration-news-config-draft-field="updateConfigDraftField"
  />
</template>
