package com.pip.studio.module.content.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.content.model.form.LegacyContentImageArchiveForm;
import com.pip.studio.module.content.model.dto.LegacyContentImageDTO;
import com.pip.studio.module.material.model.dto.ImmutableImageRefDTO;
import com.pip.studio.module.material.service.ImmutableImageService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Objects;

/** 内容归档编排只选择原正文明确引用的图片；存储与图片证据由 material Owner 管理。 */
@Service
@RequiredArgsConstructor
public class LegacyContentImageArchiveService {
    private final LegacyContentMigrationService migration;
    private final ImmutableImageService images;
    private final WorkspaceService workspaces;

    /**
     * 归档一张已查看的旧图片并返回新原件证据，供用户审阅后插入转换稿。
     * @param context 当前空间和操作者，要求内容读写及素材读写
     * @param form 原正文摘要、位置、原图片摘要及永久键
     * @return 原或新不可变资产；不保存作品、不收费、不投递
     */
    @Transactional(propagation = Propagation.NEVER)
    public ImmutableImageRefDTO archive(WorkspaceRequestContext context, LegacyContentImageArchiveForm form) {
        workspaces.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(), WorkspacePermissionEnum.CONTENT_WRITE);
        var source = reviewed(context, form);
        var result = source.assetId() == null
                ? images.archiveLegacyObject(context, source.sourceReference(), source.sourceHash(), form.requestId())
                : images.archiveLegacyImage(context, source.assetId(), source.sourceHash(), form.requestId());
        var after = migration.preview(context, form.sourceContentItemId(), form.sourceBodyId());
        if (!Objects.equals(after.sourceHash(), form.expectedSourceHash())) {
            // 新原件保留供原请求恢复；不因正文变化自动删除已登记图片。
            throw new BusinessException(Code.CONTENT_REVISION_CONFLICT, "原正文已变化，已归档原图保留，请重新审阅");
        }
        return result;
    }

    /**
     * 只读恢复旧图片组中精确原图的归档结果，不重新复制对象。
     * @param context 当前空间与原操作者，要求内容、素材读取
     * @param form 原快照、位置、图片记录摘要及永久 UUID
     * @return 已提交不可变原图，未找到不等于原请求已失败
     */
    public ImmutableImageRefDTO recover(WorkspaceRequestContext context, LegacyContentImageArchiveForm form) {
        var source = reviewed(context, form);
        return source.assetId() == null
                ? images.recoverLegacyObject(context, source.sourceReference(), source.sourceHash(), form.requestId())
                : images.recoverLegacyImage(context, form.requestId(), source.assetId(), source.sourceHash());
    }

    private LegacyContentImageDTO reviewed(
            WorkspaceRequestContext context, LegacyContentImageArchiveForm form) {
        if (context == null || form == null || !Objects.equals(context.getWorkspaceId(), form.workspaceId())) {
            throw new BusinessException(Code.WORKSPACE_FORBIDDEN);
        }
        var snapshot = migration.preview(context, form.sourceContentItemId(), form.sourceBodyId());
        if ("cover".equals(form.mediaRole())) {
            var cover = snapshot.cover();
            if (!Objects.equals(snapshot.sourceHash(), form.expectedSourceHash()) || form.position() != 0
                    || cover == null || !cover.issue().isEmpty()
                    || !Objects.equals(cover.sourceHash(), form.expectedImageHash())) {
                throw new BusinessException(Code.CONTENT_REVISION_CONFLICT, "原封面已变化或无法归档，请重新审阅");
            }
            return cover;
        }
        if (!Objects.equals(snapshot.sourceHash(), form.expectedSourceHash())
                || form.position() < 0 || form.position() >= snapshot.images().size()) {
            throw new BusinessException(Code.CONTENT_REVISION_CONFLICT, "原图片组已变化，请重新读取并审阅");
        }
        var source = snapshot.images().get(form.position());
        if (!source.issue().isEmpty() || !Objects.equals(source.sourceHash(), form.expectedImageHash())) {
            throw new BusinessException(Code.CONTENT_REVISION_CONFLICT, "原图片不可归档或记录已变化，请重新审阅");
        }
        return source;
    }
}
