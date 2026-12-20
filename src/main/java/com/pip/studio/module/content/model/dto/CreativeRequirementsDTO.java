package com.pip.studio.module.content.model.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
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
        @PositiveOrZero @Max(500) @Schema(description = "历史段落目标，0 明确按内容安排，null 继承账号默认") Integer paragraphCount,
        @Valid @JsonInclude(JsonInclude.Include.NON_NULL)
        @Schema(description = "本次文字或图片表达偏好，逐字段继承账号；空字符串明确清空，不写回账号")
        MediaPreferences mediaPreferences,
        @JsonInclude(JsonInclude.Include.NON_NULL) @PositiveOrZero @Max(20) Integer articleImageCount,
        @Valid @JsonInclude(JsonInclude.Include.NON_NULL)
        @Schema(description = "图片工作稿标题、配文与逐页短句") GalleryPlan galleryPlan) {
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record GalleryPlan(@Size(max = 1000) String title, @Size(max = 8000) String caption,
                              @Size(max = 20) List<@jakarta.validation.constraints.NotNull @Size(max = 160) String> pages) {
        public GalleryPlan {
            pages = pages == null ? List.of() : List.copyOf(pages);
        }
    }

    public CreativeRequirementsDTO(String positioning, String audience, String domain, String languageTag, String writingPersona,
            String writingStyle, String visualStyle, String tone, String notes, List<String> topics, List<String> avoidTerms,
            List<String> mustPreserve, Integer widthPx, Integer heightPx, Integer imageCount, Boolean requestTranscript,
            Integer targetWords, Integer paragraphCount, MediaPreferences mediaPreferences, Integer articleImageCount) {
        this(positioning, audience, domain, languageTag, writingPersona, writingStyle, visualStyle, tone, notes, topics,
                avoidTerms, mustPreserve, widthPx, heightPx, imageCount, requestTranscript, targetWords, paragraphCount,
                mediaPreferences, articleImageCount, null);
    }

    public CreativeRequirementsDTO(String positioning, String audience, String domain, String languageTag, String writingPersona,
            String writingStyle, String visualStyle, String tone, String notes, List<String> topics, List<String> avoidTerms,
            List<String> mustPreserve, Integer widthPx, Integer heightPx, Integer imageCount, Boolean requestTranscript,
            Integer targetWords, Integer paragraphCount, MediaPreferences mediaPreferences) {
        this(positioning, audience, domain, languageTag, writingPersona, writingStyle, visualStyle, tone, notes, topics,
                avoidTerms, mustPreserve, widthPx, heightPx, imageCount, requestTranscript, targetWords, paragraphCount, mediaPreferences, null);
    }
    /** 只开放已有生产消费者的字段；未选形式的模块保留输入但不进入本次生成。 */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record MediaPreferences(
            @Valid @Schema(description = "本次文字结构、篇幅与引用表达") TextPreferences text,
            @Valid @Schema(description = "本次图片风格与构图") ImagePreferences image) { }

    /** 表达手法仍由 writingStyle 表示，以下字段分别控制结构、篇幅和引用。 */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record TextPreferences(
            @Size(max = 1000) @Schema(description = "本次正文结构，null 继承，空字符串清空") String structure,
            @Size(max = 1000) @Schema(description = "本次篇幅描述，null 继承，精确字数另由 targetWords 表示") String lengthPreference,
            @Size(max = 1000) @Schema(description = "本次引用表达，null 继承，空字符串清空") String referenceStyle) { }

    /** 同时提供本次 style 与通用 visualStyle 时，图片专用 style 优先，避免冲突。 */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record ImagePreferences(
            @Size(max = 1000) @Schema(description = "本次图片风格，优先于通用 visualStyle；空字符串清空") String style,
            @Size(max = 1000) @Schema(description = "本次图片构图，null 继承，空字符串清空") String composition) { }

    /** 保持历史有类型规格调用与序列化，旧输入没有本次媒介偏好字段。 */
    public CreativeRequirementsDTO(
            String positioning, String audience, String domain, String languageTag, String writingPersona,
            String writingStyle, String visualStyle, String tone, String notes, List<String> topics,
            List<String> avoidTerms, List<String> mustPreserve, Integer widthPx, Integer heightPx, Integer imageCount,
            Boolean requestTranscript, Integer targetWords, Integer paragraphCount) {
        this(positioning, audience, domain, languageTag, writingPersona, writingStyle, visualStyle, tone, notes,
                topics, avoidTerms, mustPreserve, widthPx, heightPx, imageCount, requestTranscript, targetWords, paragraphCount, null);
    }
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
