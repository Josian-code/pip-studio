package com.pip.studio.module.execution.controller;

import com.pip.studio.module.execution.model.vo.JobVO;
import com.pip.studio.module.execution.model.vo.JobEventVO;
import com.pip.studio.module.execution.model.vo.JobDetailVO;
import com.pip.studio.module.execution.model.vo.JobArtifactVO;
import com.pip.studio.module.execution.model.form.JobEventAppendForm;
import com.pip.studio.module.execution.model.form.JobDetailForm;
import com.pip.studio.module.execution.model.form.JobCreateForm;
import com.pip.studio.module.execution.model.form.JobArtifactAddForm;
import com.pip.studio.module.user.service.CurrentUserContext;
import com.pip.studio.common.result.BaseResult;
import com.pip.studio.common.result.BaseResultFactory;
import com.pip.studio.module.execution.service.JobService;
import com.pip.studio.module.workspace.service.WorkspaceContextService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * Job 执行底座接口。
 */
@Tag(name = "Job", description = "Job 兼容任务、事件和产物接口")
@RestController
@RequestMapping("/execution")
@RequiredArgsConstructor
public class JobController {

    private final CurrentUserContext currentUserContext;
    private final JobService jobApplicationService;
    private final WorkspaceContextService workspaceContextResolver;

    /**
     * 创建 Job。
     *
     * @param request 创建请求
     * @return Job 响应
     */
    @Operation(summary = "创建 Job")
    @PostMapping("/job/create")
    public BaseResult<JobVO> createJob(@RequestBody @Valid JobCreateForm request) {
        return BaseResultFactory.creatSuccessResult(jobApplicationService.createJobResponse(context(request.getWorkspaceId()), request));
    }

    /**
     * 追加 Job 事件。
     *
     * @param request 事件请求
     * @return 事件响应
     */
    @Operation(summary = "追加 Job 事件")
    @PostMapping("/job/event/append")
    public BaseResult<JobEventVO> appendJobEvent(@RequestBody @Valid JobEventAppendForm request) {
        return BaseResultFactory.creatSuccessResult(jobApplicationService.appendEventResponse(context(request.getWorkspaceId()), request));
    }

    /**
     * 添加 Job 产物。
     *
     * @param request 产物请求
     * @return 产物响应
     */
    @Operation(summary = "添加 Job 产物")
    @PostMapping("/job/artifact/add")
    public BaseResult<JobArtifactVO> addJobArtifact(@RequestBody @Valid JobArtifactAddForm request) {
        return BaseResultFactory.creatSuccessResult(jobApplicationService.addArtifactResponse(context(request.getWorkspaceId()), request));
    }

    /**
     * 查询 Job 详情。
     *
     * @param query 查询请求
     * @return Job 详情
     */
    @Operation(summary = "查询 Job 详情")
    @GetMapping("/job/fact/detail")
    public BaseResult<JobDetailVO> getJobDetail(@Valid JobDetailForm query) {
        return BaseResultFactory.creatSuccessResult(jobApplicationService.getJobDetailResponse(query.getWorkspaceId(), query.getJobId(), requireCurrentUserId()));
    }

    private WorkspaceRequestContext context(Long workspaceId) {
        WorkspaceRequestContext resolved = workspaceContextResolver.resolveCurrent("web");
        Long operatorUserId = requireCurrentUserId();
        return WorkspaceRequestContext.builder()
                .workspaceId(workspaceId)
                .operatorUserId(operatorUserId)
                .memberRole(resolved == null ? null : resolved.getMemberRole())
                .activePlatformAccountId(activePlatformAccountId(workspaceId, resolved))
                .requestSource("web")
                .traceId(UUID.randomUUID().toString())
                .build();
    }

    private Long activePlatformAccountId(Long workspaceId, WorkspaceRequestContext resolved) {
        if (resolved == null || resolved.getWorkspaceId() == null || !resolved.getWorkspaceId().equals(workspaceId)) {
            return null;
        }
        return resolved.getActivePlatformAccountId();
    }

    private Long requireCurrentUserId() {
        return currentUserContext.currentUserId();
    }
}
