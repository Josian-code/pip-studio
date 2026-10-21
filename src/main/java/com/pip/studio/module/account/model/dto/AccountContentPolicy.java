package com.pip.studio.module.account.model.dto;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.MapperFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.AccountCanvasModeEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.TextValues;
import com.pip.studio.module.account.model.dto.AccountContentDefaultsDTO;

import java.util.List;

/** 平台建议与账号覆盖共享的严格格式；不计算发送资格或改写冻结快照。 */
public final class AccountContentPolicy {
    private static final List<String> CONTENT_TYPES = List.of("article", "image", "video", "audio");
    private static final com.fasterxml.jackson.databind.ObjectMapper MAPPER = JsonMapper.builder()
            .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES,
                    DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .disable(MapperFeature.ALLOW_COERCION_OF_SCALARS, MapperFeature.ACCEPT_CASE_INSENSITIVE_ENUMS)
            .disable(DeserializationFeature.ACCEPT_FLOAT_AS_INT).build();

    private AccountContentPolicy() {}

    public static List<String> types(String json, boolean nullable) {
        if (json == null || json.isBlank()) return nullable ? null : List.of();
        try {
            var node = MAPPER.readTree(json);
            if (!node.isArray() || node.size() > CONTENT_TYPES.size()) throw invalid(Code.ACCOUNT_DATA_CONFLICT);
            var values = new java.util.ArrayList<String>();
            for (var value : node) {
                if (!value.isTextual()) throw invalid(Code.ACCOUNT_DATA_CONFLICT);
                values.add(value.textValue());
            }
            return normalizeTypes(values, Code.ACCOUNT_DATA_CONFLICT);
        } catch (JsonProcessingException exception) {
            throw invalid(Code.ACCOUNT_DATA_CONFLICT);
        }
    }

    public static List<String> normalizeTypes(List<String> values, Code error) {
        if (values == null) return null;
        if (values.size() > CONTENT_TYPES.size() || values.stream().anyMatch(value -> !CONTENT_TYPES.contains(value))
                || values.stream().distinct().count() != values.size()) throw invalid(error);
        return CONTENT_TYPES.stream().filter(values::contains).toList();
    }

    public static AccountContentDefaultsDTO readDefaults(String json) {
        if (json == null || json.isBlank() || "{}".equals(json.strip())) return null;
        try {
            var result = MAPPER.readValue(json, AccountContentDefaultsDTO.class);
            if (result == null) throw invalid(Code.ACCOUNT_DATA_CONFLICT);
            return normalizeDefaults(result);
        } catch (JsonProcessingException | IllegalArgumentException exception) {
            throw invalid(Code.ACCOUNT_DATA_CONFLICT);
        }
    }

    public static AccountContentDefaultsDTO normalizeDefaults(AccountContentDefaultsDTO input) {
        if (input == null) return null;
        var article = input.article();
        if (article != null && article.targetWords() == null && article.paragraphCount() == null && article.imageCount() == null) article = null;
        var image = input.image() == null ? null : new AccountContentDefaultsDTO.Image(normalizeCanvas(input.image().canvas()), input.image().imageCount());
        if (image != null && image.canvas() == null && image.imageCount() == null) image = null;
        var video = input.video() == null ? null : new AccountContentDefaultsDTO.Video(normalizeCanvas(input.video().canvas()),
                input.video().durationSeconds(), optional(input.video().resolution()), input.video().frameRate(), input.video().subtitles());
        if (video != null && video.canvas() == null && video.durationSeconds() == null && video.resolution() == null
                && video.frameRate() == null && video.subtitles() == null) video = null;
        var audio = input.audio() == null ? null : new AccountContentDefaultsDTO.Audio(input.audio().durationSeconds(),
                optional(input.audio().language()), optional(input.audio().voice()), input.audio().pace());
        if (audio != null && audio.durationSeconds() == null && audio.language() == null && audio.voice() == null && audio.pace() == null) audio = null;
        return article == null && image == null && video == null && audio == null ? null
                : new AccountContentDefaultsDTO(article, image, video, audio);
    }

    /** 平台未配置字段时使用系统基础建议；只用于当前账号快照，不追写历史快照或账号覆盖。 */
    public static AccountContentDefaultsDTO platformDefaults(List<String> types, AccountContentDefaultsDTO value) {
        var article = value == null ? null : value.article();
        var image = value == null ? null : value.image();
        var video = value == null ? null : value.video();
        var audio = value == null ? null : value.audio();
        var canvas = new AccountContentDefaultsDTO.Canvas(AccountCanvasModeEnum.RATIO, 16, 9, null, null);
        return new AccountContentDefaultsDTO(
                types.contains("article") ? new AccountContentDefaultsDTO.Article(
                        fallback(article == null ? null : article.targetWords(), 800),
                        fallback(article == null ? null : article.paragraphCount(), 6),
                        fallback(article == null ? null : article.imageCount(), 3)) : null,
                types.contains("image") ? new AccountContentDefaultsDTO.Image(
                        fallback(image == null ? null : image.canvas(), canvas), fallback(image == null ? null : image.imageCount(), 3)) : null,
                types.contains("video") ? new AccountContentDefaultsDTO.Video(
                        fallback(video == null ? null : video.canvas(), canvas), fallback(video == null ? null : video.durationSeconds(), 60),
                        fallback(video == null ? null : video.resolution(), "1080p"), fallback(video == null ? null : video.frameRate(), 30),
                        fallback(video == null ? null : video.subtitles(), true)) : null,
                types.contains("audio") ? new AccountContentDefaultsDTO.Audio(
                        fallback(audio == null ? null : audio.durationSeconds(), 60), fallback(audio == null ? null : audio.language(), "zh-CN"),
                        fallback(audio == null ? null : audio.voice(), "自然清晰"), fallback(audio == null ? null : audio.pace(), 1.0)) : null);
    }

    private static <T> T fallback(T value, T initial) { return value == null ? initial : value; }

    private static AccountContentDefaultsDTO.Canvas normalizeCanvas(AccountContentDefaultsDTO.Canvas canvas) {
        if (canvas == null || canvas.mode() != AccountCanvasModeEnum.RATIO) return canvas;
        if (canvas.ratioWidth() == null || canvas.ratioHeight() == null || canvas.ratioWidth() < 1 || canvas.ratioHeight() < 1)
            throw invalid(Code.ACCOUNT_PROFILE_INVALID);
        int divisor = java.math.BigInteger.valueOf(canvas.ratioWidth()).gcd(java.math.BigInteger.valueOf(canvas.ratioHeight())).intValue();
        return new AccountContentDefaultsDTO.Canvas(canvas.mode(), canvas.ratioWidth() / divisor, canvas.ratioHeight() / divisor, null, null);
    }

    private static String optional(String value) {
        var normalized = TextValues.trimToEmpty(value);
        return normalized.isEmpty() ? null : normalized;
    }

    private static BusinessException invalid(Code error) {
        return new BusinessException(error, "创作形式或默认参数格式不合法");
    }
}
