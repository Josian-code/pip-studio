package com.pip.studio.module.execution.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.constant.BasicConstant;
import com.pip.studio.common.enums.HotspotJobTypeEnum;
import com.pip.studio.module.execution.model.dto.JobBatchRecoveryProgressDTO;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.execution.entity.TbCommandRequest;
import com.pip.studio.module.execution.entity.TbJob;
import com.pip.studio.module.execution.entity.TbJobArtifact;
import com.pip.studio.module.execution.mapper.TbCommandRequestMapper;
import com.pip.studio.module.execution.mapper.TbJobArtifactMapper;
import com.pip.studio.module.execution.mapper.TbJobMapper;
import com.pip.studio.module.execution.model.dto.JobArtifactBatchResultPageDTO;
import com.pip.studio.module.execution.model.dto.JobArtifactBatchResultQuery;
import com.pip.studio.module.execution.model.dto.JobArtifactBatchResultRowDTO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Locale;

/**
 * 执行模块 Job 产物查询服务，负责持久化读取并通过 DTO 向业务模块提供结果。
 */
@Service
@RequiredArgsConstructor
public class JobArtifactQueryService {

    /** 仅系统工作空间的渠道恢复任务，空 ID 读取最近一批。 */
    public JobBatchRecoveryProgressDTO recoveryProgress(Long jobId) {
        return jobArtifactMapper.selectRecoveryProgress(BasicConstant.SYSTEM_WORKSPACE_ID, jobId,
                HotspotJobTypeEnum.ADMIN_BATCH_GOVERNANCE.getValue(), HotspotJobTypeEnum.GLOBAL_REFRESH.getValue());
    }

    /**
     * 按数据库分页查询 Job 对象级结果产物。
     *
     * @param request 查询条件
     * @return Job 状态、摘要和对象级结果分页
     */
    public JobArtifactBatchResultPageDTO queryBatchResult(JobArtifactBatchResultQuery request) {
        if (request == null || request.getWorkspaceId() == null || request.getJobId() == null) {
            throw new BusinessException(Code.INSP_INVALID_ARGUMENT);
        }
        TbJob job = jobMapper.selectById(request.getJobId());
        if (job == null
                || !request.getWorkspaceId().equals(job.getWorkspaceId())
                || (request.getJobType() != null && !request.getJobType().equals(job.getType()))) {
            throw new BusinessException(Code.INSP_RESOURCE_NOT_FOUND);
        }
        TbCommandRequest command = job.getCommandId() == null
                ? null
                : commandMapper.selectById(job.getCommandId());
        TbJobArtifact summary = latestArtifact(request.getWorkspaceId(), request.getJobId(), request.getSummaryArtifactType());
        long itemCount = jobArtifactMapper.selectCount(itemQuery(request, null, false));
        boolean filtered = !clean(request.getStatus()).isBlank() || !clean(request.getReasonCode()).isBlank()
                || request.getChannelId() != null || !clean(request.getChannelKey()).isBlank();
        long filteredTotal = filtered ? jobArtifactMapper.selectCount(itemQuery(request, request, false)) : itemCount;
        List<JobArtifactBatchResultRowDTO> rows = jobArtifactMapper.selectList(itemQuery(request, request, true)
                        .last("LIMIT " + request.getLimit() + " OFFSET " + request.getOffset()))
                .stream()
                .map(this::toRow)
                .toList();
        return JobArtifactBatchResultPageDTO.builder()
                .jobId(job.getId())
                .workspaceId(job.getWorkspaceId())
                .commandId(job.getCommandId())
                .commandStatus(command == null ? "unknown" : clean(command.getStatus()))
                .jobType(clean(job.getType()))
                .jobStatus(clean(job.getStatus()))
                .jobMessage(clean(job.getMessage()))
                .traceId(clean(job.getTraceId()))
                .jobOutputJson(clean(job.getOutputJson()))
                .summaryPayloadJson(summary == null ? "" : clean(summary.getPayloadJson()))
                .summaryCreateTime(summary == null ? null : summary.getCreateTime())
                .itemArtifactCount(itemCount)
                .filteredTotal(filteredTotal)
                .rows(rows)
                .build();
    }

    private TbJobArtifact latestArtifact(Long workspaceId, Long jobId, String artifactType) {
        return jobArtifactMapper.selectOne(new LambdaQueryWrapper<TbJobArtifact>()
                .eq(TbJobArtifact::getWorkspaceId, workspaceId)
                .eq(TbJobArtifact::getJobId, jobId)
                .eq(TbJobArtifact::getArtifactType, artifactType)
                .orderByDesc(TbJobArtifact::getCreateTime)
                .orderByDesc(TbJobArtifact::getId)
                .last("LIMIT 1"));
    }

    private LambdaQueryWrapper<TbJobArtifact> itemQuery(
            JobArtifactBatchResultQuery request,
            JobArtifactBatchResultQuery filters,
            boolean ordered
    ) {
        LambdaQueryWrapper<TbJobArtifact> query = new LambdaQueryWrapper<TbJobArtifact>()
                .eq(TbJobArtifact::getWorkspaceId, request.getWorkspaceId())
                .eq(TbJobArtifact::getJobId, request.getJobId())
                .eq(TbJobArtifact::getArtifactType, request.getItemArtifactType());
        if (filters != null) {
            String status = clean(filters.getStatus()).toLowerCase(Locale.ROOT);
            String reasonCode = clean(filters.getReasonCode());
            String channelKey = clean(filters.getChannelKey()).toLowerCase(Locale.ROOT);
            if (!status.isBlank()) {
                query.eq(TbJobArtifact::getStatus, status);
            }
            if (!reasonCode.isBlank()) {
                query.apply("f_payload_json::jsonb ->> 'reasonCode' = {0}", reasonCode);
            }
            if (filters.getChannelId() != null) {
                query.apply("NULLIF(f_payload_json::jsonb ->> 'channelId', '')::bigint = {0}", filters.getChannelId());
            }
            if (!channelKey.isBlank()) {
                query.apply("LOWER(COALESCE(f_payload_json::jsonb ->> 'channelKey', '')) LIKE {0}", "%" + channelKey + "%");
            }
        }
        if (ordered) {
            query.orderByAsc(TbJobArtifact::getId);
        }
        return query;
    }

    private JobArtifactBatchResultRowDTO toRow(TbJobArtifact artifact) {
        return JobArtifactBatchResultRowDTO.builder()
                .artifactId(artifact.getId())
                .status(clean(artifact.getStatus()))
                .payloadJson(clean(artifact.getPayloadJson()))
                .createTime(artifact.getCreateTime())
                .build();
    }

    private String clean(String value) {
        return value == null ? "" : value.trim();
    }

    private final TbJobMapper jobMapper;
    private final TbCommandRequestMapper commandMapper;
    private final TbJobArtifactMapper jobArtifactMapper;
}
