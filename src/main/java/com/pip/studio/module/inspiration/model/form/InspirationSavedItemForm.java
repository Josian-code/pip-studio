package com.pip.studio.module.inspiration.model.form;

import lombok.Data;

/** 每次只修改一个个人标记，未传字段保留原值。 */
@Data
public class InspirationSavedItemForm {
    private Long channelId;
    private Long itemId;
    private Boolean starred;
    private Boolean readLater;
    private String note;
}
