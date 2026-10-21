package com.pip.studio.module.content.model.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.util.List;

/** 本次临时条件；软偏好 null 表示继承，空字符串表示明确清空，不写回账号。 */
public record CreativeRequirementsDTO(
        @Size(max = 4000) @Schema(description = "本次表达定位，null 继承画像") String positioning,
        @Size(max = 4000) @Schema(description = "本次受众，null 继承画像") String audience,
        @Size(max = 128) @Schema(description = "本次领域，null 继承画像") String domain,
        @Size(max = 64) @Schema(description = "BCP 47 语言标签，null 继承画像") String languageTag,
        @Size(max = 128) @Schema(description = "本次写作人格，null 继承画像") String writingPersona,
        @Size(max = 8000) @Schema(description = "本次写作风格，null 继承画像") String writingStyle,
        @Size(max = 4000) @Schema(description = "本次视觉风格，null 继承画像") String visualStyle,
        @Size(max = 1000) @Schema(description = "本次语气，null 继承画像") String tone,
        @Size(max = 8000) @Schema(description = "本次补充要求，不是系统指令") String notes,
        @Size(max = 50) @Schema(description = "本次方向或栏目，null 继承画像，空列表清空")
        List<@NotBlank @Size(max = 160) String> topics,
        @Size(max = 100) @Schema(description = "本次禁用表达，软偏好可覆盖画像")
        List<@NotBlank @Size(max = 200) String> avoidTerms,
        @Size(max = 100) @Schema(description = "用户明确需要保留的事实，与画像要求合并，不静默删除")
        List<@NotBlank @Size(max = 500) String> mustPreserve,
        @Positive @Max(16384) @Schema(description = "用户期望宽度，像素；不代表模型或平台已支持") Integer widthPx,
        @Positive @Max(16384) @Schema(description = "用户期望高度，像素；不代表模型或平台已支持") Integer heightPx,
        @Positive @Max(20) @Schema(description = "期望图片张数，最多 20；不代表平台数量限制") Integer imageCount,
        @JsonInclude(JsonInclude.Include.NON_NULL)
        @Schema(description = "是否请求音视频资料转写；仅本次来源读取有效，可能产生额外费用") Boolean requestTranscript,
        @JsonInclude(JsonInclude.Include.NON_NULL)
        @Positive @Max(100000) @Schema(description = "本次建议正文字数，null 继承账号图文默认") Integer targetWords,
        @JsonInclude(JsonInclude.Include.NON_NULL)
        @Positive @Max(500) @Schema(description = "本次建议段落数，null 继承账号图文默认") Integer paragraphCount) {
    /** 保持历史输入序列化和现有转写调用方，不给旧快照增加字段。 */
    public CreativeRequirementsDTO(
            String positioning, String audience, String domain, String languageTag, String writingPersona,
            String writingStyle, String visualStyle, String tone, String notes, List<String> topics,
            List<String> avoidTerms, List<String> mustPreserve, Integer widthPx, Integer heightPx, Integer imageCount,
            Boolean requestTranscript) {
        this(positioning, audience, domain, languageTag, writingPersona, writingStyle, visualStyle, tone, notes,
                topics, avoidTerms, mustPreserve, widthPx, heightPx, imageCount, requestTranscript, null, null);
    }
    /** 兼容旧调用方；未明确请求时不执行音视频转写。 */
    public CreativeRequirementsDTO(
            String positioning, String audience, String domain, String languageTag, String writingPersona,
            String writingStyle, String visualStyle, String tone, String notes, List<String> topics,
            List<String> avoidTerms, List<String> mustPreserve, Integer widthPx, Integer heightPx, Integer imageCount) {
        this(positioning, audience, domain, languageTag, writingPersona, writingStyle, visualStyle, tone, notes,
                topics, avoidTerms, mustPreserve, widthPx, heightPx, imageCount, null);
    }

    /** 空条件保留继承语义，不预设平台规格。 */
    public static CreativeRequirementsDTO empty() {
        return new CreativeRequirementsDTO(null, null, null, null, null, null, null, null, null, null,
                null, null, null, null, null);
    }
}
