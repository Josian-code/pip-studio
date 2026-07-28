package com.pip.studio.module.material.model.dto;

/**
 * 跨模块使用的写作人格预设快照。
 *
 * @param name        人格标识
 * @param label       展示名称
 * @param description 人格描述
 * @param profileJson 人格配置 JSON
 */
public record PersonaPresetProfileDTO(String name, String label, String description, String profileJson) {
}
