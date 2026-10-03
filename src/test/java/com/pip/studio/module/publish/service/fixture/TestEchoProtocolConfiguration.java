package com.pip.studio.module.publish.service.fixture;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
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
import com.pip.studio.module.external.publish.testecho.client.TestEchoProtocolClient;
import com.pip.studio.module.material.model.dto.ImmutableImageRefDTO;
import com.pip.studio.module.material.service.ImmutableImageService;
import com.pip.studio.module.publish.model.dto.PublishAdapterDescriptorDTO;
import com.pip.studio.module.publish.service.PublishArticleProjectionService;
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

/** 仅隔离测试 classpath 可见的 configured 协议；平台身份由配置包给出。 */
@Configuration(proxyBeanMethods = false)
@Profile("test & !prod & !echo_upgrade_v2")
public class TestEchoProtocolConfiguration {
    /** 适配器与连接策略是代码承诺，不是平台身份名单。 */
    private static final String ADAPTER = "test_echo_adapter";
    private static final String STRATEGY = "test_echo_secret";
    private static final String SUBTYPE = "richArticle";
    private static final String STYLE = "test_clean";
    private static final Set<String> IMAGE_MIMES = Set.of("image/jpeg", "image/png");

    @Bean
    TestEchoProtocolClient testEchoProtocolClient(ObjectMapper mapper, PlatformProtocolEndpointRegistry endpoints) {
        return new TestEchoProtocolClient(mapper, endpoints);
    }

    @Bean
    AccountConnectionClient testEchoConnectionClient(TestEchoProtocolClient protocol) {
        return new AccountConnectionClient() {
            @Override
            public String strategyKey() {
                return STRATEGY;
            }

            @Override
            public Set<String> platformKeys() {
                return Set.of();
            }

            @Override public PlatformProtocolIdentityModeEnum identityMode() { return PlatformProtocolIdentityModeEnum.CONFIGURED; }
            @Override public String protocolKey() { return TestEchoProtocolClient.PROTOCOL_KEY; }
            @Override public int minProtocolContractVersion() { return TestEchoProtocolClient.CONTRACT_VERSION; }
            @Override public int maxProtocolContractVersion() { return TestEchoProtocolClient.CONTRACT_VERSION; }

            @Override
            public String credentialType() {
                return "test_echo_secret";
            }

            @Override
            public boolean supportsManualSecret() {
                return true;
            }

            @Override
            public boolean verifiedAccountIdentityIsApplicationIdentity() {
                return true;
            }

            @Override
            public AccountConnectionVerificationDTO verify(ConnectionCredentialRequest request) throws InterruptedException {
                return protocol.verify(request);
            }
        };
    }

    @Bean
    PublishAdapterDefinition testEchoAdapterDefinition() {
        return adapterDefinitionForVersion(1);
    }

    /** 升级资产使用真实不可变代码声明，不给生产Registry添加可变版本开关。 */
    PublishAdapterDefinition adapterDefinitionForVersion(int version) {
        return () -> new PublishAdapterDescriptorDTO(ADAPTER, version, List.of(
                new PublishAdapterDescriptorDTO.CombinationDTO(Set.of(), CreationContentTypeEnum.ARTICLE,
                        SUBTYPE, PlatformDeliveryModeEnum.SERVER_API, PlatformDeliveryActionEnum.SAVE_DRAFT,
                        Set.of(STRATEGY),
                        Map.of("title", "string", "content", "string", "digest", "string", "author", "string"),
                        Map.of("cover", IMAGE_MIMES, "inlineImages", IMAGE_MIMES),
                        Map.of(STYLE, Set.of(1)), true, true, PlatformProtocolIdentityModeEnum.CONFIGURED,
                        TestEchoProtocolClient.PROTOCOL_KEY, TestEchoProtocolClient.CONTRACT_VERSION,
                        TestEchoProtocolClient.CONTRACT_VERSION)), false, true, false);
    }

    @Bean
    PublishPackageProjector testEchoProjector(PublishArticleProjectionService articleProjection,
            ObjectMapper mapper) {
        return new PublishPackageProjector() {
            @Override
            public String adapterKey() {
                return ADAPTER;
            }

            @Override
            public boolean supports(PlatformSceneRefDTO scene) {
                return sceneSupported(scene);
            }

            @Override
            public Set<String> editableFields() {
                return Set.of("digest", "author");
            }

            @Override
            public boolean supportsArticleHtmlPreview() {
                return true;
            }

            @Override
            public Projection project(ContentDocumentDTO document, JsonNode requestedFields,
                    Map<Long, ImmutableImageRefDTO> verified) {
                var article = articleProjection.project(document, requestedFields);
                ObjectNode manifest = mapper.createObjectNode();
                if (document.schemaVersion() == ContentDocumentService.MEDIA_SCHEMA_VERSION) {
                    manifest.put("schemaVersion", PublishMediaManifestValidationService.ASSET_MANIFEST_VERSION);
                    if (!article.inlineImageIds().isEmpty()) {
                        var inline = manifest.putArray("inlineImages");
                        for (Long id : article.inlineImageIds()) {
                            inline.add(imageItem(mapper, verified.get(id)));
                        }
                    }
                    document.media().stream().filter(media -> media.role() == ContentMediaRoleEnum.COVER)
                            .findFirst().ifPresent(cover ->
                                    manifest.putArray("cover").add(imageItem(mapper, verified.get(cover.assetId()))));
                }
                return new Projection(article.fields(), manifest);
            }
        };
    }

    @Bean
    PublishDeliveryExecutor testEchoExecutor(ObjectMapper mapper, AccountProtocolCredentialService credentials,
            PublishProtocolExecutionService execution, ImmutableImageService images, TestEchoProtocolClient protocol) {
        return new TestEchoDeliveryExecutor(mapper, credentials, execution, images, protocol);
    }

    static boolean sceneSupported(PlatformSceneRefDTO scene) {
        return scene != null
                && CreationContentTypeEnum.ARTICLE.getValue().equals(scene.contentType())
                && SUBTYPE.equals(scene.presentationSubtype())
                && PlatformDeliveryModeEnum.SERVER_API.getValue().equals(scene.deliveryMode())
                && PlatformDeliveryActionEnum.SAVE_DRAFT.getValue().equals(scene.deliveryAction())
                && PlatformDeliveryActionEnum.SAVE_DRAFT.getSuccessMeaning().equals(scene.successMeaning());
    }

    private static ObjectNode imageItem(ObjectMapper mapper, ImmutableImageRefDTO image) {
        if (image == null || image.assetId() == null || image.assetId() <= 0) {
            throw new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID);
        }
        return mapper.createObjectNode().put("assetId", image.assetId())
                .put("checksum", image.checksum()).put("contentType", image.contentType())
                .put("sizeBytes", image.sizeBytes()).put("width", image.width()).put("height", image.height());
    }
}
