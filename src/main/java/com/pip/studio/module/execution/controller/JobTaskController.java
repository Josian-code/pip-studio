package com.pip.studio.module.execution.controller;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.result.BaseResult;
import com.pip.studio.common.result.BaseResultFactory;
import com.pip.studio.module.execution.model.vo.JobTaskActionVO;
import com.pip.studio.module.execution.model.vo.JobTaskDetailVO;
import com.pip.studio.module.execution.model.vo.JobTaskListVO;
import com.pip.studio.module.execution.model.vo.TaskOverviewVO;
import com.pip.studio.module.execution.model.vo.WorkspaceTaskPageVO;
import com.pip.studio.module.execution.model.vo.WorkspaceTaskVO;
import com.pip.studio.module.execution.service.JobCenterService;
import com.pip.studio.module.execution.service.TaskFeedService;
import com.pip.studio.module.user.model.dto.CurrentUserIdentity;
import com.pip.studio.module.user.service.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Job 任务中心接口，负责列表、详情、取消和重试动作。
 */
@Tag(name = "Job 任务中心", description = "Job 任务列表、详情和动作接口")
@RestController
@RequestMapping("/execution")
@RequiredArgsConstructor
public class JobTaskController {

    private final UserService userService;
    private final JobCenterService jobCenterService;
    private final TaskFeedService taskFeedService;

    /** 当前工作空间的个人任务速览。since 只用于本次前台会话的提醒。 */
    @Operation(summary = "查询我的任务速览")
    @GetMapping("/job/overview")
    public BaseResult<TaskOverviewVO> overview(@RequestParam Long workspaceId,
            @RequestParam(required = false) String since, HttpSession session) {
        return BaseResultFactory.creatSuccessResult(
                taskFeedService.overview(workspaceId, requireUser(session).userId(), since));
    }

    /** 显式空间参数使用有界分组契约；保留无参列表和原 SSE 类型。 */
    @Operation(summary = "分页查询我的任务组")
    @GetMapping(value = "/job/list", params = "workspaceId")
    public BaseResult<WorkspaceTaskPageVO> page(@RequestParam Long workspaceId,
            @RequestParam(required = false) String bucket, @RequestParam(required = false) String category,
            @RequestParam(required = false) String keyword, @RequestParam(required = false) Long cursor,
            @RequestParam(required = false) Integer limit, HttpSession session) {
        return BaseResultFactory.creatSuccessResult(taskFeedService.page(workspaceId, requireUser(session).userId(),
                bucket, category, keyword, cursor, limit));
    }

    /** 通过任一目标的 Job 标识读取原任务组，包含最新核对结果。 */
    @Operation(summary = "读取任务组与下一步操作")
    @GetMapping("/job/group")
    public BaseResult<WorkspaceTaskVO> group(@RequestParam Long workspaceId, @RequestParam Long jobId,
                                             HttpSession session) {
        return BaseResultFactory.creatSuccessResult(
                taskFeedService.group(workspaceId, requireUser(session).userId(), jobId));
    }

    /** 仅忽略本人指定的这一版普通失败，不能改变执行和核对状态。 */
    @Operation(summary = "不再提醒本次失败")
    @PostMapping("/job/dismiss")
    public BaseResult<Boolean> dismiss(@RequestParam Long workspaceId, @RequestParam Long jobId,
                                       @RequestParam String version, HttpSession session) {
        return BaseResultFactory.creatSuccessResult(
                taskFeedService.dismiss(workspaceId, requireUser(session).userId(), jobId, version));
    }

    /**
     * 查询当前用户 Job 任务列表。
     *
     * @param session 当前 HTTP 会话
     * @return 任务列表响应
     */
    @Operation(summary = "查询当前用户 Job 任务列表")
    @GetMapping(value = "/job/list", params = "!workspaceId")
    public BaseResult<JobTaskListVO> getJobTaskList(HttpSession session) {
        CurrentUserIdentity user = requireUser(session);
        return BaseResultFactory.creatSuccessResult(jobCenterService.tasks(user.userId(), user.role()));
    }

    /**
     * 查询 Job 任务详情。
     *
     * @param jobId   任务 ID
     * @param session 当前 HTTP 会话
     * @return 任务详情响应
     */
    @Operation(summary = "查询 Job 任务详情")
    @GetMapping("/job/detail")
    public BaseResult<JobTaskDetailVO> getJobTaskDetail(@RequestParam("jobId") Long jobId,
            @RequestParam(required = false) Long workspaceId, HttpSession session) {
        CurrentUserIdentity user = requireUser(session);
        return BaseResultFactory.creatSuccessResult(actionDetailResponse(jobCenterService.jobDetailTyped(user.userId(), user.role(), jobId, workspaceId)));
    }

    /**
     * 请求取消 Job 任务。
     *
     * @param jobId   任务 ID
     * @param session 当前 HTTP 会话
     * @return 取消动作响应
     */
    @Operation(summary = "请求取消 Job 任务")
    @PostMapping("/job/cancel")
    public BaseResult<JobTaskActionVO> cancelJobTask(@RequestParam("jobId") Long jobId,
            @RequestParam(required = false) Long workspaceId, HttpSession session) {
        CurrentUserIdentity user = requireUser(session);
        return BaseResultFactory.creatSuccessResult(actionResponse(
                jobCenterService.cancelJobTyped(user.userId(), user.role(), jobId, workspaceId)));
    }

    /**
     * 提交 Job 任务重试。
     *
     * @param jobId   任务 ID
     * @param session 当前 HTTP 会话
     * @return 重试动作响应
     */
    @Operation(summary = "提交 Job 任务重试")
    @PostMapping("/job/retry")
    public BaseResult<JobTaskActionVO> retryJobTask(@RequestParam("jobId") Long jobId,
            @RequestParam(required = false) Long workspaceId, HttpSession session) {
        CurrentUserIdentity user = requireUser(session);
        return BaseResultFactory.creatSuccessResult(actionResponse(
                jobCenterService.retryJobTyped(user.userId(), user.role(), jobId, workspaceId)));
    }

    private CurrentUserIdentity requireUser(HttpSession session) {
        CurrentUserIdentity user = userService.currentUserIdentity(session);
        return user;
    }

    private JobTaskDetailVO actionDetailResponse(JobCenterService.JobResult<JobTaskDetailVO> result) {
        if (result.success()) {
            return result.data();
        }
        throwActionError(result);
        return null;
    }

    private JobTaskActionVO actionResponse(JobCenterService.JobResult<JobTaskActionVO> result) {
        if (result.success()) {
            return result.data();
        }
        throwActionError(result);
        return null;
    }

    private void throwActionError(JobCenterService.JobResult<?> result) {
        throw new BusinessException(result.code() == null ? Code.STATUS_ERROR : result.code());
    }
}
