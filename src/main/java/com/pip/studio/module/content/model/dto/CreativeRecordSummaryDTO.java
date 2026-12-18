package com.pip.studio.module.content.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDateTime;
import lombok.Data;

/** 数据库物理分页的轻量目录行，不装载正文、画像、来源或执行确认。 */
@Data
public class CreativeRecordSummaryDTO {
    @Schema(description = "当前目录内唯一记录 ID")
    private Long recordId;
    @Schema(description = "所属创作条件 ID")
    private Long briefId;
    @Schema(description = "作品 ID；创作条件目录为空，不猜测最近作品")
    private Long contentItemId;
    @Schema(description = "最近一次已提交生成任务的 Command ID；普通目录为空")
    private Long commandId;
    @Schema(description = "作品标题或用户意图的前 120 个字符；不是完整正文")
    private String label;
    @Schema(description = "目标内容形式；尚未选择可空，与来源类型无关")
    private String contentType;
    @Schema(description = "当前条件的 social/general；作品目录为空，不用可变条件推断原作品模式")
    private String creationMode;
    @Schema(description = "当前条件的四种方式之一；作品目录或尚未选择时为空")
    private String creationMethod;
    @Schema(description = "当前条件的 incomplete/ready/archived；作品目录为空")
    private String briefStatus;
    @Schema(description = "作品头存在工作副本指针；不代表生成或平台就绪")
    private boolean hasWorkingBody;
    @Schema(description = "作品头存在冻结正文指针；不代表已发布")
    private boolean hasFrozenBody;
    @Schema(description = "数据库原样 timestamp；无时区信息，保留微秒用于游标")
    private LocalDateTime updatedAt;
}
