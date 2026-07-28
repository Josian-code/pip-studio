package com.pip.studio.module.execution.controller;

import com.pip.studio.module.execution.model.vo.CommandVO;
import com.pip.studio.module.execution.model.vo.CommandDetailVO;
import com.pip.studio.module.execution.model.form.CommandDetailForm;
import com.pip.studio.module.execution.model.form.CommandCreateForm;
import com.pip.studio.module.execution.model.form.CommandConfirmForm;
import com.pip.studio.module.user.service.CurrentUserContext;
import com.pip.studio.common.result.BaseResult;
import com.pip.studio.common.result.BaseResultFactory;
import com.pip.studio.module.execution.service.CommandService;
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
 * Command 统一入口接口。
 */
@Tag(name = "Command", description = "Command 统一入口和确认接口")
@RestController
@RequestMapping("/execution")
@RequiredArgsConstructor
public class CommandController {

    private final CurrentUserContext currentUserContext;
    private final CommandService commandApplicationService;
    private final WorkspaceContextService workspaceContextResolver;

    /**
     * 创建 Command。
     *
     * @param request 创建请求
     * @return Command 响应
     */
    @Operation(summary = "创建 Command")
    @PostMapping("/command/create")
    public BaseResult<CommandVO> createCommand(@RequestBody @Valid CommandCreateForm request) {
        return BaseResultFactory.creatSuccessResult(commandApplicationService.createCommandResponse(context(request.getWorkspaceId()), request));
    }

    /**
     * 查询 Command 详情。
     *
     * @param query 查询请求
     * @return Command 详情
     */
    @Operation(summary = "查询 Command 详情")
    @GetMapping("/command/detail")
    public BaseResult<CommandDetailVO> getCommandDetail(@Valid CommandDetailForm query) {
        return BaseResultFactory.creatSuccessResult(commandApplicationService.getCommandDetailResponse(query.getWorkspaceId(), query.getCommandId(), requireCurrentUserId()));
    }

    /**
     * 确认 Command。
     *
     * @param request 确认请求
     * @return Command 详情
     */
    @Operation(summary = "确认 Command")
    @PostMapping("/command/confirm")
    public BaseResult<CommandDetailVO> confirmCommand(@RequestBody @Valid CommandConfirmForm request) {
        return BaseResultFactory.creatSuccessResult(commandApplicationService.confirmCommandResponse(context(request.getWorkspaceId()), request));
    }

    /**
     * 取消 Command。
     *
     * @param request 取消请求
     * @return Command 详情
     */
    @Operation(summary = "取消 Command")
    @PostMapping("/command/cancel")
    public BaseResult<CommandDetailVO> cancelCommand(@RequestBody @Valid CommandConfirmForm request) {
        request.setDecision(CommandService.CONFIRMATION_REJECTED);
        return BaseResultFactory.creatSuccessResult(commandApplicationService.confirmCommandResponse(context(request.getWorkspaceId()), request));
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
