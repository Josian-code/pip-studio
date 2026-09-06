package com.pip.studio.module.inspiration.model.form.admin;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import lombok.Data;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDateTime;

/**
 * 资讯选题后台采集记录列表查询。
 */
@Data
@Schema(name = "InspirationAdminRunListForm", description = "资讯选题后台采集记录列表查询")
public class InspirationAdminRunListForm {

    @Size(max = 128)
    private String platformKey = "";

    private Long channelId;

    @Min(1)
    @Schema(description = "仅查询此 Job 实际产生的采集批次")
    private Long jobId;

    @Size(max = 32)
    private String status = "";

    @Size(max = 32)
    private String triggerType = "";

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
    private LocalDateTime startedFrom;

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
    private LocalDateTime startedTo;

    @Min(1)
    @Max(100)
    private Integer limit = 30;

    @Min(0)
    private Integer offset = 0;
}
