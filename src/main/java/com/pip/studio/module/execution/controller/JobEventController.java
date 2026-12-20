package com.pip.studio.module.execution.controller;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.execution.service.JobEventStreamService;
import com.pip.studio.module.user.model.dto.CurrentUserIdentity;
import com.pip.studio.module.user.service.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * 任务事件接口，负责任务中心 Server-Sent Events 推送。
 */
@Tag(name = "任务事件", description = "任务中心实时事件接口")
@RestController
@RequestMapping("/execution")
@RequiredArgsConstructor
public class JobEventController {

    private final UserService userService;
    private final JobEventStreamService jobEventStreamService;

    /**
     * 推送当前用户任务列表变化。
     *
     * @param session  当前 HTTP 会话
     * @param response 当前 HTTP 响应
     * @return SSE 连接
     */
    @Operation(summary = "推送当前用户任务列表变化")
    @GetMapping("/job/listEvents")
    public SseEmitter tasks(HttpSession session, HttpServletResponse response) {
        CurrentUserIdentity user = userService.currentUserIdentity(session);
        return jobEventStreamService.tasks(user.userId(), user.role());
    }

    /**
     * 推送指定任务详情变化。
     *
     * @param taskId   任务 ID
     * @param session  当前 HTTP 会话
     * @param response 当前 HTTP 响应
     * @return SSE 连接；任务不存在时抛出业务错误码
     */
    @Operation(summary = "推送指定任务详情变化")
    @GetMapping("/job/events")
    public SseEmitter jobDetail(
            @RequestParam("jobId") Long jobId,
            @RequestParam(required = false) Long lastEventSeq,
            @RequestParam(required = false) Long workspaceId,
            HttpSession session,
            HttpServletResponse response
    ) {
        CurrentUserIdentity user = userService.currentUserIdentity(session);
        SseEmitter emitter = jobEventStreamService.jobDetail(user.userId(), user.role(), jobId, lastEventSeq, workspaceId);
        if (emitter == null) {
            throw new BusinessException(Code.TASK_NOT_FOUND);
        }
        return emitter;
    }

}
