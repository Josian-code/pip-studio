package com.pip.studio.module.ai.model.dto;

/**
 * 明确空间、明确 Profile 的无秘密投影，禁止映射 API Key/Secret 原文。
 *
 * @param id 数据库配置 ID
 * @param version 当前 CAS 版本
 * @param profileType llm/image
 * @param name 展示名称
 * @param provider 供应商或协议
 * @param baseUrl 内部摘要使用的目标地址，不对普通选择接口回显
 * @param model 模型名称
 * @param metaJson 旧配置的非秘密元数据，仅读取 api_format
 * @param keyConfigured API Key 是否非空
 * @param secretConfigured API Secret 是否非空
 */
public record WorkspaceModelSelectionRefDTO(Long id, Long version, String profileType, String name,
        String provider, String baseUrl, String model, String metaJson, boolean keyConfigured, boolean secretConfigured) {
}
