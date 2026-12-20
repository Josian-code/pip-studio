package com.pip.studio.module.publish.service.adapter;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.ContentMediaRoleEnum;
import com.pip.studio.common.enums.CreationContentTypeEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.account.model.dto.PlatformStyleTemplateDTO;
import com.pip.studio.module.account.service.PlatformStyleTemplateSchemaService;
import com.pip.studio.module.content.model.dto.ContentDocumentDTO;
import com.pip.studio.module.content.service.ContentDocumentService;
import com.pip.studio.module.material.model.dto.ImmutableImageRefDTO;
import com.pip.studio.module.publish.service.PublishMediaManifestValidationService;
import lombok.RequiredArgsConstructor;

import java.util.Map;
import java.util.Set;

/** 冻结图集的有序投影。只允许各场景明确声明的文本覆盖，媒体始终取自核验过的成品。 */
@RequiredArgsConstructor
abstract class GalleryPackageProjector implements PublishPackageProjector {
    private final ObjectMapper objectMapper;
    private final PlatformStyleTemplateSchemaService styleTemplateSchemas;

    @Override
    public Set<String> editableFields() {
        return Set.of("title", "content");
    }

    @Override
    public final Projection project(ContentDocumentDTO document, JsonNode requestedFields,
            Map<Long, ImmutableImageRefDTO> verified) {
        return project(document, requestedFields, verified, null);
    }

    @Override
    public final Projection project(ContentDocumentDTO document, JsonNode requestedFields,
            Map<Long, ImmutableImageRefDTO> verified, PlatformStyleTemplateDTO styleTemplate) {
        if (document == null || document.schemaVersion() == null
                || document.schemaVersion() != ContentDocumentService.IMAGE_SCHEMA_VERSION
                || document.contentType() != CreationContentTypeEnum.IMAGE
                || !"imageGallery".equals(document.presentationSubtype())
                || document.title() == null || document.title().isBlank() || document.summary() == null
                || document.media() == null || document.media().isEmpty() || document.media().size() > 20
                || requestedFields == null || !requestedFields.isObject() || verified == null) {
            throw new BusinessException(Code.PUBLISH_PLAN_INVALID, "图集只能从冻结图片成品生成");
        }
        requestedFields.fields().forEachRemaining(field -> {
            if (!editableFields().contains(field.getKey()) || !field.getValue().isTextual()) {
                throw new BusinessException(Code.PUBLISH_PLAN_INVALID, "该渠道不能修改此字段");
            }
        });
        if (styleTemplate != null) {
            var allowed = styleTemplateSchemas.allowedBlocks(styleTemplate.schemaJson(), "image");
            if (!allowed.containsAll(Set.of("title", "caption", "image"))) {
                throw new BusinessException(Code.PUBLISH_PLAN_INVALID, "图集样式模板缺少必要内容块");
            }
            if (!styleTemplateSchemas.supportedByCurrentProjection(styleTemplate.schemaJson(), "image")) {
                throw new BusinessException(Code.PUBLISH_PLAN_INVALID,
                        "图片发布包不支持当前模板的版式样式");
            }
        }
        ObjectNode fields = objectMapper.createObjectNode()
                .put("title", requestedFields.path("title").asText(document.title()))
                .put("content", requestedFields.path("content").asText(document.summary()));
        ObjectNode manifest = objectMapper.createObjectNode()
                .put("schemaVersion", PublishMediaManifestValidationService.ASSET_MANIFEST_VERSION);
        var images = manifest.putArray("images");
        for (var media : document.media()) {
            if (media == null || media.image() == null || media.assetId() == null || media.role() != ContentMediaRoleEnum.GALLERY) {
                throw new BusinessException(Code.PUBLISH_PLAN_INVALID, "图集媒体角色无效");
            }
            var image = verified.get(media.assetId());
            if (image == null || !media.assetId().equals(image.assetId())
                    || !media.image().equals(new ContentDocumentDTO.ImageEvidence(
                    image.schemaVersion(), image.contentType(), image.sizeBytes(), image.width(),
                    image.height(), image.checksum()))) {
                throw new BusinessException(Code.PUBLISH_PLAN_INVALID, "图集原图片证据已改变");
            }
            images.add(objectMapper.createObjectNode().put("assetId", image.assetId())
                    .put("checksum", image.checksum()).put("contentType", image.contentType())
                    .put("sizeBytes", image.sizeBytes()).put("width", image.width())
                    .put("height", image.height()));
        }
        validateProjection(fields, manifest);
        return new Projection(fields, manifest);
    }

    protected void validateProjection(ObjectNode fields, ObjectNode manifest) {
        // 可由渠道补充无法用单字段规则表达的跨字段限制。
    }
}
