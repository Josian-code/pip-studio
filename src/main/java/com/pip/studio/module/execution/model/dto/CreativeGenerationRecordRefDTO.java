package com.pip.studio.module.execution.model.dto;

import java.time.LocalDateTime;

/** 已提交生成任务的作品引用；只提供执行事实，不读取作品或自动保存的条件。 */
public record CreativeGenerationRecordRefDTO(Long contentItemId, Long commandId, LocalDateTime createdAt) {}
