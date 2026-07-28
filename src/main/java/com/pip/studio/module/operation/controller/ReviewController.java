package com.pip.studio.module.operation.controller;

import com.pip.studio.module.operation.model.vo.ReviewInsightVO;
import com.pip.studio.module.operation.model.form.ReviewInsightCreateForm;
import com.pip.studio.module.user.service.CurrentUserContext;
import com.pip.studio.common.result.BaseResult;
import com.pip.studio.common.result.BaseResultFactory;
import com.pip.studio.module.operation.service.ReviewService;
import com.pip.studio.module.workspace.service.WorkspaceContextService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * 复盘洞察接口。
 */
@Tag(name = "Review", description = "复盘洞察接口")
@RestController
@RequestMapping("/operation")
@RequiredArgsConstructor
public class ReviewController {

    private final CurrentUserContext currentUserContext;
    private final WorkspaceContextService workspaceContextResolver;
    private final ReviewService reviewApplicationService;

    @Operation(summary = "创建复盘洞察")
    @PostMapping("/review/createReviewInsight")
    public BaseResult<ReviewInsightVO> createReviewInsight(@RequestBody @Valid ReviewInsightCreateForm request) {
        return BaseResultFactory.creatSuccessResult(reviewApplicationService.createReviewInsightResponse(context(request.getWorkspaceId()), request));
    }

    private WorkspaceRequestContext context(Long workspaceId) {
        WorkspaceRequestContext resolved = workspaceContextResolver.resolveCurrent("web");
        return WorkspaceRequestContext.builder()
                .workspaceId(workspaceId)
                .operatorUserId(requireCurrentUserId())
                .memberRole(resolved == null ? null : resolved.getMemberRole())
                .activePlatformAccountId(resolved == null || !workspaceId.equals(resolved.getWorkspaceId()) ? null : resolved.getActivePlatformAccountId())
                .requestSource("web")
                .traceId(UUID.randomUUID().toString())
                .build();
    }

    private Long requireCurrentUserId() {
        return currentUserContext.currentUserId();
    }
}
