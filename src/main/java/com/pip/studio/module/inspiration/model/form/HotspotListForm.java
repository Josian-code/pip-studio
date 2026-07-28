package com.pip.studio.module.inspiration.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDateTime;

/**
 * 热点列表查询参数。
 */
@Data
@Schema(name = "HotspotListForm", description = "热点列表查询参数")
public class HotspotListForm {

    @Schema(description = "返回数量")
    private Integer limit = 30;

    @Schema(description = "起始偏移")
    private Integer offset = 0;

    @Schema(description = "渠道 key 筛选")
    private String channelKey = "";

    @Schema(description = "渠道 ID，平台或具体榜单视图优先使用")
    private Long channelId;

    @Schema(description = "平台筛选")
    private String platformKey = "";

    @Schema(description = "平台 ID，平台视图优先使用")
    private Long platformId;

    @Schema(description = "关注范围，支持 all、followed")
    private String followScope = "all";

    @Schema(description = "行业筛选")
    private String industryKey = "";

    @Schema(description = "发布时间下限，格式 yyyy-MM-dd'T'HH:mm")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
    private LocalDateTime publishedStart;

    @Schema(description = "发布时间上限，格式 yyyy-MM-dd'T'HH:mm；查询使用小于该时间")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
    private LocalDateTime publishedEnd;

    @Schema(description = "区域筛选")
    private String region = "";

    @Schema(description = "语言筛选")
    private String language = "";

    @Schema(description = "内容类型筛选")
    private String contentType = "";

    @Schema(description = "关键词搜索")
    private String keyword = "";

    @Schema(description = "排序方式，当前固定为 heatScore")
    private String sort = "heatScore";
}
