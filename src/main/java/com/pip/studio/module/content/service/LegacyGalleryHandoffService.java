package com.pip.studio.module.content.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.CreationContentTypeEnum;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.config.redis.LegacyGalleryHandoffCache;
import com.pip.studio.module.content.model.dto.LegacyGalleryHandoffDTO;
import com.pip.studio.module.content.model.form.LegacyGalleryHandoffForm;
import com.pip.studio.module.material.service.ImmutableImageService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** 旧贴图编辑器的完成稿短期交接，不新建作品、归档素材或发送平台。 */
@Service
@RequiredArgsConstructor
public class LegacyGalleryHandoffService {
    /** 绝对截止时间，不因页面刷新或再次读取续期。 */
    private static final Duration TTL = Duration.ofHours(2);
    /** 中立图片组的上限，不预判具体平台可交付数量。 */
    private static final int MAX_IMAGES = 20;
    /** 与旧图片引用接口相同的有界输入长度。 */
    private static final int MAX_REFERENCE_LENGTH = 2048;
    /** 标题和配文仅作为临时交接，不保存平台字段。 */
    private static final int MAX_TITLE_LENGTH = 256;
    private static final int MAX_CAPTION_LENGTH = 8000;
    private static final int MAX_NAME_LENGTH = 255;
    /** Redis 载荷最大字符数，防止读取受污染的大对象。 */
    private static final int MAX_JSON_LENGTH = 80_000;

    private final WorkspaceService workspaces;
    private final LegacyContentMigrationService legacy;
    private final ImmutableImageService images;
    private final LegacyGalleryHandoffCache cache;
    private final ObjectMapper json;

    /**
     * 核对有序完成稿并写入短期共享会话；失败时原编辑器仍保留内容。
     * @param context 当前真实成员
     * @param form 当前旧编辑器完成稿
     * @return 可跨实例读取的随机交接 ID 与快照，不创建永久内容或费用
     */
    public LegacyGalleryHandoffDTO stage(WorkspaceRequestContext context, LegacyGalleryHandoffForm form) {
        requirePermissions(context);
        if (form == null || !Objects.equals(context.getWorkspaceId(), form.workspaceId())
                || form.contentItemId() != null && form.contentItemId() <= 0
                || form.images() == null || form.images().isEmpty() || form.images().size() > MAX_IMAGES
                || form.title() == null || form.title().length() > MAX_TITLE_LENGTH
                || form.caption() == null || form.caption().length() > MAX_CAPTION_LENGTH) {
            throw new BusinessException(Code.CONTENT_REVISION_INVALID);
        }
        var source = form.contentItemId() == null ? null : legacy.preview(context, form.contentItemId(), null);
        if (source != null && source.contentType() != CreationContentTypeEnum.IMAGE) {
            throw new BusinessException(Code.CONTENT_REVISION_INVALID);
        }
        List<LegacyGalleryHandoffDTO.Image> selected = form.images().stream().map(image -> {
            if (image == null || image.reference() == null || image.reference().isBlank()
                    || image.reference().length() > MAX_REFERENCE_LENGTH
                    || image.name() == null || image.name().length() > MAX_NAME_LENGTH) {
                throw new BusinessException(Code.CONTENT_REVISION_INVALID);
            }
            var snapshot = images.previewRegisteredImage(context, image.assetId(), image.reference());
            return new LegacyGalleryHandoffDTO.Image(snapshot.assetId(), image.reference(), image.name());
        }).toList();
        if (new HashSet<>(selected.stream().map(LegacyGalleryHandoffDTO.Image::assetId).toList()).size() != selected.size()) {
            throw new BusinessException(Code.CONTENT_REVISION_INVALID, "完成稿含重复图片，请返回编辑器核对");
        }
        var result = new LegacyGalleryHandoffDTO(UUID.randomUUID().toString(), context.getWorkspaceId(),
                context.getOperatorUserId(), form.contentItemId(), source == null ? null : source.contentBodyId(),
                source == null ? null : source.sourceHash(), form.title(), form.caption(),
                selected, Instant.now().plus(TTL).toEpochMilli());
        try {
            String encoded = json.writeValueAsString(result);
            if (encoded.length() > MAX_JSON_LENGTH) throw new BusinessException(Code.CONTENT_REVISION_INVALID);
            cache.put(result.workspaceId(), result.operatorUserId(), result.id(), encoded, TTL);
            return result;
        } catch (JsonProcessingException exception) {
            throw new BusinessException(Code.CONTENT_REVISION_INVALID);
        }
    }

    /**
     * 按原操作者和空间读取完成稿，复核当前权限及素材，过期不重新生成完成稿。
     * @param context 当前真实成员
     * @param id URL 中的随机 ID
     * @return 原顺序的完成稿，不延长有效期
     */
    public LegacyGalleryHandoffDTO require(WorkspaceRequestContext context, String id) {
        requirePermissions(context);
        if (id == null || !id.matches("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")) {
            throw new BusinessException(Code.CONTENT_GALLERY_HANDOFF_EXPIRED);
        }
        String encoded = cache.get(context.getWorkspaceId(), context.getOperatorUserId(), id);
        if (encoded == null || encoded.length() > MAX_JSON_LENGTH) {
            throw new BusinessException(Code.CONTENT_GALLERY_HANDOFF_EXPIRED);
        }
        try {
            var value = json.readValue(encoded, LegacyGalleryHandoffDTO.class);
            if (!Objects.equals(value.id(), id) || !Objects.equals(value.workspaceId(), context.getWorkspaceId())
                    || !Objects.equals(value.operatorUserId(), context.getOperatorUserId())
                    || value.expiresAtEpochMillis() <= Instant.now().toEpochMilli()
                    || value.expiresAtEpochMillis() > Instant.now().plus(TTL).toEpochMilli()
                    || value.images() == null || value.images().isEmpty() || value.images().size() > MAX_IMAGES
                    || value.title() == null || value.title().length() > MAX_TITLE_LENGTH
                    || value.caption() == null || value.caption().length() > MAX_CAPTION_LENGTH
                    || value.contentItemId() != null
                        && (value.sourceBodyId() == null || value.sourceBodyId() <= 0
                            || value.sourceHash() == null || !value.sourceHash().matches("[a-f0-9]{64}"))
                    || value.contentItemId() == null
                        && (value.sourceBodyId() != null || value.sourceHash() != null)
                    || value.images().stream().anyMatch(image -> image == null || image.assetId() == null
                        || image.assetId() <= 0 || image.reference() == null || image.reference().isBlank()
                        || image.reference().length() > MAX_REFERENCE_LENGTH
                        || image.name() == null || image.name().length() > MAX_NAME_LENGTH)
                    || new HashSet<>(value.images().stream().map(LegacyGalleryHandoffDTO.Image::assetId).toList())
                        .size() != value.images().size()) {
                throw new BusinessException(Code.CONTENT_GALLERY_HANDOFF_EXPIRED);
            }
            if (value.contentItemId() != null) {
                var source = legacy.preview(context, value.contentItemId(), value.sourceBodyId());
                if (source.contentType() != CreationContentTypeEnum.IMAGE
                        || !Objects.equals(source.sourceHash(), value.sourceHash())) {
                    throw new BusinessException(Code.CONTENT_REVISION_CONFLICT,
                            "原历史正文已变化，请返回编辑器重新交接");
                }
            }
            for (var image : value.images()) {
                images.previewRegisteredImage(context, image.assetId(), image.reference());
            }
            return value;
        } catch (JsonProcessingException | IllegalArgumentException exception) {
            throw new BusinessException(Code.CONTENT_GALLERY_HANDOFF_EXPIRED);
        }
    }

    private void requirePermissions(WorkspaceRequestContext context) {
        workspaces.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(), WorkspacePermissionEnum.CONTENT_WRITE);
        workspaces.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(), WorkspacePermissionEnum.MATERIAL_READ);
        workspaces.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(), WorkspacePermissionEnum.MATERIAL_WRITE);
    }
}
