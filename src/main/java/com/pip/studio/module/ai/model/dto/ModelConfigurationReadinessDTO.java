package com.pip.studio.module.ai.model.dto;

/**
 * 当前选中模型的无秘密存储投影；不检查网络、余额、供应商授权或模型效果。
 *
 * @param id 配置记录 ID
 * @param version CAS 版本
 * @param credentialConfigured 仅检查 API Key 非空，不读取 API Key/Secret 值
 */
public record ModelConfigurationReadinessDTO(Long id, Long version, boolean credentialConfigured) {
}
