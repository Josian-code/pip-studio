package com.pip.studio.module.inspiration.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 图片订阅媒体单元游标查询。
 */
@Data
@Schema(name = "InspirationImageMediaListForm", description = "图片订阅媒体单元游标查询")
public class InspirationImageMediaListForm {

    private Long channelId;
    private Long platformId;

    private boolean unreadOnly;
    private String keyword;
    private String cursorFeedTime;
    private Long cursorItemId;
    private String cursorMediaKey;
    private Integer limit;
}
