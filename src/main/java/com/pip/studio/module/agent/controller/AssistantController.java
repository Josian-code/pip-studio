package com.pip.studio.module.agent.controller;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.result.BaseResult;
import com.pip.studio.common.result.BaseResultFactory;
import com.pip.studio.module.agent.model.form.AssistantHistoryForm;
import com.pip.studio.module.agent.model.form.AssistantSessionForm;
import com.pip.studio.module.agent.model.form.AssistantStreamForm;
import com.pip.studio.module.agent.model.vo.AssistantClearVO;
import com.pip.studio.module.agent.model.vo.AssistantHistoryItemVO;
import com.pip.studio.module.agent.model.vo.AssistantHistoryVO;
import com.pip.studio.module.agent.model.vo.AssistantProvidersVO;
import com.pip.studio.module.agent.model.vo.AssistantQuoteVO;
import com.pip.studio.module.agent.model.vo.AssistantSessionVO;
import com.pip.studio.module.agent.model.vo.AssistantSessionsVO;
import com.pip.studio.module.agent.service.AgentService;
import com.pip.studio.module.agent.service.AssistantService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceContextService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

/** 首页与工作台侧栏共享的成员助手。异步响应只接收已解析的身份和发送快照。 */
@Tag(name = "智能助手")
@RestController
@RequestMapping("/agent/assistant")
@RequiredArgsConstructor
public class AssistantController {
    private final WorkspaceContextService contexts;
    private final AgentService sessions;
    private final AssistantService assistant;

    private WorkspaceRequestContext current(Long workspaceId) {
        var ctx = contexts.resolveCurrent(workspaceId, "assistant");
        if (!ctx.hasPermission(WorkspacePermissionEnum.CONTENT_READ.getValue()))
            throw new BusinessException(Code.WORKSPACE_FORBIDDEN);
        return ctx;
    }

    @Operation(summary = "查询本人在当前空间的会话和个人默认执行器")
    @GetMapping("/sessions")
    public BaseResult<AssistantSessionsVO> sessions(@RequestParam Long workspaceId,
            @RequestParam(defaultValue = "0") int offset) {
        return BaseResultFactory.creatSuccessResult(sessions.list(current(workspaceId), offset));
    }

    @Operation(summary = "按请求标识幂等新建会话")
    @PostMapping("/session/create")
    public BaseResult<AssistantSessionVO> create(@RequestBody AssistantSessionForm form) {
        return BaseResultFactory.creatSuccessResult(sessions.create(current(form.workspaceId()), form.requestId()));
    }

    @Operation(summary = "保存本会话或本人的默认执行器")
    @PostMapping("/preference/save")
    public BaseResult<AssistantSessionVO> prefer(@RequestBody AssistantSessionForm form) {
        return BaseResultFactory.creatSuccessResult(assistant.prefer(current(form.workspaceId()), form));
    }

    @Operation(summary = "查询平台模型和本人电脑的执行器状态")
    @GetMapping("/providers")
    public BaseResult<AssistantProvidersVO> providers(@RequestParam Long workspaceId) {
        return BaseResultFactory.creatSuccessResult(assistant.providers(current(workspaceId)));
    }

    @Operation(summary = "查询助手历史")
    @GetMapping("/history")
    public BaseResult<AssistantHistoryVO> history(@ModelAttribute AssistantHistoryForm form) {
        return BaseResultFactory.creatSuccessResult(assistant.historyPayload(current(form.getWorkspaceId()), form));
    }

    @Operation(summary = "按原请求查询轮次和最终结果")
    @GetMapping("/turn/detail")
    public BaseResult<AssistantHistoryItemVO> detail(@RequestParam Long workspaceId, @RequestParam String requestId) {
        return BaseResultFactory.creatSuccessResult(assistant.detail(current(workspaceId), requestId));
    }

    @Operation(summary = "停止原请求")
    @PostMapping("/stop")
    public BaseResult<AssistantHistoryItemVO> stop(@RequestBody AssistantSessionForm form) {
        return BaseResultFactory.creatSuccessResult(assistant.stop(current(form.workspaceId()), form.requestId()));
    }

    @Operation(summary = "清除本人明确选择的一段对话")
    @PostMapping("/clear")
    public BaseResult<AssistantClearVO> clear(@RequestBody AssistantSessionForm form) {
        if (form.workspaceId() == null || form.sessionId() == null) throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        return BaseResultFactory.creatSuccessResult(assistant.clearPayload(current(form.workspaceId()), form.sessionId()));
    }

    @Operation(summary = "核对平台助手本轮文字、模型与费用上限，不调用模型")
    @PostMapping("/quote")
    public BaseResult<AssistantQuoteVO> quote(@RequestBody AssistantStreamForm form) {
        return BaseResultFactory.creatSuccessResult(assistant.quote(current(form.getWorkspaceId()), form.toExecutionPayload()));
    }

    @Operation(summary = "输出助手事件流")
    @PostMapping(value = "/stream", consumes = "application/json", produces = "application/x-ndjson")
    public StreamingResponseBody stream(@RequestBody AssistantStreamForm form) {
        var ctx = current(form.getWorkspaceId());
        var payload = form.toExecutionPayload();
        return stream -> assistant.writeAssistantEvents(ctx, payload, stream);
    }
}
