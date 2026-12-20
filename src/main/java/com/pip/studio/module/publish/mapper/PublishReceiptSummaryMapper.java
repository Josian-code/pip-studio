package com.pip.studio.module.publish.mapper;

import com.pip.studio.module.account.model.dto.OperationAccountDTO;
import com.pip.studio.module.publish.model.dto.PublishReceiptDayDTO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDate;
import java.util.List;

/** 运营看板所需的脱敏回执汇总，复用发布计划的证据和状态定义。 */
@Mapper
public interface PublishReceiptSummaryMapper {
    List<PublishReceiptDayDTO> daily(@Param("workspaceId") Long workspaceId,
            @Param("accounts") List<OperationAccountDTO> accounts, @Param("start") LocalDate start,
            @Param("end") LocalDate end);
}
