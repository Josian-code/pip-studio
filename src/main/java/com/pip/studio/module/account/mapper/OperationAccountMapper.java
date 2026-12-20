package com.pip.studio.module.account.mapper;

import com.pip.studio.module.account.model.dto.OperationAccountDTO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/** 只读账号身份投影，不加载授权资料。 */
@Mapper
public interface OperationAccountMapper {

    List<OperationAccountDTO> identities(@Param("workspaceId") Long workspaceId,
                                         @Param("accountId") Long accountId, @Param("lock") boolean lock);
}
