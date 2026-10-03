package com.pip.studio.module.ai.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.enums.CreationModelRoleEnum;
import com.pip.studio.common.enums.ModelCallObservationStatusEnum;
import com.pip.studio.common.enums.ModelConnectionProtocolEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.ai.model.dto.ImageModelPriceSpecDTO;
import com.pip.studio.module.ai.model.dto.ManagedImageStepInputDTO;
import com.pip.studio.module.ai.model.dto.ManagedModelPolicySnapshotDTO;
import com.pip.studio.module.ai.model.dto.ManagedModelSpecDTO;
import com.pip.studio.module.billing.model.dto.QuotaImageReceiptDTO;
import com.pip.studio.module.external.ai.client.ManagedModelEndpointClient;
import com.pip.studio.module.external.ai.model.dto.ManagedImageCallEvidenceDTO;
import com.pip.studio.module.external.ai.model.dto.ManagedModelEndpointRefDTO;
import com.pip.studio.module.material.model.dto.MaterialFrozenImageRefDTO;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import jakarta.validation.Validation;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** 冻结身份和价格版本的离线契约样本，不调用模型或业务数据库。 */
class ManagedImageReferenceContractTest {
    private static final String POLICY_HASH = "a".repeat(64);
    private static final String LEGACY_INPUT_JSON = """
            {"schemaVersion":1,"policyId":7,"configurationHash":"%s","prompt":"hello","size":"1024x1024"}
            """.formatted(POLICY_HASH).strip();
    private static final String LEGACY_INPUT_HASH = "db365ce885b40a3fca2155b774cacb10c7e0019b122974f328894e4c4fc408c8";
    private final ObjectMapper json = new ObjectMapper();

    @Test
    void oldFrozenImageInputKeepsItsJsonAndQuoteIdentity() throws Exception {
        var input = json.readValue(LEGACY_INPUT_JSON, ManagedImageStepInputDTO.class);
        try (var validation = Validation.buildDefaultValidatorFactory()) {
            var quote = new ManagedImageStepQuoteService(null, null, null, json, validation.getValidator());
            assertThat(input.referenceImage()).isNull();
            assertThat(json.writeValueAsString(input)).isEqualTo(LEGACY_INPUT_JSON);
            assertThat(quote.frozenInputHash(input)).isEqualTo(LEGACY_INPUT_HASH);
        }
    }

    @Test
    void referenceImageChangesStepContractAndImmutableImageIdentity() {
        var original = new MaterialFrozenImageRefDTO(0, "pipfile/1/creation-source/reference.png",
                "b".repeat(64), "image/png", 100, 1024, 1024);
        var changed = new MaterialFrozenImageRefDTO(0, original.storageKey(),
                "c".repeat(64), "image/png", 100, 1024, 1024);
        try (var validation = Validation.buildDefaultValidatorFactory()) {
            var quote = new ManagedImageStepQuoteService(null, null, null, json, validation.getValidator());
            var first = new ManagedImageStepInputDTO(2, 7L, POLICY_HASH, "hello", "1024x1024", original);
            var second = new ManagedImageStepInputDTO(2, 7L, POLICY_HASH, "hello", "1024x1024", changed);
            assertThat(quote.frozenInputHash(first)).isNotEqualTo(LEGACY_INPUT_HASH);
            assertThat(quote.frozenInputHash(first)).isNotEqualTo(quote.frozenInputHash(second));
        }
    }

    @Test
    void legacyPriceJsonStaysUnchangedAndReferenceNeedsExplicitVersionTwoPrice() throws Exception {
        var oldPrice = json.readValue("{\"schemaVersion\":1,\"quotaUnitsPerImage\":\"2.0000\"}",
                ImageModelPriceSpecDTO.class);
        assertThat(json.writeValueAsString(oldPrice))
                .isEqualTo("{\"schemaVersion\":1,\"quotaUnitsPerImage\":\"2.0000\"}");
        assertThat(oldPrice.referenceQuotaUnitsPerImage()).isNull();
        assertThatThrownBy(() -> new ImageModelPriceSpecDTO(1, BigDecimal.ONE, BigDecimal.ONE))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ImageModelPriceSpecDTO(2, BigDecimal.ONE, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(new ImageModelPriceSpecDTO(2, BigDecimal.ONE, BigDecimal.TEN).referenceQuotaUnitsPerImage())
                .isEqualByComparingTo("10.0000");
    }

    @Test
    void referenceQuoteRejectsLegacyPriceAndUsesExplicitReferenceQuota() {
        var policyService = mock(ManagedModelPolicyService.class);
        var endpoint = mock(ManagedModelEndpointClient.class);
        var workspace = mock(WorkspaceService.class);
        var input = new ManagedImageStepInputDTO(2, 7L, POLICY_HASH, "hello", "1024x1024",
                new MaterialFrozenImageRefDTO(0, "pipfile/100/creation-source/reference.png",
                        "b".repeat(64), "image/png", 100, 1024, 1024));
        var context = WorkspaceRequestContext.builder().workspaceId(100L).operatorUserId(9L).build();
        var legacy = policy(new ImageModelPriceSpecDTO(1, BigDecimal.valueOf(2), null));
        var priced = policy(new ImageModelPriceSpecDTO(2, BigDecimal.valueOf(2), BigDecimal.valueOf(5)));
        when(policyService.detail(7L)).thenReturn(legacy, priced);
        when(endpoint.describe("fixed")).thenReturn(new ManagedModelEndpointRefDTO(
                "fixed", ModelConnectionProtocolEnum.IMAGE_OPENAI, "c".repeat(64), true));
        try (var validation = Validation.buildDefaultValidatorFactory()) {
            var quote = new ManagedImageStepQuoteService(policyService, endpoint, workspace, json,
                    validation.getValidator());
            assertThatThrownBy(() -> quote.quote(context, input)).isInstanceOf(BusinessException.class);
            assertThat(quote.quote(context, input).maximumQuotaUnits()).isEqualByComparingTo("5.0000");
        }
    }

    @Test
    void oldImageReceiptDoesNotGainANullSettlementField() throws Exception {
        var receipt = new QuotaImageReceiptDTO(7L, POLICY_HASH, "b".repeat(64),
                new ManagedImageCallEvidenceDTO(ModelCallObservationStatusEnum.RETURNED,
                        "c".repeat(64), "d".repeat(64), 100, true),
                21L, "d".repeat(64), null);
        var encoded = json.writeValueAsString(receipt);
        assertThat(encoded).doesNotContain("referenceQuotaUnits");
        assertThat(json.readValue(encoded, QuotaImageReceiptDTO.class)).isEqualTo(receipt);
    }

    private ManagedModelPolicySnapshotDTO policy(ImageModelPriceSpecDTO price) {
        var spec = new ManagedModelSpecDTO(1, "fixed", "gpt-image-1", 1000,
                null, 60, List.of("1024x1024"), "未核实", null, price);
        return new ManagedModelPolicySnapshotDTO(7L, "policy", "image",
                CreationModelRoleEnum.IMAGE, ModelConnectionProtocolEnum.IMAGE_OPENAI,
                spec, "c".repeat(64), POLICY_HASH, true, true, 1L);
    }
}
