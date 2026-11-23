package com.pip.studio.module.ai.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.config.security.CredentialCipher;
import com.pip.studio.module.admin.service.SystemSettingService;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class CreationSystemSettingsTest {
    private final SystemSettingService store = mock(SystemSettingService.class);
    private final CreationSystemSettings settings = new CreationSystemSettings(store, mock(CredentialCipher.class), new ObjectMapper());

    @Test void shippedCatalogCanBeSavedByTheAdminWithoutChangingEntries() {
        when(store.getValueJson("ai.provider.catalog")).thenReturn("");
        var catalog = settings.providers();
        assertThat(catalog.size()).isPositive();
        settings.saveProviders(catalog);
        var saved = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(store).saveValueJson(eq("ai.provider.catalog"), saved.capture());
        when(store.getValueJson("ai.provider.catalog")).thenReturn(saved.getValue());
        assertThat(settings.providers()).isEqualTo(catalog);
    }

    @Test void acceptsUploadedLogoButRejectsExternalOrUnrelatedPaths() {
        when(store.getValueJson("ai.provider.catalog")).thenReturn("");
        var catalog = settings.providers();
        var provider = (com.fasterxml.jackson.databind.node.ObjectNode) catalog.get(0);
        provider.put("icon", "/assets/pipfile/123/material-asset-upload/2026/11/19/test-logo.webp");
        settings.saveProviders(catalog);
        for (String icon : java.util.List.of("//other.example/logo.png", "/api/private.png", "https://example.org/logo.png")) {
            provider.put("icon", icon);
            assertThatThrownBy(() -> settings.saveProviders(catalog)).isInstanceOf(BusinessException.class);
        }
    }

    @Test void missingDetectorKeyFailsBeforeOutboundRequest() {
        when(store.getValueJson("ai.detector.zhuque")).thenReturn("");
        assertThat(settings.detectorConfigured()).isFalse();
        assertThatThrownBy(settings::detectorCredential).isInstanceOf(BusinessException.class);
    }

    @Test void hiddenFieldsRequireUsableDefaultsAndCredentialsCannotBeHidden() {
        when(store.getValueJson("ai.provider.catalog")).thenReturn("");
        var catalog = settings.providers();
        var custom = (com.fasterxml.jackson.databind.node.ObjectNode) catalog.get(0);
        custom.putArray("fields").add("apiKey");
        assertThatThrownBy(() -> settings.saveProviders(catalog)).isInstanceOf(BusinessException.class);
        custom.put("baseUrl", "https://example.org/v1").put("model", "example");
        settings.saveProviders(catalog);
        custom.putArray("fields").add("model");
        assertThatThrownBy(() -> settings.saveProviders(catalog)).isInstanceOf(BusinessException.class);
    }

    @Test void mediaDefaultsRoundTripIndependentlyAndCanBeCleared() {
        var values = new java.util.HashMap<String, String>();
        when(store.getValueJson(anyString())).thenAnswer(i -> values.getOrDefault(i.getArgument(0), ""));
        doAnswer(i -> values.put(i.getArgument(0), i.getArgument(1))).when(store).saveValueJson(anyString(), anyString());
        var video = new CreationSystemSettings.MediaDefault("video-main", "film");
        var audio = new CreationSystemSettings.MediaDefault("audio-main", "voice");
        var empty = new CreationSystemSettings.MediaDefault("", "");
        settings.saveMediaDefault("video", video);
        settings.saveMediaDefault("audio", audio);
        assertThat(settings.mediaDefault("video")).isEqualTo(video);
        settings.saveMediaDefault("video", empty);
        assertThat(settings.mediaDefault("video")).isEqualTo(empty);
        assertThat(settings.mediaDefault("audio")).isEqualTo(audio);
        assertThatThrownBy(() -> settings.saveMediaDefault("image", audio)).isInstanceOf(BusinessException.class);
    }
}
