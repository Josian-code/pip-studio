package com.pip.studio.module.publish.service;

import cn.hutool.crypto.digest.DigestUtil;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.account.model.dto.PlatformProtocolBindingSnapshotDTO;
import com.pip.studio.module.account.service.AccountConnectionStateQueryService;
import com.pip.studio.module.account.service.PlatformConfigDependencyQueryService;
import com.pip.studio.module.account.service.PlatformConfigPackageCodec;
import com.pip.studio.module.account.service.PlatformEvidenceService;
import com.pip.studio.module.account.service.PlatformProtocolBindingService;
import com.pip.studio.module.account.service.PlatformRuleValidationService;
import com.pip.studio.module.external.publish.config.PlatformProtocolEndpointRegistry;
import com.pip.studio.module.publish.entity.TbPublishPackageVersion;
import com.pip.studio.module.publish.model.dto.PublishDeliveryRequestDTO;
import com.pip.studio.module.publish.model.dto.PublishProtocolExecutionSnapshotDTO;
import com.pip.studio.module.publish.service.adapter.PublishAdapterRegistry;
import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

/** 原快照和执行请求的组件资产；使用真实规范 codec，不声称 Owner/HTTP 全链已运行。 */
class PublishProtocolExecutionServiceTest {
    private final ObjectMapper mapper = new ObjectMapper();
    private final PlatformProtocolEndpointRegistry endpoints = mock(PlatformProtocolEndpointRegistry.class);
    private ValidatorFactory validator;
    private PlatformConfigPackageCodec codec;
    private PublishProtocolExecutionService service;

    @BeforeEach
    void setup() {
        validator = Validation.buildDefaultValidatorFactory();
        var rules = new PlatformRuleValidationService();
        codec = new PlatformConfigPackageCodec(validator.getValidator(), rules, mock(PlatformEvidenceService.class));
        var bindings = new PlatformProtocolBindingService(rules, mock(PlatformConfigDependencyQueryService.class), codec, endpoints);
        service = new PublishProtocolExecutionService(mock(AccountConnectionStateQueryService.class), bindings,
                codec, mapper, mock(PublishAdapterRegistry.class), endpoints);
    }

    @AfterEach
    void close() { validator.close(); }

    @Test
    void originalPreviewChecksStructureWithoutConsultingCurrentEndpoints() throws Exception {
        var version = version();
        var frozen = snapshot(1L, 1);
        save(version, frozen);
        assertThat(service.read(version)).isEqualTo(frozen);
        verifyNoInteractions(endpoints);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "true", "[]", "null", "1", "\"second\""})
    void executionSnapshotRejectsEveryTrailingJsonValue(String trailing) throws Exception {
        var version = version();
        save(version, snapshot(1L, 1));
        version.setProtocolBindingSnapshotJson(version.getProtocolBindingSnapshotJson() + " " + trailing);
        assertChanged(() -> service.read(version));
        verifyNoInteractions(endpoints);
    }

    @Test
    void strictSnapshotReaderPreservesWhitespaceAndDoesNotChangeSharedMapperOrHistory() throws Exception {
        var version = version();
        var frozen = snapshot(1L, 1);
        save(version, frozen);
        String originalHash = version.getExecutionContractHash();
        version.setProtocolBindingSnapshotJson(" \n" + version.getProtocolBindingSnapshotJson() + "\t\n");
        assertThat(service.read(version)).isEqualTo(frozen);
        assertThat(version.getExecutionContractHash()).isEqualTo(originalHash);
        assertThat(mapper.isEnabled(com.fasterxml.jackson.databind.DeserializationFeature.FAIL_ON_TRAILING_TOKENS)).isFalse();
        verifyNoInteractions(endpoints);
    }

    @Test
    void strictSnapshotReaderRejectsUnknownFieldsNullAndOversizedInput() throws Exception {
        var frozen = snapshot(1L, 1);
        for (String invalid : List.of("null", " ".repeat(200_001),
                mapper.writeValueAsString(frozen).replaceFirst("\\{", "{\"unexpected\":true,"))) {
            var version = version();
            save(version, frozen);
            version.setProtocolBindingSnapshotJson(invalid);
            assertChanged(() -> service.read(version));
        }
        verifyNoInteractions(endpoints);
    }

    @Test
    void executionDigestIncludesPackageIdentityButUnchangedDetectionDoesNotUseNewPackageId() throws Exception {
        var version = version();
        var frozen = snapshot(1L, 1);
        save(version, frozen);
        assertThat(service.sameExecution(version, frozen)).isTrue();
        var next = version();
        next.setId(200L);
        assertThat(service.hash(next, frozen)).isNotEqualTo(version.getExecutionContractHash());
        assertThat(service.sameExecution(version, snapshot(2L, 1))).isFalse();
        assertThat(service.sameExecution(version, snapshot(1L, 2))).isFalse();
    }

    @Test
    void oneMissingColumnUnknownSchemaAndWrongOriginalPackageAreRejected() throws Exception {
        var version = version();
        var frozen = snapshot(1L, 1);
        save(version, frozen);
        for (Consumer<TbPublishPackageVersion> change : List.<Consumer<TbPublishPackageVersion>>of(
                value -> value.setExecutionContractHash(null),
                value -> value.setProtocolBindingSnapshotJson(null),
                value -> value.setId(999L),
                value -> value.setPlatformAccountId(999L),
                value -> value.setProtocolBindingSnapshotJson(value.getProtocolBindingSnapshotJson().replaceFirst(
                        "\"schemaVersion\":1", "\"schemaVersion\":99")))) {
            var corrupt = version();
            save(corrupt, frozen);
            change.accept(corrupt);
            assertChanged(() -> service.read(corrupt));
        }
    }

    @Test
    void structurallyInvalidBindingCannotBeMadeValidByRehashingThePackage() throws Exception {
        var version = version();
        var frozen = snapshot(1L, 1);
        var binding = frozen.bindingSnapshot();
        var invalid = new PlatformProtocolBindingSnapshotDTO(99, binding.platformKey(), binding.connectionStrategyKey(),
                binding.protocolKey(), binding.protocolContractVersion(), binding.endpointProfileKey(),
                binding.bindingHash(), binding.endpointProfileHash(), binding.sourceSceneKey(), binding.sourceRuleBundleId(),
                binding.sourceRuleHash());
        save(version, new PublishProtocolExecutionSnapshotDTO(1, invalid, 1, 1, 1L, "fixture_adapter", 1));
        assertChanged(() -> service.read(version));
    }

    @Test
    void originalRequestMustMatchAuthoritativePackageAndSnapshotOnEveryCall() throws Exception {
        var version = version();
        var frozen = snapshot(1L, 1);
        save(version, frozen);
        var request = request(version, frozen, version.getExecutionContractHash());
        service.requireRequest(version, request);
        assertChanged(() -> service.requireRequest(version, request(version, frozen, "a".repeat(64))));
        assertChanged(() -> service.requireRequest(version, request(version, snapshot(2L, 1), version.getExecutionContractHash())));
        version.setWorkspaceId(999L);
        assertChanged(() -> service.requireRequest(version, request));
    }

    @Test
    void fixedHistoryKeepsTwoMissingFieldsAndDoesNotGainInventedExecutionContract() {
        var version = version();
        assertThat(service.read(version)).isNull();
        assertThat(service.hash(version, null)).isNull();
        service.requireRequest(version, request(version, null, null));
        verifyNoInteractions(endpoints);
    }

    private void assertChanged(Runnable action) {
        assertThatThrownBy(action::run).isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.PUBLISH_EXECUTION_CONTRACT_CHANGED.getCode());
    }

    private void save(TbPublishPackageVersion version, PublishProtocolExecutionSnapshotDTO snapshot) throws Exception {
        version.setProtocolBindingSnapshotJson(mapper.writeValueAsString(snapshot));
        version.setExecutionContractHash(service.hash(version, snapshot));
    }

    private PublishProtocolExecutionSnapshotDTO snapshot(Long credential, int adapterVersion) {
        String hash = codec.hash(new BindingIdentity("fixture_platform", "fixture_secret", "fixture_protocol", 1, "fixture_endpoint"));
        var binding = new PlatformProtocolBindingSnapshotDTO(1, "fixture_platform", "fixture_secret", "fixture_protocol",
                1, "fixture_endpoint", hash, "b".repeat(64), "fixture_platform.article", 6L, "c".repeat(64));
        return new PublishProtocolExecutionSnapshotDTO(1, binding, 1, 1, credential, "fixture_adapter", adapterVersion);
    }

    private TbPublishPackageVersion version() {
        var version = new TbPublishPackageVersion();
        version.setId(100L);
        version.setWorkspaceId(1L);
        version.setDeleted(0);
        version.setContentBodyId(3L);
        version.setPlanTargetId(4L);
        version.setPlatformAccountId(5L);
        version.setPlatformKey("fixture_platform");
        version.setSceneKey("fixture_platform.article");
        version.setSceneVersion(1L);
        version.setRuleBundleId(6L);
        version.setRuleHash("c".repeat(64));
        version.setAdapterKey("fixture_adapter");
        version.setPayloadJson("{}");
        version.setMediaManifestJson("{}");
        version.setPayloadHash(DigestUtil.sha256Hex("{}\n{}"));
        return version;
    }

    private PublishDeliveryRequestDTO request(TbPublishPackageVersion version, PublishProtocolExecutionSnapshotDTO snapshot, String hash) {
        return new PublishDeliveryRequestDTO(version.getWorkspaceId(), 2L, 7L, version.getPlanTargetId(), version.getId(),
                version.getPlatformAccountId(), 1, version.getPlatformKey(), version.getSceneKey(), version.getSceneVersion(),
                version.getRuleBundleId(), version.getRuleHash(), "article", "richArticle", version.getAdapterKey(),
                "saveDraft", null, version.getPayloadJson(), version.getMediaManifestJson(), "original-key", snapshot, hash);
    }

    private record BindingIdentity(String platformKey, String connectionStrategyKey, String protocolKey,
            int protocolContractVersion, String endpointProfileKey) {}
}
