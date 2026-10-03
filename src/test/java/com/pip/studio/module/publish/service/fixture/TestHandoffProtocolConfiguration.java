package com.pip.studio.module.publish.service.fixture;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.ContentMediaRoleEnum;
import com.pip.studio.common.enums.CreationContentTypeEnum;
import com.pip.studio.common.enums.PlatformDeliveryActionEnum;
import com.pip.studio.common.enums.PlatformDeliveryModeEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.account.model.dto.PlatformSceneRefDTO;
import com.pip.studio.module.content.model.dto.ContentDocumentDTO;
import com.pip.studio.module.content.service.ContentDocumentService;
import com.pip.studio.module.material.model.dto.ImmutableImageRefDTO;
import com.pip.studio.module.material.service.ImmutableImageService;
import com.pip.studio.module.publish.model.dto.PublishAdapterDescriptorDTO;
import com.pip.studio.module.publish.model.dto.PublishDeliveryRequestDTO;
import com.pip.studio.module.publish.model.dto.PublishDeliveryResultDTO;
import com.pip.studio.module.publish.service.PublishMediaManifestValidationService;
import com.pip.studio.module.publish.service.adapter.PublishAdapterDefinition;
import com.pip.studio.module.publish.service.adapter.PublishDeliveryExecutor;
import com.pip.studio.module.publish.service.adapter.PublishPackageProjector;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

import java.util.List;
import java.util.Map;
import java.util.Set;

/** 独立测试协议：只准备图片客户端交接材料，不注册真实平台分享 SDK 或服务端发送。 */
@Configuration(proxyBeanMethods = false)
@Profile("test & !prod")
public class TestHandoffProtocolConfiguration {
    private static final String PLATFORM = "test_handoff";
    private static final String ADAPTER = "test_handoff_adapter";
    private static final String STRATEGY = "test_handoff_manual";
    private static final String SUBTYPE = "imageGallery";
    private static final String STYLE = "test_handoff";
    private static final String MIME = "image/png";
    private static final String NOTE = "handoffNote";

    @Bean
    PublishAdapterDefinition testHandoffAdapterDefinition() {
        return () -> new PublishAdapterDescriptorDTO(ADAPTER, 1, List.of(
                new PublishAdapterDescriptorDTO.CombinationDTO(Set.of(PLATFORM), CreationContentTypeEnum.IMAGE,
                        SUBTYPE, PlatformDeliveryModeEnum.CLIENT_HANDOFF, PlatformDeliveryActionEnum.HANDOFF,
                        Set.of(STRATEGY), Map.of(NOTE, "string"), Map.of("images", Set.of(MIME)),
                        Map.of(STYLE, Set.of(1)), true, true)), false, false, false);
    }

    @Bean
    PublishPackageProjector testHandoffProjector(ObjectMapper mapper) {
        return new PublishPackageProjector() {
            @Override public String adapterKey() { return ADAPTER; }
            @Override public boolean supports(PlatformSceneRefDTO scene) { return sceneSupported(scene); }
            @Override public Set<String> editableFields() { return Set.of(NOTE); }

            @Override
            public Projection project(ContentDocumentDTO document, JsonNode requestedFields,
                    Map<Long, ImmutableImageRefDTO> verified) {
                if (document == null || document.schemaVersion() != ContentDocumentService.IMAGE_SCHEMA_VERSION
                        || document.contentType() != CreationContentTypeEnum.IMAGE
                        || !SUBTYPE.equals(document.presentationSubtype()) || document.media().isEmpty()
                        || requestedFields == null || !requestedFields.isObject()
                        || requestedFields.size() > 1
                        || requestedFields.has(NOTE) && !requestedFields.path(NOTE).isTextual()) {
                    throw new BusinessException(Code.PUBLISH_PLAN_INVALID);
                }
                var fields = mapper.createObjectNode();
                if (requestedFields.has(NOTE)) fields.put(NOTE, requestedFields.path(NOTE).textValue());
                var manifest = mapper.createObjectNode().put("schemaVersion",
                        PublishMediaManifestValidationService.ASSET_MANIFEST_VERSION);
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
    PublishDeliveryExecutor testHandoffExecutor(ObjectMapper mapper, ImmutableImageService imageService) {
        return new PublishDeliveryExecutor() {
            @Override public String adapterKey() { return ADAPTER; }
            @Override public int adapterVersion() { return 1; }
            @Override public boolean supportsScene(PlatformSceneRefDTO scene) { return sceneSupported(scene); }

            @Override
            public boolean supports(PublishDeliveryRequestDTO request) {
                return request != null && ADAPTER.equals(request.adapterKey())
                        && PLATFORM.equals(request.platformKey())
                        && CreationContentTypeEnum.IMAGE.getValue().equals(request.contentType())
                        && SUBTYPE.equals(request.presentationSubtype())
                        && PlatformDeliveryActionEnum.HANDOFF.getValue().equals(request.actionType());
            }

            @Override
            public PublishDeliveryResultDTO execute(PublishDeliveryRequestDTO request,
                    Runnable beforeExternalCall, Runnable beforeExternalEffect) throws Exception {
                if (!supports(request)) throw new BusinessException(Code.PUBLISH_PLAN_INVALID);
                // 即使没有第三方 HTTP，也复核最后一次用户、规则和账号资格。
                beforeExternalCall.run();
                JsonNode payload = mapper.readTree(request.payloadJson());
                JsonNode manifest = mapper.readTree(request.mediaManifestJson());
                if (payload == null || !payload.isObject()
                        || !payload.path("fields").isObject()
                        || payload.path("fields").size() > 1
                        || payload.path("fields").has(NOTE) && !payload.path("fields").path(NOTE).isTextual()
                        || payload.path("fields").fieldNames().hasNext()
                            && !NOTE.equals(payload.path("fields").fieldNames().next())
                        || manifest == null || !manifest.isObject() || manifest.size() != 2
                        || !manifest.path("schemaVersion").isIntegralNumber()
                        || manifest.path("schemaVersion").intValue() != PublishMediaManifestValidationService.ASSET_MANIFEST_VERSION
                        || !manifest.path("images").isArray()
                        || manifest.path("images").isEmpty() || manifest.path("images").size() > 3) {
                    throw new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID);
                }
                var context = WorkspaceRequestContext.builder().workspaceId(request.workspaceId())
                        .operatorUserId(request.operatorUserId()).requestSource("job").build();
                for (var image : manifest.path("images")) {
                    if (!image.isObject() || image.size() != 6 || !image.path("assetId").isIntegralNumber()
                            || !image.path("assetId").canConvertToLong() || image.path("assetId").longValue() <= 0
                            || !image.path("checksum").isTextual()
                            || !image.path("checksum").textValue().matches("[a-f0-9]{64}")
                            || !MIME.equals(image.path("contentType").asText())
                            || !image.path("sizeBytes").isIntegralNumber() || !image.path("sizeBytes").canConvertToLong()
                            || !image.path("width").isIntegralNumber() || !image.path("width").canConvertToInt()
                            || !image.path("height").isIntegralNumber() || !image.path("height").canConvertToInt()) {
                        throw new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID);
                    }
                    beforeExternalCall.run();
                    var original = imageService.read(context, image.path("assetId").longValue(),
                            image.path("checksum").textValue()).image();
                    if (original.sizeBytes() != image.path("sizeBytes").longValue()
                            || !original.contentType().equals(image.path("contentType").textValue())
                            || original.width() != image.path("width").intValue()
                            || original.height() != image.path("height").intValue()) {
                        throw new BusinessException(Code.PUBLISH_PLAN_DATA_INVALID);
                    }
                }
                return new PublishDeliveryResultDTO(true, false, "handoffReady",
                        "客户端交接材料已就绪，等待用户在平台内操作",
                        null, mapper.createObjectNode().put("handoffReady", true)
                                .put("providerVerified", false).toString());
            }
        };
    }

    private static boolean sceneSupported(PlatformSceneRefDTO scene) {
        return scene != null && PLATFORM.equals(scene.platformKey())
                && CreationContentTypeEnum.IMAGE.getValue().equals(scene.contentType())
                && SUBTYPE.equals(scene.presentationSubtype())
                && PlatformDeliveryModeEnum.CLIENT_HANDOFF.getValue().equals(scene.deliveryMode())
                && PlatformDeliveryActionEnum.HANDOFF.getValue().equals(scene.deliveryAction())
                && PlatformDeliveryActionEnum.HANDOFF.getSuccessMeaning().equals(scene.successMeaning());
    }
}
