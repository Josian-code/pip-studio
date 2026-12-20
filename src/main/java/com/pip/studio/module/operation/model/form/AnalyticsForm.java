package com.pip.studio.module.operation.model.form;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonDeserializer;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.io.IOException;
import java.time.LocalDate;

/** 工作台写操作，只接受可由成员填写的业务字段。 */
public final class AnalyticsForm {
    private AnalyticsForm() {}

    /** 只对本表单的计数禁用浮点截断。兼容按字符串序列化 Long 的任务快照。 */
    public static final class CountReader extends JsonDeserializer<Long> {
        @Override
        public Long deserialize(JsonParser parser, DeserializationContext context) throws IOException {
            if (parser.hasToken(JsonToken.VALUE_NUMBER_INT)) return parser.getLongValue();
            if (parser.hasToken(JsonToken.VALUE_STRING) && parser.getText().matches("[0-9]{1,12}")) {
                return Long.valueOf(parser.getText());
            }
            return context.reportInputMismatch(Long.class, "请填写非负整数");
        }
    }

    public record Entry(
        @Schema(description = "当前空间 ID") @NotNull @Positive Long workspaceId,
        @Schema(description = "平台账号 ID") @NotNull @Positive Long accountId,
        @Schema(description = "当前账号身份版本") @NotNull @Positive Integer identityVersion,
        @Schema(description = "统计截至日，北京日期") @NotNull LocalDate observedOn,
        @Schema(description = "本站发布日，提供时须与发送证据一致") LocalDate publishedOn,
        @Schema(description = "平台作品标题，单独登记粉丝时留空") @Size(max = 300) String title,
        @Schema(description = "可核实的最终作品 ID，当前为 Telegram 首条消息编号") @Size(max = 200) String externalId,
        @Schema(description = "链接不能证明本站发布，补数时留空") @Size(max = 1500) String originalUrl,
        @Schema(description = "read 阅读、watch 观看、play 播放") String viewKind,
        @Schema(description = "累计阅读、观看或播放次数") @JsonDeserialize(using = CountReader.class) Long views,
        @Schema(description = "累计点赞次数") @JsonDeserialize(using = CountReader.class) Long likes,
        @Schema(description = "累计评论次数") @JsonDeserialize(using = CountReader.class) Long comments,
        @Schema(description = "累计分享次数") @JsonDeserialize(using = CountReader.class) Long shares,
        @Schema(description = "累计收藏次数") @JsonDeserialize(using = CountReader.class) Long favorites,
        @Schema(description = "账号粉丝总数，可单独填写") @JsonDeserialize(using = CountReader.class) Long followers,
        @Schema(description = "可选的站内作品 ID") Long contentItemId,
        @Schema(description = "可选的现有作品组 ID") Long groupId,
        @Schema(description = "修改同日记录时确认的原来源 ID") @Positive Long expectedSourceId,
        @Schema(description = "作品形式 article、image、video、audio、unknown，空值沿用") @Size(max = 16) String contentType,
        @Schema(description = "自定义主题，空值沿用，未分类表示清除") @Size(max = 40) String category,
        @Schema(description = "本站发布编号，取自作品明细 postId") @Positive Long publishAttemptId) {}

    public record Confirm(
        @Schema(description = "空间 ID") @NotNull @Positive Long workspaceId,
        @Schema(description = "账号 ID") @NotNull @Positive Long accountId,
        @Schema(description = "绑定空间、操作者和账号的预览令牌") @NotBlank @Size(max = 64) String token) {}

    public record Undo(
        @Schema(description = "空间 ID") @NotNull @Positive Long workspaceId,
        @Schema(description = "本人有权撤销的登记批次 ID") @NotNull @Positive Long sourceId) {}

    public record Link(
        @Schema(description = "空间 ID") @NotNull @Positive Long workspaceId,
        @Schema(description = "要移动的平台作品 ID") @NotNull @Positive Long postId,
        @Schema(description = "原关联版本") @NotNull Long version,
        @Schema(description = "目标组 ID，留空时独立成组") @Positive Long groupId,
        @Schema(description = "目标站内作品 ID，和目标组互斥") @Positive Long contentItemId) {}

    public record Note(
        @Schema(description = "空间 ID") @NotNull @Positive Long workspaceId,
        @Schema(description = "所选作品组 ID") @NotNull @Positive Long groupId,
        @Schema(description = "统计截止日期") @NotNull LocalDate endDate,
        @Schema(description = "week、month、total 或 first") @NotBlank String period,
        @Schema(description = "本次观察或下一次实验") @NotBlank @Size(max = 2000) String text,
        @Schema(description = "编辑时需提供最近一条复盘 ID") Long previousNoteId) {}
}
