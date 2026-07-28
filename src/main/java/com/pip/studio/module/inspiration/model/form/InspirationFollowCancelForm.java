package com.pip.studio.module.inspiration.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 取消灵感关注请求。
 */
@Data
@Schema(name = "InspirationFollowCancelForm", description = "取消灵感关注请求")
public class InspirationFollowCancelForm {

    @Schema(description = "关注关系 ID")
    private Long followId;
}
