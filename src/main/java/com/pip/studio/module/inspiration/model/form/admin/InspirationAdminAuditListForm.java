package com.pip.studio.module.inspiration.model.form.admin;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import lombok.Data;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDateTime;

/**
 * 资讯选题后台审计日志查询。
 */
@Data
public class InspirationAdminAuditListForm {

    @Size(max = 64)
    private String resourceType = "";

    private Long resourceId;

    @Size(max = 128)
    private String action = "";

    @Size(max = 32)
    private String result = "";

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
    private LocalDateTime createdFrom;

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
    private LocalDateTime createdTo;

    @Min(1)
    @Max(100)
    private Integer limit = 30;

    @Min(0)
    private Integer offset = 0;
}
