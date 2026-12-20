package com.pip.studio.module.publish.service;

import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.module.account.model.dto.OperationAccountDTO;
import com.pip.studio.module.publish.mapper.PublishReceiptSummaryMapper;
import com.pip.studio.module.publish.model.dto.PublishReceiptDayDTO;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.List;

/** 发布模块提供只读回执统计，运营侧不直接读取发布包和发送尝试。 */
@Service
@RequiredArgsConstructor
public class PublishReceiptSummaryService {
    private final WorkspaceService workspaces;
    private final PublishReceiptSummaryMapper mapper;

    /** 只统计已授权的当前账号身份。回执数量不等于平台作品数，不触发平台查询或重试。 */
    public List<PublishReceiptDayDTO> daily(WorkspaceRequestContext ctx, List<OperationAccountDTO> accounts,
            LocalDate start, LocalDate end) {
        workspaces.requirePermission(ctx.getWorkspaceId(), ctx.getOperatorUserId(), WorkspacePermissionEnum.PUBLISH_READ);
        workspaces.requirePermission(ctx.getWorkspaceId(), ctx.getOperatorUserId(), WorkspacePermissionEnum.ACCOUNT_READ);
        return accounts.isEmpty() ? List.of() : mapper.daily(ctx.getWorkspaceId(), accounts, start, end);
    }
}
