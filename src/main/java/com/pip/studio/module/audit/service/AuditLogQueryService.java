package com.pip.studio.module.audit.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.pip.studio.common.constant.BasicConstant;
import com.pip.studio.common.result.PageResponseVO;
import com.pip.studio.module.audit.entity.TbAuditLog;
import com.pip.studio.module.audit.mapper.TbAuditLogMapper;
import com.pip.studio.module.audit.model.dto.AuditLogQueryDTO;
import com.pip.studio.module.audit.model.dto.AuditLogSummaryDTO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 系统后台审计日志查询服务。
 */
@Service
@RequiredArgsConstructor
public class AuditLogQueryService {

    private static final int DEFAULT_LIMIT = 30;
    private static final int MAX_LIMIT = 100;

    private final TbAuditLogMapper auditLogMapper;

    /**
     * 物理分页查询系统后台审计日志。
     *
     * @param query 查询条件
     * @return 审计日志分页
     */
    public PageResponseVO<AuditLogSummaryDTO> listSystemAuditLogs(AuditLogQueryDTO query) {
        AuditLogQueryDTO safe = query == null ? AuditLogQueryDTO.builder().build() : query;
        int limit = normalizeLimit(safe.getLimit());
        int offset = Math.max(0, safe.getOffset() == null ? 0 : safe.getOffset());
        LambdaQueryWrapper<TbAuditLog> conditions = conditions(safe);
        long total = auditLogMapper.selectCount(conditions);
        List<AuditLogSummaryDTO> records = auditLogMapper.selectList(conditions(safe)
                        .orderByDesc(TbAuditLog::getCreateTime)
                        .orderByDesc(TbAuditLog::getId)
                        .last("limit " + limit + " offset " + offset))
                .stream()
                .map(this::toSummary)
                .toList();
        return new PageResponseVO<>(records, total);
    }

    /** 读取系统管理员审计事实；不存在或不属于管理员操作时返回 null，不改变数据。 */
    public AuditLogSummaryDTO getSystemAuditLog(Long auditId) {
        if (auditId == null || auditId <= 0L) return null;
        TbAuditLog row = auditLogMapper.selectOne(conditions(AuditLogQueryDTO.builder().build())
                .eq(TbAuditLog::getId, auditId));
        return row == null ? null : toSummary(row);
    }

    /**
     * 查询最近一次无人值守系统维护事实。
     *
     * @param resourceType 维护资源类型
     * @param action       维护动作
     * @return 最近一次维护记录，不存在时返回 null
     */
    public AuditLogSummaryDTO latestSystemMaintenanceLog(String resourceType, String action) {
        TbAuditLog row = auditLogMapper.selectOne(new LambdaQueryWrapper<TbAuditLog>()
                .eq(TbAuditLog::getWorkspaceId, BasicConstant.SYSTEM_WORKSPACE_ID)
                .eq(TbAuditLog::getRequestSource, "system_schedule")
                .eq(TbAuditLog::getResourceType, clean(resourceType))
                .eq(TbAuditLog::getAction, clean(action))
                .orderByDesc(TbAuditLog::getCreateTime)
                .orderByDesc(TbAuditLog::getId)
                .last("limit 1"));
        return row == null ? null : toSummary(row);
    }

    private LambdaQueryWrapper<TbAuditLog> conditions(AuditLogQueryDTO query) {
        LambdaQueryWrapper<TbAuditLog> wrapper = new LambdaQueryWrapper<TbAuditLog>()
                .eq(TbAuditLog::getWorkspaceId, BasicConstant.SYSTEM_WORKSPACE_ID)
                .eq(TbAuditLog::getRequestSource, "system_admin");
        if (!clean(query.getResourceType()).isBlank()) {
            wrapper.eq(TbAuditLog::getResourceType, clean(query.getResourceType()));
        }
        if (query.getResourceId() != null && query.getResourceId() > 0L) {
            wrapper.eq(TbAuditLog::getResourceId, query.getResourceId());
        }
        if (!clean(query.getAction()).isBlank()) {
            wrapper.eq(TbAuditLog::getAction, clean(query.getAction()));
        }
        if (query.getActions() != null && !query.getActions().isEmpty()) {
            wrapper.in(TbAuditLog::getAction, query.getActions());
        }
        if (query.getResults() != null && !query.getResults().isEmpty()) {
            wrapper.in(TbAuditLog::getResult, query.getResults());
        }
        if (query.getJobId() != null) wrapper.eq(TbAuditLog::getJobId, query.getJobId());
        if (!clean(query.getResult()).isBlank()) {
            wrapper.eq(TbAuditLog::getResult, clean(query.getResult()));
        }
        if (query.getCreatedFrom() != null) {
            wrapper.ge(TbAuditLog::getCreateTime, query.getCreatedFrom());
        }
        if (query.getCreatedTo() != null) {
            wrapper.lt(TbAuditLog::getCreateTime, query.getCreatedTo());
        }
        return wrapper;
    }

    private AuditLogSummaryDTO toSummary(TbAuditLog row) {
        return AuditLogSummaryDTO.builder()
                .auditId(row.getId())
                .operatorUserId(row.getOperatorUserId())
                .resourceType(clean(row.getResourceType()))
                .resourceId(row.getResourceId())
                .action(clean(row.getAction()))
                .beforeStatus(clean(row.getBeforeStatus()))
                .afterStatus(clean(row.getAfterStatus()))
                .result(clean(row.getResult()))
                .code(clean(row.getCode()))
                .commandId(row.getCommandId())
                .jobId(row.getJobId())
                .summaryJson(clean(row.getSummaryJson()).isBlank() ? "{}" : row.getSummaryJson())
                .createTime(row.getCreateTime())
                .build();
    }

    private int normalizeLimit(Integer value) {
        if (value == null || value <= 0) {
            return DEFAULT_LIMIT;
        }
        return Math.min(value, MAX_LIMIT);
    }

    private String clean(String value) {
        return value == null ? "" : value.strip();
    }
}
