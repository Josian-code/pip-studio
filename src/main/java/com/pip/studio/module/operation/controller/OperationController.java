package com.pip.studio.module.operation.controller;

import com.pip.studio.module.operation.model.vo.TopicScoreVO;
import com.pip.studio.module.operation.model.vo.TopicIdeaVO;
import com.pip.studio.module.operation.model.vo.OperatingBriefVO;
import com.pip.studio.module.operation.model.vo.GrowthGoalVO;
import com.pip.studio.module.operation.model.vo.ContentCalendarSlotVO;
import com.pip.studio.module.operation.model.form.TopicScoreCreateForm;
import com.pip.studio.module.operation.model.form.TopicIdeaCreateForm;
import com.pip.studio.module.operation.model.form.TopicIdeaCommandCreateForm;
import com.pip.studio.module.operation.model.form.OperatingBriefDetailForm;
import com.pip.studio.module.operation.model.form.OperatingBriefCreateForm;
import com.pip.studio.module.operation.model.form.GrowthGoalCreateForm;
import com.pip.studio.module.operation.model.form.ContentCalendarSlotCreateForm;
import com.pip.studio.module.user.service.CurrentUserContext;
import com.pip.studio.common.result.BaseResult;
import com.pip.studio.common.result.BaseResultFactory;
import com.pip.studio.module.execution.model.vo.CommandVO;
import com.pip.studio.module.operation.service.OperatingBriefService;
import com.pip.studio.module.operation.service.OperationPlanningService;
import com.pip.studio.module.workspace.service.WorkspaceContextService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * 运营上下文接口。
 */
@Tag(name = "Operation", description = "运营上下文和账号运营骨架接口")
@RestController
@RequestMapping("/operation")
@RequiredArgsConstructor
public class OperationController {

    private final CurrentUserContext currentUserContext;
    private final WorkspaceContextService workspaceContextResolver;
    private final OperatingBriefService operatingBriefApplicationService;
    private final OperationPlanningService operationPlanningApplicationService;

    /**
     * 创建运营上下文快照。
     *
     * @param request 创建请求
     * @return 快照响应
     */
    @Operation(summary = "创建运营上下文快照")
    @PostMapping("/createOperatingBriefSnapshot")
    public BaseResult<OperatingBriefVO> createOperatingBriefSnapshot(@RequestBody @Valid OperatingBriefCreateForm request) {
        return BaseResultFactory.creatSuccessResult(operatingBriefApplicationService.createSnapshotForContextResponse(
                context(request.getWorkspaceId(), request.getPlatformAccountId()),
                request.getSnapshotReason()
        ));
    }

    /**
     * 查询运营上下文快照。
     *
     * @param query 查询条件
     * @return 快照响应
     */
    @Operation(summary = "查询运营上下文快照")
    @GetMapping("/getOperatingBriefSnapshot")
    public BaseResult<OperatingBriefVO> getOperatingBriefSnapshot(@Valid OperatingBriefDetailForm query) {
        return BaseResultFactory.creatSuccessResult(operatingBriefApplicationService.getSnapshotResponse(
                query.getWorkspaceId(),
                query.getOperatingBriefSnapshotId(),
                requireCurrentUserId()
        ));
    }

    /**
     * 创建增长目标。
     *
     * @param request 创建请求
     * @return 增长目标响应
     */
    @Operation(summary = "创建增长目标")
    @PostMapping("/createGrowthGoal")
    public BaseResult<GrowthGoalVO> createGrowthGoal(@RequestBody @Valid GrowthGoalCreateForm request) {
        return BaseResultFactory.creatSuccessResult(operationPlanningApplicationService.createGrowthGoalResponse(
                context(request.getWorkspaceId(), request.getPlatformAccountId()),
                request
        ));
    }

    /**
     * 创建选题。
     *
     * @param request 创建请求
     * @return 选题响应
     */
    @Operation(summary = "创建选题")
    @PostMapping("/createTopicIdea")
    public BaseResult<TopicIdeaVO> createTopicIdea(@RequestBody @Valid TopicIdeaCreateForm request) {
        return BaseResultFactory.creatSuccessResult(operationPlanningApplicationService.createTopicIdeaResponse(
                context(request.getWorkspaceId(), request.getPlatformAccountId()),
                request
        ));
    }

    /**
     * 从选题创建文章或贴图 Command。
     *
     * @param request 创建请求
     * @return Command 响应
     */
    @Operation(summary = "从选题创建 Command")
    @PostMapping("/createTopicIdeaCommand")
    public BaseResult<CommandVO> createTopicIdeaCommand(@RequestBody @Valid TopicIdeaCommandCreateForm request) {
        return BaseResultFactory.creatSuccessResult(operationPlanningApplicationService.createCommandFromTopicIdeaResponse(
                context(request.getWorkspaceId(), request.getPlatformAccountId()),
                request
        ));
    }

    /**
     * 创建选题评分。
     *
     * @param request 创建请求
     * @return 选题评分响应
     */
    @Operation(summary = "创建选题评分")
    @PostMapping("/createTopicScore")
    public BaseResult<TopicScoreVO> createTopicScore(@RequestBody @Valid TopicScoreCreateForm request) {
        return BaseResultFactory.creatSuccessResult(operationPlanningApplicationService.createTopicScoreResponse(
                context(request.getWorkspaceId(), null),
                request
        ));
    }

    /**
     * 创建内容日历槽位。
     *
     * @param request 创建请求
     * @return 内容日历槽位响应
     */
    @Operation(summary = "创建内容日历槽位")
    @PostMapping("/createContentCalendarSlot")
    public BaseResult<ContentCalendarSlotVO> createContentCalendarSlot(@RequestBody @Valid ContentCalendarSlotCreateForm request) {
        return BaseResultFactory.creatSuccessResult(operationPlanningApplicationService.createContentCalendarSlotResponse(
                context(request.getWorkspaceId(), request.getPlatformAccountId()),
                request
        ));
    }

    private WorkspaceRequestContext context(Long workspaceId, Long platformAccountId) {
        WorkspaceRequestContext resolved = workspaceContextResolver.resolveCurrent("web");
        Long operatorUserId = requireCurrentUserId();
        return WorkspaceRequestContext.builder()
                .workspaceId(workspaceId)
                .operatorUserId(operatorUserId)
                .memberRole(resolved == null ? null : resolved.getMemberRole())
                .activePlatformAccountId(platformAccountId == null ? activePlatformAccountId(workspaceId, resolved) : platformAccountId)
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
