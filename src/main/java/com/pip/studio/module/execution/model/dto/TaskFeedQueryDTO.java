package com.pip.studio.module.execution.model.dto;

import java.time.LocalDateTime;
import java.util.List;

/** 由服务端按当前成员权限组装的任务读取边界，客户端不能传操作者、可见类型和忽略记录。 */
public record TaskFeedQueryDTO(Long workspaceId, Long operatorId, List<String> types, List<String> dismissed,
                               String bucket, String keyword, Long jobId, Long beforeId, int limit,
                               boolean overview, LocalDateTime since) {}
