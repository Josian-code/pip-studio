package com.pip.studio.module.inspiration.model.form.admin;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 灵感资讯后台批量治理结果列表查询。
 */
@Data
@Schema(name = "InspirationAdminBatchResultListForm", description = "灵感资讯后台批量治理结果列表查询")
public class InspirationAdminBatchResultListForm {

    @NotNull
    @Positive
    private Long jobId;

    @Size(max = 32)
    private String status;

    @Size(max = 64)
    private String reasonCode;

    @Positive
    private Long channelId;

    @Size(max = 128)
    private String channelKey;

    @Min(1)
    @Max(100)
    private Integer limit = 30;

    @Min(0)
    private Integer offset = 0;
}
