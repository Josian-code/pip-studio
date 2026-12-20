package com.pip.studio.module.publish.service.adapter;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.ContentMediaRoleEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.content.model.dto.ContentDocumentDTO;
import com.pip.studio.module.content.service.ContentDocumentService;
import com.pip.studio.module.material.model.dto.ImmutableImageRefDTO;
import com.pip.studio.module.publish.service.PublishMediaManifestValidationService;

import java.util.List;
import java.util.Map;

/** 按正文出现次数保留重复插图，封面独立于正文。 */
final class ArticleMediaManifest {
    private ArticleMediaManifest() {}

    static ObjectNode build(ObjectMapper mapper, ContentDocumentDTO document, List<Long> inlineImageIds,
            Map<Long, ImmutableImageRefDTO> verified) {
        ObjectNode manifest = mapper.createObjectNode();
        if (document.schemaVersion() == ContentDocumentService.MEDIA_SCHEMA_VERSION) {
            manifest.put("schemaVersion", PublishMediaManifestValidationService.ASSET_MANIFEST_VERSION);
            if (!inlineImageIds.isEmpty()) {
                var inline = manifest.putArray("inlineImages");
                for (Long id : inlineImageIds) inline.add(imageItem(mapper, verified.get(id)));
            }
            document.media().stream().filter(media -> media.role() == ContentMediaRoleEnum.COVER)
                    .findFirst().ifPresent(cover ->
                            manifest.putArray("cover").add(imageItem(mapper, verified.get(cover.assetId()))));
        }
        return manifest;
    }

    private static ObjectNode imageItem(ObjectMapper mapper, ImmutableImageRefDTO image) {
        if (image == null || image.assetId() == null || image.assetId() <= 0
                || image.schemaVersion() != PublishMediaManifestValidationService.ASSET_MANIFEST_VERSION) {
            throw new BusinessException(Code.PUBLISH_PLAN_INVALID, "冻结图片证据缺失");
        }
        return mapper.createObjectNode().put("assetId", image.assetId())
                .put("checksum", image.checksum()).put("contentType", image.contentType())
                .put("sizeBytes", image.sizeBytes()).put("width", image.width()).put("height", image.height());
    }
}
