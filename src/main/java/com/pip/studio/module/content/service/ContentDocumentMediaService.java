package com.pip.studio.module.content.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.content.model.dto.ContentDocumentDTO;
import com.pip.studio.module.material.service.ImmutableImageService;
import com.pip.studio.module.material.service.MediaAssetService;
import com.pip.studio.module.material.model.dto.MediaAssetRefDTO;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.function.Function;
import java.util.stream.Collectors;

/** 内容 Owner 通过素材公开边界核对图片证据，不跨模块读表、不在正文事务中读取对象字节。 */
@Service
@RequiredArgsConstructor
public class ContentDocumentMediaService {
    private final ImmutableImageService imageService;
    private final MediaAssetService mediaAssetService;

    /**
     * 核对已通过文档语法检查的完整媒体清单，任何漂移/越权均拒绝而不替换。
     * 冻结的是权威不可变元数据，当前对象可用性由鉴权预览和后续平台准备另行核验。
     *
     * @param context 当前空间与操作者，有媒体时素材 Owner 复查 material.read
     * @param document 已校验的完整中立正文，最多 20 项媒体引用
     */
    public void validate(WorkspaceRequestContext context, ContentDocumentDTO document) {
        if (!document.media().isEmpty()) {
            var ids = document.media().stream().map(ContentDocumentDTO.MediaRef::assetId).distinct().toList();
            var images = imageService.references(context, ids).stream()
                    .collect(Collectors.toMap(image -> image.assetId(), Function.identity()));
            for (var ref : document.media()) {
                var image = images.get(ref.assetId());
                if (image == null || !ref.image().equals(new ContentDocumentDTO.ImageEvidence(image.schemaVersion(),
                        image.contentType(), image.sizeBytes(), image.width(), image.height(), image.checksum()))) {
                    throw new BusinessException(Code.CONTENT_REVISION_INVALID, "图片证据与原素材不一致，请重新选择原图");
                }
            }
        }
        if (document.mediaAssets().isEmpty()) return;
        var mediaIds = document.mediaAssets().stream().map(ContentDocumentDTO.MediaAssetRef::assetId).distinct().toList();
        var assets = mediaAssetService.references(context, mediaIds).stream()
                .collect(Collectors.toMap(MediaAssetRefDTO::mediaAssetId, Function.identity()));
        for (var ref : document.mediaAssets()) {
            var asset = assets.get(ref.assetId());
            if (asset == null || !ref.contentType().equals(mediaKind(asset.contentType()))
                    || !ref.sizeBytes().equals(asset.sizeBytes())
                    || !ref.checksum().equalsIgnoreCase(asset.checksum())
                    || !ref.durationMillis().equals(durationMillis(asset.metaJson()))
                    || ref.width() != null && !ref.width().equals(asset.width())
                    || ref.height() != null && !ref.height().equals(asset.height())) {
                throw new BusinessException(Code.CONTENT_REVISION_INVALID, "媒体成品证据与原素材不一致");
            }
        }
    }

    private String mediaKind(String contentType) {
        if (contentType == null) return "";
        if (contentType.startsWith("video/")) return "video";
        if (contentType.startsWith("audio/")) return "audio";
        return contentType;
    }

    private long durationMillis(String metaJson) {
        if (metaJson == null || metaJson.isBlank()) return 0L;
        try {
            var node = new com.fasterxml.jackson.databind.ObjectMapper().readTree(metaJson);
            var value = node.path("derivative").path("durationMillis").asLong(0L);
            return value > 0 ? value : node.path("durationMillis").asLong(0L);
        } catch (Exception ignored) {
            return 0L;
        }
    }
}
