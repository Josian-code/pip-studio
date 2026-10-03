package com.pip.studio.module.publish.service.fixture;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.ContentMediaRoleEnum;
import com.pip.studio.common.enums.CreationContentTypeEnum;
import com.pip.studio.common.enums.PlatformDeliveryActionEnum;
import com.pip.studio.common.enums.PlatformDeliveryModeEnum;
import com.pip.studio.common.enums.PlatformProtocolIdentityModeEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.account.model.dto.PlatformSceneRefDTO;
import com.pip.studio.module.account.service.AccountProtocolCredentialService;
import com.pip.studio.module.content.model.dto.ContentDocumentDTO;
import com.pip.studio.module.content.service.ContentDocumentService;
import com.pip.studio.module.external.account.client.AccountConnectionClient;
import com.pip.studio.module.external.account.model.dto.AccountConnectionVerificationDTO;
import com.pip.studio.module.external.account.model.dto.ConnectionCredentialRequest;
import com.pip.studio.module.external.publish.config.PlatformProtocolEndpointRegistry;
import com.pip.studio.module.external.publish.testreview.client.TestReviewProtocolClient;
import com.pip.studio.module.material.model.dto.ImmutableImageRefDTO;
import com.pip.studio.module.material.service.ImmutableImageService;
import com.pip.studio.module.publish.model.dto.PublishAdapterDescriptorDTO;
import com.pip.studio.module.publish.service.PublishMediaManifestValidationService;
import com.pip.studio.module.publish.service.PublishProtocolExecutionService;
import com.pip.studio.module.publish.service.adapter.PublishAdapterDefinition;
import com.pip.studio.module.publish.service.adapter.PublishDeliveryExecutor;
import com.pip.studio.module.publish.service.adapter.PublishPackageProjector;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

import java.util.List;
import java.util.Map;
import java.util.Set;

/** 仅测试类路径的异构图片投稿协议；阶段、受理和审核事实分别表达。 */
@Configuration(proxyBeanMethods = false)
@Profile("test & !prod")
public class TestReviewProtocolConfiguration {
    private static final String PLATFORM = "test_review";
    private static final String ADAPTER = "test_review_adapter";
    private static final String STRATEGY = "test_review_secret";
    private static final String SUBTYPE = "imageGallery";
    private static final String STYLE = "test_review";
    private static final String MIME = "image/png";

    @Bean
    TestReviewProtocolClient testReviewProtocolClient(ObjectMapper mapper, PlatformProtocolEndpointRegistry endpoints) {
        return new TestReviewProtocolClient(mapper, endpoints);
    }

    @Bean
    AccountConnectionClient testReviewConnectionClient(TestReviewProtocolClient protocol) {
        return new AccountConnectionClient() {
            @Override public String strategyKey() { return STRATEGY; }
            @Override public Set<String> platformKeys() { return Set.of(); }
            @Override public PlatformProtocolIdentityModeEnum identityMode() { return PlatformProtocolIdentityModeEnum.CONFIGURED; }
            @Override public String protocolKey() { return TestReviewProtocolClient.PROTOCOL_KEY; }
            @Override public int minProtocolContractVersion() { return TestReviewProtocolClient.CONTRACT_VERSION; }
            @Override public int maxProtocolContractVersion() { return TestReviewProtocolClient.CONTRACT_VERSION; }
            @Override public String credentialType() { return STRATEGY; }
            @Override public boolean supportsManualSecret() { return true; }
            @Override public boolean verifiedAccountIdentityIsApplicationIdentity() { return true; }

            @Override
            public AccountConnectionVerificationDTO verify(ConnectionCredentialRequest request) {
                return protocol.verify(request);
            }
        };
    }

    @Bean
    PublishAdapterDefinition testReviewAdapterDefinition() {
        return () -> new PublishAdapterDescriptorDTO(ADAPTER, 1, List.of(
                new PublishAdapterDescriptorDTO.CombinationDTO(Set.of(), CreationContentTypeEnum.IMAGE,
                        SUBTYPE, PlatformDeliveryModeEnum.SERVER_API, PlatformDeliveryActionEnum.SUBMIT,
                        Set.of(STRATEGY), Map.of("title", "string", "content", "string", "category", "string"),
                        Map.of("images", Set.of(MIME)), Map.of(STYLE, Set.of(1)), true, true,
                        PlatformProtocolIdentityModeEnum.CONFIGURED, TestReviewProtocolClient.PROTOCOL_KEY,
                        TestReviewProtocolClient.CONTRACT_VERSION, TestReviewProtocolClient.CONTRACT_VERSION)),
                true, true, false);
    }

    @Bean
    PublishPackageProjector testReviewProjector(ObjectMapper mapper) {
        return new PublishPackageProjector() {
            @Override public String adapterKey() { return ADAPTER; }
            @Override public boolean supports(PlatformSceneRefDTO scene) { return sceneSupported(scene); }
            @Override public Set<String> editableFields() { return Set.of("category"); }

            @Override
            public Projection project(ContentDocumentDTO document, JsonNode requestedFields,
                    Map<Long, ImmutableImageRefDTO> verified) {
                if (document == null || document.schemaVersion() != ContentDocumentService.IMAGE_SCHEMA_VERSION
                        || document.contentType() != CreationContentTypeEnum.IMAGE
                        || !SUBTYPE.equals(document.presentationSubtype())
                        || document.title().isBlank() || document.media().isEmpty()
                        || requestedFields == null || !requestedFields.isObject()
                        || requestedFields.size() > 1
                        || requestedFields.has("category") && !requestedFields.path("category").isTextual()) {
                    throw new BusinessException(Code.PUBLISH_PLAN_INVALID);
                }
                var fields = mapper.createObjectNode().put("title", document.title())
                        .put("content", document.summary());
                if (requestedFields.has("category")) {
                    fields.put("category", requestedFields.path("category").textValue());
                }
                var manifest = mapper.createObjectNode()
                        .put("schemaVersion", PublishMediaManifestValidationService.ASSET_MANIFEST_VERSION);
                var images = manifest.putArray("images");
                for (var media : document.media()) {
                    if (media.role() != ContentMediaRoleEnum.GALLERY) {
                        throw new BusinessException(Code.PUBLISH_PLAN_INVALID);
                    }
                    var image = verified.get(media.assetId());
                    if (image == null || !MIME.equals(image.contentType())
                            || !media.image().equals(new ContentDocumentDTO.ImageEvidence(
                                image.schemaVersion(), image.contentType(), image.sizeBytes(), image.width(),
                                image.height(), image.checksum()))) {
                        throw new BusinessException(Code.PUBLISH_PLAN_INVALID);
                    }
                    images.add(mapper.createObjectNode().put("assetId", image.assetId())
                            .put("checksum", image.checksum()).put("contentType", image.contentType())
                            .put("sizeBytes", image.sizeBytes()).put("width", image.width())
                            .put("height", image.height()));
                }
                return new Projection(fields, manifest);
            }
        };
    }

    @Bean
    PublishDeliveryExecutor testReviewExecutor(ObjectMapper mapper, AccountProtocolCredentialService credentials,
            PublishProtocolExecutionService execution, ImmutableImageService images, TestReviewProtocolClient protocol) {
        return new TestReviewDeliveryExecutor(mapper, credentials, execution, images, protocol);
    }

    static boolean sceneSupported(PlatformSceneRefDTO scene) {
        return scene != null && PLATFORM.equals(scene.platformKey())
                && CreationContentTypeEnum.IMAGE.getValue().equals(scene.contentType())
                && SUBTYPE.equals(scene.presentationSubtype())
                && PlatformDeliveryModeEnum.SERVER_API.getValue().equals(scene.deliveryMode())
                && PlatformDeliveryActionEnum.SUBMIT.getValue().equals(scene.deliveryAction())
                && PlatformDeliveryActionEnum.SUBMIT.getSuccessMeaning().equals(scene.successMeaning());
    }
}
