package com.pip.studio.module.account.model.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.pip.studio.common.enums.AccountCanvasModeEnum;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

/** 账号长期创作参数，与表达画像及发布规则分离；保存不声明生产能力。 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record AccountContentDefaultsDTO(
        @Valid @Schema(description = "图文默认；字数和段落数为生成建议，配图数量用于正文规划") Article article,
        @Valid @Schema(description = "图片默认；实际生成仍核对模型与平台规格") Image image,
        @Valid @Schema(description = "视频默认，仅保存，不开放视频生成") Video video,
        @Valid @Schema(description = "音频默认，仅保存，不开放音频生成") Audio audio) {

    /** 图文首稿的基础参数；图片生成另行准备，不因为数量配置自动收费。 */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Article(
            @Positive @Max(100000) @Schema(description = "建议正文字数，1 至 100000") Integer targetWords,
            @PositiveOrZero @Max(500) @Schema(description = "历史段落目标，1 至 500；0 明确按内容安排，null 继承") Integer paragraphCount,
            @PositiveOrZero @Max(20) @Schema(description = "配图规划数量，1 至 20；0 不配图，null 继承，不自动生成图片") Integer imageCount) { }

    /** 图片数量与画布分别继承，可分别被本次要求覆盖。 */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Image(
            @Valid @Schema(description = "图片画布，宽高比例或明确像素") Canvas canvas,
            @Positive @Max(20) @Schema(description = "默认图片张数，1 至 20") Integer imageCount) { }

    /** 比例和像素互斥，避免把 16:9 解释成 16×9 像素。 */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Canvas(
            @NotNull @Schema(description = "ratio 比例 / pixels 像素") AccountCanvasModeEnum mode,
            @Positive @Max(16384) @Schema(description = "比例宽度，仅 ratio 有值") Integer ratioWidth,
            @Positive @Max(16384) @Schema(description = "比例高度，仅 ratio 有值") Integer ratioHeight,
            @Positive @Max(16384) @Schema(description = "像素宽度，仅 pixels 有值") Integer widthPx,
            @Positive @Max(16384) @Schema(description = "像素高度，仅 pixels 有值") Integer heightPx) {
        /** 由 Service 的 Bean Validation 校验成对单位；不向接口序列化校验属性。 */
        @JsonIgnore
        @AssertTrue(message = "画布比例或像素必须成对填写且不能混用")
        public boolean isValid() {
            return mode == AccountCanvasModeEnum.RATIO
                    ? ratioWidth != null && ratioHeight != null && widthPx == null && heightPx == null
                    : mode == AccountCanvasModeEnum.PIXELS
                        && widthPx != null && heightPx != null && ratioWidth == null && ratioHeight == null;
        }
    }

    /** 视频参数保留为账号偏好，待真实消费者接入。 */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Video(
            @Valid @Schema(description = "视频画布，可空") Canvas canvas,
            @Positive @Max(86400) @Schema(description = "建议时长，秒") Integer durationSeconds,
            @Size(max = 64) @Schema(description = "分辨率偏好，例如 1080p") String resolution,
            @Positive @Max(240) @Schema(description = "帧率偏好，帧/秒") Integer frameRate,
            @Schema(description = "是否默认添加字幕") Boolean subtitles) { }

    /** 音色标识不授予声音资源使用权限。 */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Audio(
            @Positive @Max(86400) @Schema(description = "建议时长，秒") Integer durationSeconds,
            @Size(max = 64) @Schema(description = "语言偏好") String language,
            @Size(max = 160) @Schema(description = "音色偏好，仅保存") String voice,
            @DecimalMin("0.25") @DecimalMax("4.0") @Schema(description = "语速倍率，0.25 至 4") Double pace) { }
}
