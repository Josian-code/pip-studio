package com.pip.studio.module.operation.model.dto;

import com.pip.studio.module.account.model.dto.OperationAccountDTO;
import java.time.LocalDate;
import java.util.List;

/** 数据库查询上下文。账号集合由账号服务提供，日期为北京时间的自然日。 */
public record AnalyticsQueryDTO(Long workspaceId, List<OperationAccountDTO> accounts, Long accountId,
        LocalDate endDate, int days, String keyword, String sort, Long groupId, Long contentItemId,
        boolean newOnly, int limit, int offset) {}
