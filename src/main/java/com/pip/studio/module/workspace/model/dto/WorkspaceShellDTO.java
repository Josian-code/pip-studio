package com.pip.studio.module.workspace.model.dto;

/**
 * 跨模块使用的工作空间 Shell 快照。
 *
 * @param id              工作空间 ID
 * @param name            工作空间名称
 * @param status          工作空间状态
 * @param defaultTimezone 默认时区
 */
public record WorkspaceShellDTO(Long id, String name, String status, String defaultTimezone) {
}
