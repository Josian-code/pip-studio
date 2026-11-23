package com.pip.studio.module.content.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.ContentCommandTypeEnum;
import com.pip.studio.common.enums.CreativeRecordKindEnum;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.content.entity.TbContentItem;
import com.pip.studio.module.content.mapper.TbContentItemMapper;
import com.pip.studio.module.content.mapper.TbCreativeBriefMapper;
import com.pip.studio.module.content.model.form.CreativeRecordDeleteForm;
import com.pip.studio.module.execution.service.CommandService;
import com.pip.studio.module.execution.service.JobService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 最近创作真实删除的 Owner；只软删可编辑头，保留不可变证据与发布历史。 */
@Service
@RequiredArgsConstructor
public class CreativeRecordDeleteService {
    /** 复用执行底座的事务锁，串行处理同一删除确认的网络重试。 */
    private static final String DELETE_LOCK = "creative-record-delete";
    private final TbCreativeBriefMapper briefs;
    private final TbContentItemMapper items;
    private final WorkspaceService workspaces;
    private final CommandService commands;
    private final JobService jobs;
    private final AuditLogService audit;

    /**
     * 删除用户确认的同空间作品或无作品草稿，并在同一事务内完成 Command 和审计。
     * @param context 当前空间与真实操作者
     * @param form 已确认的精确记录和读取时间；不允许复用其他记录的确认
     */
    @Transactional(rollbackFor = Exception.class)
    public void delete(WorkspaceRequestContext context, CreativeRecordDeleteForm form) {
        if (context == null || form == null || !Objects.equals(context.getWorkspaceId(), form.workspaceId()))
            throw new BusinessException(Code.WORKSPACE_FORBIDDEN);
        workspaces.requirePermission(context.getWorkspaceId(), context.getOperatorUserId(), WorkspacePermissionEnum.CONTENT_WRITE);
        var kind = CreativeRecordKindEnum.fromValue(form.kind());
        jobs.lockJobCreation(DELETE_LOCK, context.getWorkspaceId() + ":" + form.commandId());
        var command = commands.requireCommandRef(context.getWorkspaceId(), form.commandId());
        var intent = JsonPayloads.objectNode().put("kind", form.kind()).put("recordId", form.recordId().toString())
                .put("briefId", form.briefId().toString()).put("expectedUpdatedAt", form.expectedUpdatedAt());
        if (!Objects.equals(command.workspaceId(), context.getWorkspaceId())
                || !Objects.equals(command.operatorUserId(), context.getOperatorUserId())
                || !ContentCommandTypeEnum.DELETE_RECORD.getValue().equals(command.commandType())
                || !Boolean.TRUE.equals(command.requiresConfirmation()) || command.confirmedTime() == null
                || !Objects.equals(JsonPayloads.parseJson(command.requestJson()), intent))
            throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        if (CommandService.STATUS_SUCCEEDED.equals(command.status())) return;
        if (!CommandService.STATUS_APPROVED.equals(command.status())) throw new BusinessException(Code.COMMAND_STATUS_INVALID);

        var brief = briefs.lockDraft(context.getWorkspaceId(), form.briefId());
        if (brief == null || !Objects.equals(brief.getSchemaVersion(), ContentDocumentService.SCHEMA_VERSION))
            throw new BusinessException(Code.CREATIVE_BRIEF_NOT_FOUND);
        TbContentItem item = null;
        if (kind == CreativeRecordKindEnum.WORK) {
            item = items.lockRevisionHead(context.getWorkspaceId(), form.recordId());
            if (item == null || !Objects.equals(item.getBriefId(), brief.getId())
                    || !Objects.equals(item.getRevisionSchemaVersion(), ContentDocumentService.SCHEMA_VERSION))
                throw new BusinessException(Code.CONTENT_REVISION_NOT_FOUND);
        } else if (!Objects.equals(form.recordId(), brief.getId())) {
            throw new BusinessException(Code.CREATIVE_BRIEF_NOT_FOUND);
        }
        requireUnchanged(item == null ? brief.getUpdateTime() : item.getUpdateTime(), form.expectedUpdatedAt());
        if (jobs.hasActiveCreativeRecordJobs(context, brief.getId(), item == null ? null : item.getId()))
            throw new BusinessException(Code.TASK_STATUS_INVALID, "这条创作还有执行中的任务，请先取消或等待完成后再删除");
        long otherWorks = items.selectCount(Wrappers.<TbContentItem>lambdaQuery()
                .eq(TbContentItem::getWorkspaceId, context.getWorkspaceId()).eq(TbContentItem::getBriefId, brief.getId())
                .ne(item != null, TbContentItem::getId, form.recordId()));
        if (item == null && otherWorks > 0)
            throw new BusinessException(Code.CONTENT_REVISION_CONFLICT, "这份草稿已有作品，请先删除对应作品");
        if (item != null && items.deleteCreativeRecord(context.getWorkspaceId(), item.getId(), context.getOperatorUserId()) != 1)
            throw new BusinessException(Code.CONTENT_REVISION_CONFLICT);
        // 仍有复制作品时保留共享 Brief，最后一个作品删除后不再以草稿入口重新出现。
        if (otherWorks == 0 && briefs.deleteCreativeRecord(context.getWorkspaceId(), brief.getId(), context.getOperatorUserId()) != 1)
            throw new BusinessException(Code.CREATIVE_BRIEF_VERSION_CONFLICT);
        audit.recordWorkspaceAction(context, kind == CreativeRecordKindEnum.WORK ? "content_item" : "creative_brief",
                form.recordId(), ContentCommandTypeEnum.DELETE_RECORD.getValue(), "", "deleted", intent);
        commands.completeConfirmedAction(context, form.commandId(), intent);
    }

    private void requireUnchanged(LocalDateTime actual, String expected) {
        try {
            if (!Objects.equals(actual, LocalDateTime.parse(expected)))
                throw new BusinessException(Code.CONTENT_REVISION_CONFLICT, "创作内容已更新，请重新读取后再确认删除");
        } catch (DateTimeParseException | NullPointerException error) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
    }
}
