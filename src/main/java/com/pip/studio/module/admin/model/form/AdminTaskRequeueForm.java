package com.pip.studio.module.admin.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 管理后台任务重入队请求。
 */
@Data
@Schema(name = "AdminTaskRequeueForm", description = "管理后台任务重入队请求")
public class AdminTaskRequeueForm {

    @Schema(description = "重入队模式")
    private String mode = "";
}
