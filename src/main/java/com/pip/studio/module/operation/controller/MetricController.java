package com.pip.studio.module.operation.controller;

import com.pip.studio.module.operation.model.vo.MetricSourceVO;
import com.pip.studio.module.operation.model.vo.AttributionLinkVO;
import com.pip.studio.module.operation.model.form.MetricSourceCreateForm;
import com.pip.studio.module.operation.model.form.AttributionLinkCreateForm;
import com.pip.studio.module.user.service.CurrentUserContext;
import com.pip.studio.common.result.BaseResult;
import com.pip.studio.common.result.BaseResultFactory;
import com.pip.studio.module.operation.service.MetricService;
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
 * 指标来源和归因链路接口。
 */
@Tag(name = "Metric", description = "指标来源和归因链路接口")
@RestController
@RequestMapping("/operation")
@RequiredArgsConstructor
public class MetricController {

    private final CurrentUserContext currentUserContext;
    private final WorkspaceContextService workspaceContextResolver;
    private final MetricService metricApplicationService;

    @Operation(summary = "创建指标来源")
    @PostMapping("/metric/createMetricSource")
    public BaseResult<MetricSourceVO> createMetricSource(@RequestBody @Valid MetricSourceCreateForm request) {
        return BaseResultFactory.creatSuccessResult(metricApplicationService.createMetricSourceResponse(context(request.getWorkspaceId()), request));
    }

    @Operation(summary = "创建归因链路")
    @PostMapping("/metric/createAttributionLink")
    public BaseResult<AttributionLinkVO> createAttributionLink(@RequestBody @Valid AttributionLinkCreateForm request) {
        return BaseResultFactory.creatSuccessResult(metricApplicationService.createAttributionLinkResponse(context(request.getWorkspaceId()), request));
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
