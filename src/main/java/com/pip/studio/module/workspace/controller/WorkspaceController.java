package com.pip.studio.module.workspace.controller;

import com.pip.studio.module.workspace.model.vo.WorkspaceMemberVO;
import com.pip.studio.module.workspace.model.vo.WorkspaceMemberMutationVO;
import com.pip.studio.module.workspace.model.vo.WorkspaceMemberListVO;
import com.pip.studio.module.workspace.model.form.WorkspaceMemberRoleUpdateForm;
import com.pip.studio.module.workspace.model.form.WorkspaceMemberRemoveForm;
import com.pip.studio.module.workspace.model.form.WorkspaceMemberListForm;
import com.pip.studio.module.workspace.model.form.WorkspaceMemberAddForm;
import com.pip.studio.module.user.service.CurrentUserContext;
import com.pip.studio.common.result.BaseResult;
import com.pip.studio.common.result.BaseResultFactory;
import com.pip.studio.module.workspace.service.WorkspaceService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.model.dto.WorkspaceMemberDetail;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * 工作空间接口。
 */
@Tag(name = "工作空间", description = "工作空间成员和权限边界接口")
@RestController
@RequestMapping("/workspace")
@RequiredArgsConstructor
public class WorkspaceController {

    private final CurrentUserContext currentUserContext;
    private final WorkspaceService workspaceApplicationService;

    /**
     * 查询工作空间成员列表。
     *
     * @param query 查询请求
     * @return 成员列表
     */
    @Operation(summary = "查询工作空间成员列表")
    @GetMapping("/getWorkspaceMemberList")
    public BaseResult<WorkspaceMemberListVO> getWorkspaceMemberList(@Valid WorkspaceMemberListForm query) {
        Long operatorUserId = requireCurrentUserId();
        List<WorkspaceMemberVO> records = workspaceApplicationService
                .listMemberDetails(query.getWorkspaceId(), operatorUserId)
                .stream()
                .map(this::toResponse)
                .toList();
        return BaseResultFactory.creatSuccessResult(WorkspaceMemberListVO.builder()
                .workspaceId(query.getWorkspaceId())
                .records(records)
                .build());
    }

    /**
     * 添加工作空间成员。
     *
     * @param request 添加成员请求
     * @return 成员变更结果
     */
    @Operation(summary = "添加工作空间成员")
    @PostMapping("/addWorkspaceMember")
    public BaseResult<WorkspaceMemberMutationVO> addWorkspaceMember(@RequestBody @Valid WorkspaceMemberAddForm request) {
        WorkspaceMemberDetail detail = workspaceApplicationService.addMember(context(request.getWorkspaceId()), request.getUserId(), request.getRole());
        return BaseResultFactory.creatSuccessResult(toMutationResponse(detail));
    }

    /**
     * 修改工作空间成员角色。
     *
     * @param request 修改角色请求
     * @return 成员变更结果
     */
    @Operation(summary = "修改工作空间成员角色")
    @PostMapping("/updateWorkspaceMemberRole")
    public BaseResult<WorkspaceMemberMutationVO> updateWorkspaceMemberRole(@RequestBody @Valid WorkspaceMemberRoleUpdateForm request) {
        WorkspaceMemberDetail detail = workspaceApplicationService.updateMemberRole(context(request.getWorkspaceId()), request.getUserId(), request.getRole());
        return BaseResultFactory.creatSuccessResult(toMutationResponse(detail));
    }

    /**
     * 移除工作空间成员。
     *
     * @param request 移除成员请求
     * @return 成员变更结果
     */
    @Operation(summary = "移除工作空间成员")
    @PostMapping("/removeWorkspaceMember")
    public BaseResult<WorkspaceMemberMutationVO> removeWorkspaceMember(@RequestBody @Valid WorkspaceMemberRemoveForm request) {
        WorkspaceMemberDetail detail = workspaceApplicationService.removeMember(context(request.getWorkspaceId()), request.getUserId());
        return BaseResultFactory.creatSuccessResult(toMutationResponse(detail));
    }

    private WorkspaceRequestContext context(Long workspaceId) {
        return WorkspaceRequestContext.builder()
                .workspaceId(workspaceId)
                .operatorUserId(requireCurrentUserId())
                .requestSource("web")
                .traceId(UUID.randomUUID().toString())
                .build();
    }

    private Long requireCurrentUserId() {
        return currentUserContext.currentUserId();
    }

    private WorkspaceMemberVO toResponse(WorkspaceMemberDetail detail) {
        return WorkspaceMemberVO.builder()
                .memberId(detail.getMemberId())
                .workspaceId(detail.getWorkspaceId())
                .userId(detail.getUserId())
                .userName(detail.getUserName())
                .role(detail.getRole())
                .status(detail.getStatus())
                .joinedTime(detail.getJoinedTime())
                .createTime(detail.getCreateTime())
                .updateTime(detail.getUpdateTime())
                .build();
    }

    private WorkspaceMemberMutationVO toMutationResponse(WorkspaceMemberDetail detail) {
        return WorkspaceMemberMutationVO.builder()
                .workspaceId(detail.getWorkspaceId())
                .memberId(detail.getMemberId())
                .userId(detail.getUserId())
                .role(detail.getRole())
                .status(detail.getStatus())
                .build();
    }
}
