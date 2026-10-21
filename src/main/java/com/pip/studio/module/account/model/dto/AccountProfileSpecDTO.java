package com.pip.studio.module.account.model.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.util.List;

/** 平台中立的长期画像与独立创作默认，不包含临时提示或平台发送规则。 */
public record AccountProfileSpecDTO(
        @Size(max = 4000) @Schema(description = "IP 定位，可空") String positioning,
        @Size(max = 128) @Schema(description = "主要领域，可空，不限制账号只能创作该领域") String domain,
        @Size(max = 50) @Schema(description = "具体主题关键词，最多 50 条；历史栏目描述仍保留，可空")
        List<@NotBlank @Size(max = 160) String> topics,
        @Size(max = 4000) @Schema(description = "目标受众，可空") String audience,
        @Size(max = 64) @Schema(description = "BCP 47 语言标签，可空") String languageTag,
        @Size(max = 128) @Schema(description = "表达角色描述，可空，不证明真实资历") String writingPersona,
        @Size(max = 8000) @Schema(description = "表达手法，如案例驱动、通俗解释，可空") String writingStyle,
        @Size(max = 4000) @Schema(description = "视觉风格，可空") String visualStyle,
        @Valid @Schema(description = "长期表达偏好，不覆盖权限或平台硬约束") Constraints constraints,
        @Valid @JsonInclude(JsonInclude.Include.NON_NULL)
        @Schema(description = "按媒介分组的长期软偏好；视频、音频、代码偏好不声明生产或投递能力") MediaPreferences mediaPreferences,
        @Valid @JsonInclude(JsonInclude.Include.NON_NULL)
        @Schema(description = "各形式创作默认，由独立默认保存接口维护") AccountContentDefaultsDTO contentDefaults
) {
    /** 历史画像格式；省略媒介偏好字段保持旧快照与摘要。 */
    public static final int LEGACY_SCHEMA_VERSION = 1;
    /** 媒介偏好首次进入画像的历史格式。 */
    public static final int MEDIA_SCHEMA_VERSION = 2;
    /** 当前画像格式，增加独立维护的有类型创作默认。 */
    public static final int SCHEMA_VERSION = 3;

    /** 保持旧调用及历史序列化：旧格式没有创作默认字段。 */
    public AccountProfileSpecDTO(String positioning, String domain, List<String> topics, String audience,
            String languageTag, String writingPersona, String writingStyle, String visualStyle,
            Constraints constraints, MediaPreferences mediaPreferences) {
        this(positioning, domain, topics, audience, languageTag, writingPersona, writingStyle,
                visualStyle, constraints, mediaPreferences, null);
    }

    /** 不接受未知画像格式；历史格式不能携带新增媒介字段。 */
    public static boolean supportsSchema(int schemaVersion, AccountProfileSpecDTO profile) {
        return profile != null && (schemaVersion == SCHEMA_VERSION
                || schemaVersion == MEDIA_SCHEMA_VERSION && profile.contentDefaults() == null
                || schemaVersion == LEGACY_SCHEMA_VERSION && profile.mediaPreferences() == null && profile.contentDefaults() == null);
    }

    /** 共同画像与媒介偏好分离；空模块省略，不产生平台能力。 */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record MediaPreferences(
            @Valid @Schema(description = "文本与图文偏好，可空") TextPreferences text,
            @Valid @Schema(description = "图片及图集偏好，可空") ImagePreferences image,
            @Valid @Schema(description = "视频长期偏好，仅保存，不开放视频生产或投递") VideoPreferences video,
            @Valid @Schema(description = "音频长期偏好，仅保存，不开放音频生产或投递") AudioPreferences audio,
            @Valid @Schema(description = "代码长期偏好，仅保存，不注册代码创作类型") CodePreferences code) {
    }

    /** 图文生产使用的结构、篇幅和引用软偏好。 */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record TextPreferences(
            @Size(max = 1000) @Schema(description = "正文结构偏好，可空") String structure,
            @Size(max = 1000) @Schema(description = "篇幅偏好，不是硬性字数，可空") String lengthPreference,
            @Size(max = 1000) @Schema(description = "引用与证据表达偏好，可空") String referenceStyle) {
    }

    /** 图片生产使用的视觉与数量软偏好；比例不等于已支持的画布。 */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record ImagePreferences(
            @Size(max = 1000) @Schema(description = "图片风格，可空") String style,
            @Size(max = 1000) @Schema(description = "构图偏好，可空") String composition,
            @Pattern(regexp = "|1:1|4:3|3:4|16:9|9:16|3:2|2:3")
            @Schema(description = "图片比例偏好，1:1/4:3/3:4/16:9/9:16/3:2/2:3；不得覆盖明确尺寸") String aspectRatio,
            @Positive @Max(20) @Schema(description = "图片张数软偏好，1 至 20；本次要求和平台规则另行校验") Integer imageCount) {
    }

    /** 视频模块只沉淀用户偏好，当前生产能力保持原样。 */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record VideoPreferences(
            @Size(max = 1000) @Schema(description = "叙事方式，可空") String narrativeStyle,
            @Size(max = 1000) @Schema(description = "节奏偏好，可空") String pace,
            @Size(max = 1000) @Schema(description = "时长偏好，不是平台上限，可空") String durationPreference,
            @Size(max = 1000) @Schema(description = "字幕风格，可空") String subtitleStyle) {
    }

    /** 音频模块只沉淀用户偏好，不接受未经授权的声音身份或资源。 */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record AudioPreferences(
            @Size(max = 1000) @Schema(description = "声音表达风格，可空") String voiceStyle,
            @Size(max = 1000) @Schema(description = "节奏偏好，可空") String pace,
            @Size(max = 1000) @Schema(description = "时长偏好，可空") String durationPreference,
            @Size(max = 1000) @Schema(description = "配乐风格偏好，可空") String musicStyle) {
    }

    /** 代码模块只沉淀语言与讲解偏好，不是可执行脚本。 */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record CodePreferences(
            @Size(max = 20) @Schema(description = "编程语言偏好，最多 20 项，可空")
            List<@NotBlank @Size(max = 64) String> languages,
            @Size(max = 1000) @Schema(description = "代码风格，可空") String style,
            @Size(max = 1000) @Schema(description = "文档与注释偏好，可空") String documentationStyle,
            @Size(max = 1000) @Schema(description = "示例解释深度，可空") String exampleDepth) {
    }

    /** 已实现的长期表达条件，客户端不得传可执行表达式。 */
    public record Constraints(
            @Size(max = 1000) @Schema(description = "语气偏好，可空") String tone,
            @Size(max = 8000) @Schema(description = "补充要求，可空") String notes,
            @Size(max = 100) @Schema(description = "用户明确的禁用表达，最多 100 条，可空")
            List<@NotBlank @Size(max = 200) String> avoidTerms,
            @Size(max = 100) @Schema(description = "用户要求保留的事实或表达，最多 100 条，可空")
            List<@NotBlank @Size(max = 500) String> mustPreserve
    ) {
    }
}
