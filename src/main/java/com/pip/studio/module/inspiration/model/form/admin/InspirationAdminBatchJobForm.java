package com.pip.studio.module.inspiration.model.form.admin;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 灵感资讯后台批量治理执行请求。
 */
@Data
public class InspirationAdminBatchJobForm {

    @NotBlank
    @Size(max = 128)
    private String previewToken;

    @NotBlank
    @Size(max = 128)
    private String idempotencyKey;

    @Size(max = 500)
    private String reason = "";
}
