package com.pip.studio.module.account.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.exception.BusinessException;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PlatformMediaPolicySchemaServiceTest {
    private final PlatformMediaPolicySchemaService service =
            new PlatformMediaPolicySchemaService(new ObjectMapper());

    @Test
    void normalizesSupportedMediaPolicy() {
        assertThat(service.normalizeAcquisitionMode(" platformUpload ")).isEqualTo("platformUpload");
        assertThat(service.normalizeProcessingPolicy("""
                {"allowedOperations":["resizeDown","losslessCompress"],
                 "confirmationRequired":["resizeDown"],"preserveOriginal":true}
                """)).contains("allowedOperations");
        assertThat(service.normalizeRightsPolicy(
                "{\"requiresEvidence\":true,\"copyrightNotice\":\"用户确认\"}"))
                .contains("requiresEvidence");
    }

    @Test
    void rejectsUnboundedMediaPolicyInstructions() {
        assertThatThrownBy(() -> service.normalizeAcquisitionMode("httpTemplate"))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.normalizeProcessingPolicy(
                "{\"allowedOperations\":[\"executeScript\"]}"))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.normalizeProcessingPolicy(
                "{\"allowedOperations\":[\"resizeDown\"],\"confirmationRequired\":[\"crop\"]}"))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.normalizeRightsPolicy(
                "{\"allowExternalFetch\":\"yes\"}"))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void onlyMarksImplementedImageUploadPolicyAsRuntimeSupported() {
        assertThat(service.supportedByCurrentRuntime("platformUpload", "{}", "{}")).isTrue();
        assertThat(service.supportedByCurrentRuntime("platformPull", "{}", "{}")).isFalse();
        assertThat(service.supportedByCurrentRuntime("platformUpload",
                "{\"allowedOperations\":[\"resizeDown\"]}", "{}")).isFalse();
        assertThat(service.supportedByCurrentRuntime("platformUpload", "{}",
                "{\"requiresUserConfirmation\":true}")).isFalse();
    }
}
