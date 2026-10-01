package com.pip.studio.module.publish.model.dto;

import java.util.List;

/**
 * 本实例代码目录的有限窗口，不是已接入平台清单。
 *
 * @param records 不包含完整组合或真实平台身份集合的摘要
 * @param nextCursor 下一页稳定键，结束为空
 */
public record PublishAdapterCatalogDTO(List<EntryDTO> records, String nextCursor) {
    /**
     * @param adapterKey 连接器键
     * @param version 当前实例代码版本
     * @param combinationCount 声明的完整组合数量，不是支持的平台总数
     */
    public record EntryDTO(String adapterKey, int version, int combinationCount) {}
}
