package com.pip.studio.module.account.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.account.mapper.OperationAccountMapper;
import com.pip.studio.module.account.model.dto.OperationAccountDTO;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/** 运营统计仅使用已授权的账号范围，写入时锁定实际身份。 */
@Service
@RequiredArgsConstructor
public class OperationAccountService {
    private final WorkspaceService workspaces;
    private final OperationAccountMapper accounts;

    /** 读取指定空间的有效账号范围，传入账号 ID 时须仍属于该空间。 */
    public List<OperationAccountDTO> visible(WorkspaceRequestContext ctx, Long accountId) {
        workspaces.requirePermission(ctx.getWorkspaceId(), ctx.getOperatorUserId(), WorkspacePermissionEnum.ACCOUNT_READ);
        var rows = accounts.identities(ctx.getWorkspaceId(), accountId, false);
        if (accountId != null && rows.isEmpty()) throw new BusinessException(Code.PLATFORM_ACCOUNT_NOT_FOUND);
        return rows;
    }

    /** 写入前按账号行串行化报表修订。调用者提供原空间与明确目标，返回当前身份版本。 */
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public OperationAccountDTO lock(WorkspaceRequestContext ctx, Long accountId) {
        workspaces.requirePermission(ctx.getWorkspaceId(), ctx.getOperatorUserId(), WorkspacePermissionEnum.ACCOUNT_READ);
        if (accountId == null) throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        var rows = accounts.identities(ctx.getWorkspaceId(), accountId, true);
        if (rows.isEmpty()) throw new BusinessException(Code.PLATFORM_ACCOUNT_NOT_FOUND);
        return rows.getFirst();
    }
}
