package com.pip.studio.module.publish.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDateTime;

/** 后台发布运行监控查询条件；必须绑定明确 Workspace，不读取正文和凭据。 */
@Data
@Schema(name = "PublishAttemptMonitorQueryForm", description = "发布运行监控查询条件")
public class PublishAttemptMonitorQueryForm {
    @Schema(description = "明确工作空间 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    private Long workspaceId;

    @Schema(description = "平台稳定标识")
    private String platformKey;

    @Schema(description = "发布场景标识")
    private String sceneKey;

    @Schema(description = "适配器标识")
    private String adapterKey;

    @Schema(description = "Attempt 状态")
    private String status;

    @Schema(description = "失败分类")
    private String failureCategory;

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
    @Schema(description = "开始时间，ISO-8601")
    private LocalDateTime fromTime;

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
    @Schema(description = "结束时间，ISO-8601")
    private LocalDateTime toTime;

    @Schema(description = "页码，从 1 开始")
    private Integer page = 1;

    @Schema(description = "每页数量，最多 100")
    private Integer pageSize = 20;
}
