package com.pip.studio.module.execution.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.JobCompletionStatusEnum;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.execution.model.dto.JobExecutionLeaseDTO;
import com.pip.studio.module.execution.model.dto.JobRefDTO;
import com.pip.studio.module.execution.model.form.CommandCreateForm;
import com.pip.studio.module.execution.model.form.JobCreateForm;
import com.pip.studio.module.operation.service.OperationReportService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceContextService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.Objects;

/** 运营报表导入任务。持久化引用只含摘要与计数，文件内容及预览令牌不进入任务中心。 */
@Service
@RequiredArgsConstructor
@Slf4j
public class OperationImportJobService implements JobQueueTaskHandler {
    static final String TYPE = "operation_report_import";
    static final String COMMAND = "operation.report.import";
    static final String PREFIX = "operation-import:";
    private static final String WORKER = "operation-report-worker";
    private static final int TIMEOUT = 300;

    private final CommandService commands;
    private final JobService jobs;
    private final JobCenterService center;
    private final WorkspaceContextService contexts;
    private final ObjectProvider<OperationReportService> reports;
    private final TransactionTemplate transaction;

    /** 服务端验证预览后以其摘要为幂等键，重复确认返回原始任务。 */
    @Transactional(rollbackFor = Exception.class)
    public JobRefDTO submit(WorkspaceRequestContext ctx, Long accountId, String digest, int count) {
        var key = PREFIX + digest;
        var input = JsonPayloads.objectNode().put("rowCount", count).toString();
        var command = new CommandCreateForm();
        command.setWorkspaceId(ctx.getWorkspaceId());
        command.setActivePlatformAccountId(accountId);
        command.setCommandType(COMMAND);
        command.setIdempotencyKey(key);
        command.setRequestJson(input);
        var ref = commands.createCommandRef(ctx, command);
        var form = new JobCreateForm();
        form.setWorkspaceId(ctx.getWorkspaceId());
        form.setCommandId(ref.commandId());
        form.setAccountId(accountId);
        form.setJobType(TYPE);
        form.setJobKey(key);
        form.setInputJson(input);
        form.setTimeoutSeconds(TIMEOUT);
        form.setMaxAttempts(2);
        form.setMessage("等待导入 " + count + " 行运营数据");
        var job = jobs.createJobRef(ctx, form);
        if (!Objects.equals(ref.commandId(), job.commandId()) || !Objects.equals(accountId, job.accountId())
                || !TYPE.equals(job.type())) throw new BusinessException(Code.COMMAND_STATUS_INVALID);
        return job;
    }

    /** 仅供原操作者在原空间读取无报表内容的任务摘要。 */
    public JobRefDTO status(WorkspaceRequestContext ctx, Long id) {
        var job = jobs.findJobRef(id);
        if (job == null || !TYPE.equals(job.type()) || !ctx.getWorkspaceId().equals(job.workspaceId())
                || !ctx.getOperatorUserId().equals(job.userId())) throw new BusinessException(Code.TASK_NOT_FOUND);
        return job;
    }

    @Override
    public List<String> supportedTaskTypes() { return List.of(TYPE); }

    @Override
    public boolean handleQueuedJob(Long id) {
        var task = center.claimQueuedJobById(id, supportedTaskTypes(), WORKER, "正在核对运营数据", TIMEOUT, true);
        if (task == null) return false;
        var lease = new JobExecutionLeaseDTO(id, task.getWorkspaceId(), task.getCommandId(), task.getUserId(),
                task.getAccountId(), TYPE, WORKER, task.getExecutionToken(), task.getTraceId());
        try {
            transaction.executeWithoutResult(tx -> {
                var job = jobs.requireExecutionLease(lease, false);
                var ctx = contexts.resolveExecution(lease.workspaceId(), lease.operatorUserId(), COMMAND,
                        lease.traceId(), WorkspacePermissionEnum.OPERATION_WRITE);
                var result = reports.getObject().execute(ctx, job.accountId(), job.jobKey().substring(PREFIX.length()), id);
                var output = JsonPayloads.objectNode().put("count", result.count()).put("sourceId", result.sourceId());
                var finished = jobs.finishLeasedJob(lease, JobCompletionStatusEnum.COMPLETED, output,
                        "已导入 " + result.count() + " 条运营记录");
                jobs.addJobArtifactRef(finished, "operation_import_summary", "运营报表导入结果",
                        output, JsonPayloads.objectNode(), "active");
                commands.settleReportJob(task, finished.status());
            });
        } catch (RuntimeException ex) {
            var reason = failure(ex);
            log.warn("运营报表任务未提交，jobId={}, reason={}, type={}", id, reason, ex.getClass().getSimpleName());
            transaction.executeWithoutResult(tx -> {
                var terminal = reason == Code.JOB_CANCELED ? JobCompletionStatusEnum.CANCELED : JobCompletionStatusEnum.FAILED;
                var finished = jobs.finishLeasedJob(lease, terminal, JsonPayloads.objectNode().put("code", reason.getCode()),
                        reason.getMessage());
                commands.settleReportJob(task, finished.status());
            });
        }
        return true;
    }

    private Code failure(RuntimeException ex) {
        if (ex instanceof BusinessException error) {
            for (Code code : List.of(Code.ANALYTICS_CONFLICT, Code.ANALYTICS_PREVIEW_EXPIRED,
                    Code.JOB_CANCELED, Code.ACCESS_DENIED, Code.PLATFORM_ACCOUNT_NOT_FOUND)) {
                if (Objects.equals(error.getCodeInt(), code.getCode())) return code;
            }
        }
        return Code.ANALYTICS_IMPORT_FAILED;
    }
}
