package com.pip.studio.module.external.ai.model.dto;

/**
 * 外部模型列表条目。
 *
 * @param id      模型 ID
 * @param ownedBy 模型归属方
 */
public record ModelCatalogItemDTO(String id, String ownedBy) {
}
