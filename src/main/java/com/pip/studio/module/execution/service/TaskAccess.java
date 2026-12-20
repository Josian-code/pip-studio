package com.pip.studio.module.execution.service;

import com.pip.studio.common.enums.AccountJobTypeEnum;
import com.pip.studio.common.enums.BudgetedGenerationTypeEnum;
import com.pip.studio.common.enums.ContentJobTypeEnum;
import com.pip.studio.common.enums.HotspotJobTypeEnum;
import com.pip.studio.common.enums.LegacyPublishJobTypeEnum;
import com.pip.studio.common.enums.PublishJobTypeEnum;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.module.execution.entity.TbJob;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;

import java.util.List;
import java.util.stream.Stream;

/** 任务入口、列表、事件与详情共用的业务类型和权限。执行队列仍由原调度器独立维护。 */
final class TaskAccess {
    /** 可由本人回看的根任务，排除执行器内部步骤。 */
    private static final List<String> VISIBLE = Stream.concat(Stream.of(
            OperationImportJobService.TYPE, JobService.ASSISTANT_JOB, BudgetedGenerationTypeEnum.ASSISTANT_CHAT.getValue(), "article_generate",
            LegacyPublishJobTypeEnum.ARTICLE.getValue(), LegacyPublishJobTypeEnum.STICKER.getValue(),
            PublishJobTypeEnum.PLAN_TARGET_DELIVER.getValue(), AccountJobTypeEnum.CONNECTION.getValue(),
            ContentJobTypeEnum.SOURCE_RESOLVE.getValue(), ContentJobTypeEnum.ARTICLE_GENERATE.getValue(),
            ContentJobTypeEnum.IMAGE_GENERATE.getValue(), BudgetedGenerationTypeEnum.REPLICA_ANALYSIS.getValue(),
            BudgetedGenerationTypeEnum.ARTICLE_EDIT.getValue(), BudgetedGenerationTypeEnum.WORKBENCH_REVIEW.getValue(),
            BudgetedGenerationTypeEnum.IMAGE_EDIT.getValue(), BudgetedGenerationTypeEnum.HOTSPOT_EXPANSION.getValue()),
            HotspotJobTypeEnum.userVisibleValues().stream()).distinct().toList();

    private TaskAccess() {}

    static List<String> visibleTypes(WorkspaceRequestContext context, String category) {
        return VISIBLE.stream().filter(type -> context.hasPermission(read(type).getValue()))
                .filter(type -> category == null || category(type).equals(category)).toList();
    }

    /** 与任务列表相同，只展示可见根任务和由用户主动重试产生的 Job。 */
    static boolean visibleRoot(TbJob job) {
        return job.getType() != null && VISIBLE.contains(job.getType())
                && (job.getParentJobId() == null || job.getJobKey() != null && job.getJobKey().startsWith("task.retry:"));
    }

    static String category(String type) {
        if (PublishJobTypeEnum.isPublishJob(type) || LegacyPublishJobTypeEnum.contains(type)) return "publish";
        if (AccountJobTypeEnum.isAccountJob(type)) return "account";
        if (OperationImportJobService.TYPE.equals(type)) return "operation";
        if (JobService.isAssistantJob(type)) return "assistant";
        if (HotspotJobTypeEnum.isHotspotJobType(type) || BudgetedGenerationTypeEnum.isInspirationExpansionJob(type))
            return "inspiration";
        if (ContentJobTypeEnum.isSourceResolution(type)) return "source";
        if (ContentJobTypeEnum.isImageStepJob(type)) return "image";
        return "article";
    }

    static WorkspacePermissionEnum read(String type) {
        return switch (category(type)) {
            case "publish" -> WorkspacePermissionEnum.PUBLISH_READ;
            case "operation" -> WorkspacePermissionEnum.OPERATION_READ;
            case "account" -> WorkspacePermissionEnum.ACCOUNT_READ;
            default -> WorkspacePermissionEnum.CONTENT_READ;
        };
    }

    static WorkspacePermissionEnum write(String type) {
        return switch (category(type)) {
            case "publish" -> WorkspacePermissionEnum.PUBLISH_WRITE;
            case "operation" -> WorkspacePermissionEnum.OPERATION_WRITE;
            case "account" -> WorkspacePermissionEnum.ACCOUNT_MANAGE;
            default -> WorkspacePermissionEnum.CONTENT_WRITE;
        };
    }
}
