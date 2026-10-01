package com.pip.studio.module.publish.model.vo;

import com.pip.studio.module.publish.model.dto.PublishAdapterCatalogDTO;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** 有界代码索引摘要，不能作为可发送平台数量统计。 */
public record PublishAdapterCatalogVO(
        @Schema(description = "最多 100 条连接器摘要") List<EntryVO> records,
        @Schema(description = "下一页 afterKey，结束为 null") String nextCursor
) {
    /** 版本是代码声明整数，不是数据库 CAS。 */
    public record EntryVO(
            @Schema(description = "连接器稳定键") String adapterKey,
            @Schema(description = "当前实例代码版本") int version,
            @Schema(description = "代码声明的组合数量，不是平台数量") int combinationCount
    ) {}

    /** 转换当前实例索引，不查询数据库或平台。 */
    public static PublishAdapterCatalogVO from(PublishAdapterCatalogDTO value) {
        return new PublishAdapterCatalogVO(value.records().stream().map(entry ->
                new EntryVO(entry.adapterKey(), entry.version(), entry.combinationCount())).toList(), value.nextCursor());
    }
}
