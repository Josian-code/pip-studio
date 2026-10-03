package com.pip.studio.module.publish.service.adapter;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.ContentMediaRoleEnum;
import com.pip.studio.common.enums.CreationContentTypeEnum;
import com.pip.studio.common.enums.PlatformDeliveryActionEnum;
import com.pip.studio.common.enums.PlatformDeliveryModeEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.account.model.dto.PlatformSceneRefDTO;
import com.pip.studio.module.account.model.dto.PlatformStyleTemplateDTO;
import com.pip.studio.module.account.service.PlatformStyleTemplateSchemaService;
import com.pip.studio.module.content.model.dto.ContentDocumentDTO;
import com.pip.studio.module.content.service.ContentDocumentService;
import com.pip.studio.module.material.model.dto.ImmutableImageRefDTO;
import com.pip.studio.module.publish.service.PublishMediaManifestValidationService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Map;

/** 微信图集字段与原图片顺序投影；不接收客户端提供的图片 URL、标题或媒体清单。 */
@Component
@RequiredArgsConstructor
public final class WechatGalleryPackageProjector implements PublishPackageProjector {
    /** 微信公众号稳定平台身份。 */
    private static final String WECHAT_PLATFORM = "wechat_mp";
    /** 公众号图片草稿的成品子型。 */
    private static final String IMAGE_GALLERY = "imageGallery";
    private final ObjectMapper objectMapper;
    private final PlatformStyleTemplateSchemaService styleTemplateSchemas;

    @Override
    public String adapterKey() {
        return WechatDraftAdapterDefinition.ADAPTER_KEY;
    }

    @Override
    public boolean supports(PlatformSceneRefDTO scene) {
        return scene != null && WECHAT_PLATFORM.equals(scene.platformKey())
                && CreationContentTypeEnum.IMAGE.getValue().equals(scene.contentType())
                && IMAGE_GALLERY.equals(scene.presentationSubtype())
                && PlatformDeliveryModeEnum.SERVER_API.getValue().equals(scene.deliveryMode())
                && PlatformDeliveryActionEnum.SAVE_DRAFT.getValue().equals(scene.deliveryAction());
    }

    @Override
    public Projection project(ContentDocumentDTO document, JsonNode requestedFields,
            Map<Long, ImmutableImageRefDTO> verified) {
        return project(document, requestedFields, verified, null);
    }

    @Override
    public Projection project(ContentDocumentDTO document, JsonNode requestedFields,
            Map<Long, ImmutableImageRefDTO> verified, PlatformStyleTemplateDTO styleTemplate) {
        if (document == null || document.schemaVersion() != ContentDocumentService.IMAGE_SCHEMA_VERSION
                || document.contentType() != CreationContentTypeEnum.IMAGE
                || !IMAGE_GALLERY.equals(document.presentationSubtype())
                || document.title().isBlank() || document.media().isEmpty()
                || requestedFields == null || !requestedFields.isObject() || !requestedFields.isEmpty()) {
            throw new BusinessException(Code.PUBLISH_PLAN_INVALID, "微信图集只能从冻结图片成品投影");
        }
        if (styleTemplate != null) {
            var allowed = styleTemplateSchemas.allowedBlocks(styleTemplate.schemaJson(), "image");
            if (!allowed.containsAll(java.util.Set.of("title", "caption", "image"))) {
                throw new BusinessException(Code.PUBLISH_PLAN_INVALID, "图集样式模板缺少必要内容块");
            }
            if (!styleTemplateSchemas.supportedByCurrentProjection(styleTemplate.schemaJson(), "image")) {
                throw new BusinessException(Code.PUBLISH_PLAN_INVALID,
                        "微信公众号图片草稿不支持当前模板的版式样式");
            }
        }
        ObjectNode fields = objectMapper.createObjectNode().put("title", document.title())
                .put("content", document.summary());
        ObjectNode manifest = objectMapper.createObjectNode()
                .put("schemaVersion", PublishMediaManifestValidationService.ASSET_MANIFEST_VERSION);
        var images = manifest.putArray("images");
        for (var media : document.media()) {
            if (media.role() != ContentMediaRoleEnum.GALLERY) {
                throw new BusinessException(Code.PUBLISH_PLAN_INVALID, "图集媒体角色无效");
            }
            var image = verified.get(media.assetId());
            if (image == null || !media.image().equals(new ContentDocumentDTO.ImageEvidence(
                    image.schemaVersion(), image.contentType(), image.sizeBytes(), image.width(),
                    image.height(), image.checksum()))) {
                throw new BusinessException(Code.PUBLISH_PLAN_INVALID, "图集原图片证据已改变");
            }
            images.add(objectMapper.createObjectNode().put("assetId", image.assetId())
                    .put("checksum", image.checksum()).put("contentType", image.contentType())
                    .put("sizeBytes", image.sizeBytes()).put("width", image.width())
                    .put("height", image.height()));
        }
        return new Projection(fields, manifest);
    }
}
