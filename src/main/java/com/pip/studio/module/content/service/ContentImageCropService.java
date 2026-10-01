package com.pip.studio.module.content.service;

import cn.hutool.crypto.digest.DigestUtil;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.ContentImageEditOperationEnum;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.content.model.dto.ContentDocumentDTO;
import com.pip.studio.module.content.model.dto.ContentRevisionWorkspaceDTO;
import com.pip.studio.module.content.model.form.ContentImageCropForm;
import com.pip.studio.module.material.model.dto.ImmutableImageRefDTO;
import com.pip.studio.module.material.service.ImmutableImageService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Objects;

/** 内容工作区确定性裁切 Owner，复用图片位置校验、素材 Owner 和工作稿 CAS。 */
@Service
@RequiredArgsConstructor
public class ContentImageCropService {
    private final ContentRevisionService revisions;
    private final ContentImageSelectionPatchService patches;
    private final ImmutableImageService images;

    /**
     * 读取精确工作稿并派生裁切资产，再以原双 CAS 保存新工作稿。
     *
     * @param context 当前空间及操作者
     * @param form 原工作稿、裁切矩形和永久请求键
     * @return 当前工作稿；重复请求按原键复用派生资产
     */
    @Transactional(propagation = Propagation.NEVER)
    public ContentRevisionWorkspaceDTO crop(WorkspaceRequestContext context, ContentImageCropForm form) {
        if (form == null || form.target().operation() != ContentImageEditOperationEnum.CROP) {
            throw new BusinessException(Code.CONTENT_REVISION_INVALID, "裁切目标不合法");
        }
        String requestHash = requestHash(form);
        var recovered = images.recoverCrop(context, form.requestId(), requestHash);
        if (recovered != null) {
            var current = revisions.workspace(context, form.contentItemId());
            if (current.working() != null
                    && patches.cropResultMatches(current.working().document(), form.target(), recovered.assetId())) {
                return current;
            }
            throw new BusinessException(Code.CONTENT_REVISION_CONFLICT, "原裁切请求已完成，但当前工作稿未采用其结果");
        }
        var workspace = revisions.workspace(context, form.contentItemId());
        var working = workspace.working();
        if (working == null || !Objects.equals(working.contentBodyId(), form.contentBodyId())
                || !Objects.equals(working.bodyVersion(), form.expectedBodyVersion())
                || !Objects.equals(working.bodyHash(), form.expectedBodyHash())
                || !Objects.equals(workspace.version(), form.expectedItemVersion())) {
            throw new BusinessException(Code.CONTENT_REVISION_CONFLICT);
        }
        var original = working.document();
        var originalRef = patches.validateTarget(original, form.target());
        if (originalRef == null || !Objects.equals(originalRef.assetId(), form.target().sourceAssetId())) {
            throw new BusinessException(Code.CONTENT_REVISION_CONFLICT);
        }
        ImmutableImageRefDTO cropped = images.crop(context, originalRef.assetId(), originalRef.image().checksum(),
                form.x(), form.y(), form.width(), form.height(), form.requestId(), requestHash);
        var evidence = new ContentDocumentDTO.ImageEvidence(1, cropped.contentType(), cropped.sizeBytes(),
                cropped.width(), cropped.height(), cropped.checksum());
        var generated = new ContentDocumentDTO.MediaRef(cropped.assetId(), form.target().role(), evidence);
        var document = patches.replaceCrop(original, form.target(), generated);
        return revisions.save(context, new com.pip.studio.module.content.model.form.ContentRevisionSaveForm(
                form.workspaceId(), form.contentItemId(), form.expectedItemVersion(), form.contentBodyId(),
                form.expectedBodyVersion(), document));
    }

    /**
     * 内容层幂等指纹绑定完整请求，而不是只绑定图片素材和裁切矩形。
     * 版本与正文摘要进入指纹后，同一 requestId 不能跨作品或跨工作稿复用。
     */
    private String requestHash(ContentImageCropForm form) {
        var target = JsonPayloads.objectNode()
                .put("operation", form.target().operation().getValue())
                .put("role", form.target().role().getValue())
                .put("sourceAssetId", form.target().sourceAssetId());
        if (form.target().mediaIndex() != null) target.put("mediaIndex", form.target().mediaIndex());
        if (form.target().nodePath() != null) {
            var path = JsonPayloads.arrayNode();
            form.target().nodePath().forEach(path::add);
            target.set("nodePath", path);
        }
        return DigestUtil.sha256Hex(JsonPayloads.toJsonString(JsonPayloads.objectNode()
                .put("schemaVersion", 1)
                .put("workspaceId", form.workspaceId())
                .put("contentItemId", form.contentItemId())
                .put("contentBodyId", form.contentBodyId())
                .put("expectedItemVersion", form.expectedItemVersion())
                .put("expectedBodyVersion", form.expectedBodyVersion())
                .put("expectedBodyHash", form.expectedBodyHash())
                .put("x", form.x()).put("y", form.y())
                .put("width", form.width()).put("height", form.height())
                .set("target", target)));
    }
}
