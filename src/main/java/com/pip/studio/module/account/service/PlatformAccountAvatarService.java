package com.pip.studio.module.account.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.material.service.MaterialImageInspectionService;
import com.pip.studio.module.material.service.MediaStorageService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.UUID;

/** 工作空间账号头像上传；上传和账号普通资料保存分开，保存资料时才写入头像引用。 */
@Service
@RequiredArgsConstructor
public class PlatformAccountAvatarService {
    private static final int MAX_AVATAR_BYTES = 2 * 1024 * 1024;
    private static final String RESOURCE = "platform_account";
    private static final String UPLOAD_ACTION = "account.record.avatar.upload";

    private final PlatformAccountIdentityService identities;
    private final WorkspaceService workspaces;
    private final MaterialImageInspectionService imageInspection;
    private final MediaStorageService mediaStorage;
    private final AuditLogService audit;

    /** 上传头像草稿，要求账号属于当前 Workspace；不修改账号元数据。 */
    public String upload(WorkspaceRequestContext context, Long accountId, MultipartFile file) {
        workspaces.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(), WorkspacePermissionEnum.ACCOUNT_MANAGE);
        var account = identities.snapshot(context, accountId);
        if (file == null || file.isEmpty() || file.getSize() > MAX_AVATAR_BYTES) {
            throw new BusinessException(Code.FILE_UPLOAD_INVALID, "头像须为不超过 2 MiB 的 PNG、JPEG 或 GIF 图片");
        }
        try (var input = file.getInputStream()) {
            byte[] bytes = input.readNBytes(MAX_AVATAR_BYTES + 1);
            if (bytes.length > MAX_AVATAR_BYTES) throw new BusinessException(Code.FILE_UPLOAD_INVALID);
            var image = imageInspection.inspect(bytes);
            var stored = mediaStorage.storeMediaBytes(context.getWorkspaceId(), "accountAvatar",
                    UUID.randomUUID() + "." + image.suffix(), bytes, image.contentType());
            if (stored.publicUrl() == null || stored.publicUrl().isBlank()) {
                throw new BusinessException(Code.OBJECT_STORAGE_UPLOAD_FAILED);
            }
            audit.recordWorkspaceAction(context, RESOURCE, account.id(), UPLOAD_ACTION, null, null,
                    JsonPayloads.objectNode().put("sizeBytes", bytes.length));
            return stored.publicUrl();
        } catch (IOException exception) {
            throw new BusinessException(Code.FILE_UPLOAD_INVALID);
        }
    }
}
