package com.pip.studio.module.content.model.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.pip.studio.common.enums.CreativeSourceScopeEnum;
import com.pip.studio.common.enums.CreativeSourceWarningEnum;
import com.pip.studio.module.material.model.dto.MaterialSourceContentDTO;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.util.List;

/** 一条来源的读取证据；来源文字和用户方向都只是数据，不能作为工具或发送指令。 */
public record CreativeSourceEvidenceDTO(
        @PositiveOrZero @Schema(description = "来源顺序，从 0 开始") int ordinal,
        @NotNull @Valid @Schema(description = "读取时的原始规范引用与用户方向") CreativeSourceInputDTO input,
        @NotNull @Size(max = 512) @Schema(description = "来源标题，不是生成作品标题") String title,
        @NotNull @Size(max = 2048) @Schema(description = "可空字符串的归因 URL，不是出网许可") String sourceUrl,
        @NotNull @Size(max = 64) @Schema(description = "来源媒体类型或文件 MIME，不限制目标形式") String sourceType,
        @NotNull @Schema(description = "此次实际读到的范围，不代表全文理解或事实核验") CreativeSourceScopeEnum readableScope,
        @NotNull @Size(max = 200) @Schema(description = "有界文字片段；历史读取器一段，新读取器最多二百段，只定位实际解析文本")
        List<@NotNull @Valid TextFragment> fragments,
        @Schema(description = "文字文件或独立图片字节快照；不代表完成 OCR、视觉理解") MaterialSourceContentDTO material,
        @NotNull @Size(max = 16) @Schema(description = "明确读取限制") List<@NotNull CreativeSourceWarningEnum> warnings,
        @NotNull @Size(max = 64) @Schema(description = "实际读取内容摘要，未取得内容时为空") String contentHash,
        @NotNull @Size(max = 64) @Schema(description = "读取发生时间，UTC ISO-8601") String observedAt,
        @JsonInclude(JsonInclude.Include.NON_NULL)
        @Schema(description = "本 Brief 明确引用的已采用方向，AI 建议不等于来源事实") CreativeAdoptedDirectionDTO adoptedDirection) {

    public CreativeSourceEvidenceDTO withAdoptedDirection(CreativeAdoptedDirectionDTO direction) {
        return new CreativeSourceEvidenceDTO(ordinal, input, title, sourceUrl, sourceType, readableScope,
                fragments, material, warnings, contentHash, observedAt, direction);
    }

    /** 定位只针对本次解析后的纯文本，不伪装为原始文件页码/音视频时间码。 */
    public record TextFragment(
            @PositiveOrZero @Schema(description = "解析文本中的 UTF-16 起始偏移，包含") int start,
            @PositiveOrZero @Schema(description = "解析文本中的 UTF-16 结束偏移，不包含") int end,
            @NotNull @Size(max = 20000) @Schema(description = "实际文字，作为不可信数据") String text) {
    }

    @Override
    public String toString() {
        return "CreativeSourceEvidenceDTO[ordinal=" + ordinal + ", scope=" + readableScope + "]";
    }
}
