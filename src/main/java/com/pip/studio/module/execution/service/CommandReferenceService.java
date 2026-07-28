package com.pip.studio.module.execution.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.pip.studio.module.execution.entity.TbCommandRequest;
import com.pip.studio.module.execution.mapper.TbCommandRequestMapper;
import com.pip.studio.module.execution.model.dto.CommandRefDTO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Collection;
import java.util.List;

/**
 * Command 跨模块引用查询服务。
 */
@Service
@RequiredArgsConstructor
public class CommandReferenceService {

    /**
     * 无匹配 Command 类型筛选占位值。
     */
    private static final String NO_MATCHING_COMMAND_TYPE = "__no_matching_command_type__";

    private final TbCommandRequestMapper commandRequestMapper;

    /**
     * 查询指定工作空间下的 Command 引用快照。
     *
     * @param workspaceId 工作空间 ID
     * @param commandId   Command ID
     * @return Command 引用快照，不存在或不属于工作空间时返回 null
     */
    public CommandRefDTO findCommandRef(Long workspaceId, Long commandId) {
        if (workspaceId == null || commandId == null) {
            return null;
        }
        TbCommandRequest command = commandRequestMapper.selectOne(new LambdaQueryWrapper<TbCommandRequest>()
                .eq(TbCommandRequest::getWorkspaceId, workspaceId)
                .eq(TbCommandRequest::getId, commandId)
                .last("limit 1"));
        return ExecutionRefs.toCommandRef(command);
    }

    /**
     * 按公开查询条件统计 Command 引用数量，供业务模块读取 Command 事实摘要，避免跨模块依赖 execution 持久化对象。
     *
     * @param workspaceId         工作空间 ID
     * @param allowedCommandTypes 允许查询的 Command 类型集合
     * @param commandType         指定 Command 类型，可为空
     * @param status              Command 状态，可为空
     * @param keyword             关键词，可为空
     * @return Command 数量
     */
    public long countCommandRefs(
            Long workspaceId,
            Collection<String> allowedCommandTypes,
            String commandType,
            String status,
            String keyword
    ) {
        Long total = commandRequestMapper.selectCount(commandRefQuery(workspaceId, allowedCommandTypes, commandType, status, keyword));
        return total == null ? 0L : total;
    }

    /**
     * 按公开查询条件查询 Command 引用列表，供业务模块展示审计和任务关联摘要，避免跨模块依赖 execution 持久化对象。
     *
     * @param workspaceId         工作空间 ID
     * @param allowedCommandTypes 允许查询的 Command 类型集合
     * @param commandType         指定 Command 类型，可为空
     * @param status              Command 状态，可为空
     * @param keyword             关键词，可为空
     * @param limit               返回数量
     * @param offset              起始偏移
     * @return Command 引用列表
     */
    public List<CommandRefDTO> listCommandRefs(
            Long workspaceId,
            Collection<String> allowedCommandTypes,
            String commandType,
            String status,
            String keyword,
            int limit,
            int offset
    ) {
        int safeLimit = Math.max(1, limit);
        int safeOffset = Math.max(0, offset);
        return commandRequestMapper.selectList(commandRefQuery(workspaceId, allowedCommandTypes, commandType, status, keyword)
                        .orderByDesc(TbCommandRequest::getCreateTime, TbCommandRequest::getId)
                        .last("LIMIT " + safeLimit + " OFFSET " + safeOffset))
                .stream()
                .map(ExecutionRefs::toCommandRef)
                .toList();
    }

    /**
     * 按受控类型查询指定工作空间下的 Command 引用快照。
     *
     * @param workspaceId         工作空间 ID
     * @param commandId           Command ID
     * @param allowedCommandTypes 允许查询的 Command 类型集合
     * @return Command 引用快照，不存在或不属于工作空间时返回 null
     */
    public CommandRefDTO findCommandRef(Long workspaceId, Long commandId, Collection<String> allowedCommandTypes) {
        if (workspaceId == null || commandId == null || commandId <= 0) {
            return null;
        }
        LambdaQueryWrapper<TbCommandRequest> query = new LambdaQueryWrapper<TbCommandRequest>()
                .eq(TbCommandRequest::getWorkspaceId, workspaceId)
                .eq(TbCommandRequest::getId, commandId)
                .last("LIMIT 1");
        if (allowedCommandTypes == null || allowedCommandTypes.isEmpty()) {
            query.eq(TbCommandRequest::getCommandType, NO_MATCHING_COMMAND_TYPE);
        } else {
            query.in(TbCommandRequest::getCommandType, allowedCommandTypes);
        }
        return ExecutionRefs.toCommandRef(commandRequestMapper.selectOne(query));
    }

    private LambdaQueryWrapper<TbCommandRequest> commandRefQuery(
            Long workspaceId,
            Collection<String> allowedCommandTypes,
            String commandType,
            String status,
            String keyword
    ) {
        String commandTypeText = blankDefault(commandType, "").trim();
        String statusText = blankDefault(status, "").trim();
        String keywordText = blankDefault(keyword, "").trim();
        LambdaQueryWrapper<TbCommandRequest> query = new LambdaQueryWrapper<TbCommandRequest>()
                .eq(TbCommandRequest::getWorkspaceId, workspaceId);
        if (allowedCommandTypes == null || allowedCommandTypes.isEmpty()) {
            query.eq(TbCommandRequest::getCommandType, NO_MATCHING_COMMAND_TYPE);
        } else if (commandTypeText.isBlank()) {
            query.in(TbCommandRequest::getCommandType, allowedCommandTypes);
        } else if (allowedCommandTypes.contains(commandTypeText)) {
            query.eq(TbCommandRequest::getCommandType, commandTypeText);
        } else {
            query.eq(TbCommandRequest::getCommandType, NO_MATCHING_COMMAND_TYPE);
        }
        if (!statusText.isBlank()) {
            query.eq(TbCommandRequest::getStatus, statusText);
        }
        if (!keywordText.isBlank()) {
            query.and(wrapper -> wrapper
                    .like(TbCommandRequest::getCommandType, keywordText)
                    .or()
                    .like(TbCommandRequest::getRequestJson, keywordText)
                    .or()
                    .like(TbCommandRequest::getMetaJson, keywordText)
                    .or()
                    .like(TbCommandRequest::getTraceId, keywordText));
        }
        return query;
    }

    private String blankDefault(String value, String defaultValue) {
        return value == null || value.isBlank() ? defaultValue : value;
    }
}
