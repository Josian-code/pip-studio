package com.pip.studio.module.operation.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import com.pip.studio.common.result.PageResponseVO;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** 工作台运营读模型，ID 用十进制字符串返回。 */
public final class AnalyticsVO {
    private AnalyticsVO() {}

    public record Values(
        @Schema(description = "阅读、观看或播放，单位次，未知为空") Long views,
        @Schema(description = "点赞，单位次，未知为空") Long likes,
        @Schema(description = "评论，单位次，未知为空") Long comments,
        @Schema(description = "分享，单位次，未知为空") Long shares,
        @Schema(description = "收藏，单位次，未知为空") Long favorites) {}

    public record Overview(
        @Schema(description = "统计截至日") LocalDate endDate,
        @Schema(description = "授权账号及当前数据覆盖") List<Account> accounts,
        @Schema(description = "按作品组分页") PageResponseVO<Work> works,
        @Schema(description = "当前成员可以登记、撤销和复盘") boolean writable) {}

    /** 看板按发布日选择作品，指标取统计截止日的最近有效累计快照。 */
    public record Board(
        @Schema(description = "发布日起点，全部时为空") LocalDate startDate,
        @Schema(description = "发布日与观测日上限") LocalDate endDate,
        @Schema(description = "该时段全部可见账号的小计，供平台和账号筛选") List<Account> accounts,
        @Schema(description = "当前筛选的平台发布条数") int posts,
        @Schema(description = "按已确认同稿关系去重的组数") int groups,
        @Schema(description = "有发布的北京自然日") List<PublicationDay> daily,
        @Schema(description = "按形式统计发布条数") List<Distribution> formats,
        @Schema(description = "按主题统计发布条数") List<Distribution> categories,
        @Schema(description = "当前发布计划的最新平台回执，按收件日分组，未授权为空列表") List<ReceiptDay> receipts,
        @Schema(description = "是否可登记运营数据") boolean writable) {}

    public record ReceiptDay(
        @Schema(description = "回执接收日，北京时间") LocalDate receivedOn,
        @Schema(description = "发布目标当前回执状态") String status,
        @Schema(description = "目标数") int targets) {}

    public record PublicationDay(
        @Schema(description = "发布日期") LocalDate date,
        @Schema(description = "平台发布条数") int posts,
        @Schema(description = "当日去重稿件组数") int groups) {}
    public record Distribution(
        @Schema(description = "作品形式键或主题名") String key,
        @Schema(description = "发布条数") int posts) {}
    public record Publication(
        @Schema(description = "本站发布编号，对应有效发送尝试 ID") String postId,
        @Schema(description = "作品组 ID") String groupId,
        @Schema(description = "账号 ID") String accountId,
        @Schema(description = "冻结发送标题") String title,
        @Schema(description = "发布日期") LocalDate publishedOn,
        @Schema(description = "本次累计值统计日") LocalDate observedOn,
        @Schema(description = "作品形式") String contentType,
        @Schema(description = "作品主题") String category,
        @Schema(description = "累计阅读、观看或播放口径") String viewKind,
        @Schema(description = "最近有效观测") Values values) {}

    public record Consumption(
        @Schema(description = "阅读、观看或播放") String kind,
        @Schema(description = "符合统计范围的平台作品数") int posts,
        @Schema(description = "有可用数据的作品数") int covered,
        @Schema(description = "有效数据小计") Long value) {}

    public record Account(
        @Schema(description = "账号 ID") String accountId,
        @Schema(description = "账号身份版本") int identityVersion,
        @Schema(description = "账号名称") String name,
        @Schema(description = "平台键") String platformKey,
        @Schema(description = "平台名称") String platformName,
        @Schema(description = "该账号的消费指标口径，多口径时为空") String viewKind,
        @Schema(description = "统计范围内作品条数") int posts,
        @Schema(description = "本期新发数量") int newPosts,
        @Schema(description = "最近观测日期") LocalDate lastDate,
        @Schema(description = "粉丝数或净变化人数，未知为空") Long followers,
        @Schema(description = "可用样本小计，消费口径混杂时留空") Values values,
        @Schema(description = "各指标可用的平台作品条数") Values coverage,
        @Schema(description = "分口径的消费指标及覆盖度") List<Consumption> consumption,
        @Schema(description = "最近粉丝数登记日期") LocalDate fansDate) {}

    public record Work(
        @Schema(description = "作品组 ID") String groupId,
        @Schema(description = "默认取发布计划的站内作品 ID，可调整复盘分组") String contentItemId,
        @Schema(description = "组内最早版本标题") String title,
        @Schema(description = "本组首发日期") LocalDate publishedOn,
        @Schema(description = "平台作品数") int posts,
        @Schema(description = "可用样本小计") Values values,
        @Schema(description = "有数据的平台作品数") Values coverage,
        @Schema(description = "最新复盘 ID") String noteId,
        @Schema(description = "最近的复盘记录") String note,
        @Schema(description = "组内各平台数据") List<Post> versions) {}

    public record Post(
        @Schema(description = "本站发布编号，对应有效发送尝试 ID") String postId,
        @Schema(description = "平台账号 ID") String accountId,
        @Schema(description = "关联版本") String version,
        @Schema(description = "冻结发送标题") String title,
        @Schema(description = "可确认的平台作品编号，缺失为空") String externalId,
        @Schema(description = "原文地址") String originalUrl,
        @Schema(description = "read、watch 或 play") String viewKind,
        @Schema(description = "发布日期") LocalDate publishedOn,
        @Schema(description = "最近累计数据截至日") LocalDate observedOn,
        @Schema(description = "期初基准日，周期内新作为空") LocalDate baseOn,
        @Schema(description = "目标统计日") LocalDate endOn,
        @Schema(description = "期初实际观测批次，无基准时为空") String baseSourceId,
        @Schema(description = "期末或首周实际观测批次，缺测时为空") String endSourceId,
        @Schema(description = "最近有效批次") String sourceId,
        @Schema(description = "报表或手工来源") String sourceType,
        @Schema(description = "本期指标，缺失为空") Values values,
        @Schema(description = "最近一次累计值") Values latest,
        @Schema(description = "有效作品形式") String contentType,
        @Schema(description = "有效作品主题") String category) {}

    public record Batch(
        @Schema(description = "批次 ID") String sourceId,
        @Schema(description = "账号 ID") String accountId,
        @Schema(description = "manual 或 report") String sourceType,
        @Schema(description = "有效或已撤销") String status,
        @Schema(description = "写入记录数") int count,
        @Schema(description = "登记时间") LocalDateTime createdAt) {}

    public record Result(
        @Schema(description = "登记批次 ID") String sourceId,
        @Schema(description = "作品组 ID") String groupId,
        @Schema(description = "写入观测条数") int count) {}

    public record Line(
        @Schema(description = "原始行号") int number,
        @Schema(description = "平台作品标题") String title,
        @Schema(description = "截至日期") LocalDate date,
        @Schema(description = "create、update、duplicate、error") String action,
        @Schema(description = "处理说明") String message,
        @Schema(description = "本行阅读、观看或播放口径") String viewKind,
        @Schema(description = "报表累计值") Values values,
        @Schema(description = "粉丝数") Long followers,
        @Schema(description = "本行作品形式") String contentType,
        @Schema(description = "本行作品主题") String category) {}

    public record Preview(
        @Schema(description = "短期预览令牌") String token,
        @Schema(description = "待导入行数") int accepted,
        @Schema(description = "重复行数") int duplicate,
        @Schema(description = "需要修正的行数") int invalid,
        @Schema(description = "忽略的原始列名") List<String> ignored,
        @Schema(description = "逐行预览") List<Line> rows) {}

    public record Task(
        @Schema(description = "报表导入任务 ID") String jobId,
        @Schema(description = "任务状态") String status,
        @Schema(description = "处理进度或失败说明") String message) {}

    public record Review(
        @Schema(description = "历史复盘 ID") String noteId,
        @Schema(description = "当时的复盘文字") String text,
        @Schema(description = "保存时间") LocalDateTime createdAt,
        @Schema(description = "保存时的统计周期") String period,
        @Schema(description = "统计截止日期") LocalDate endDate,
        @Schema(description = "当时本平台作品的指标") Values values) {}

    public record FollowerPoint(
        @Schema(description = "账号粉丝统计日") LocalDate date,
        @Schema(description = "该日有效累计粉丝数，无记录时为空") Long followers,
        @Schema(description = "当前有效的批次 ID") String sourceId) {}

    public record Point(
        @Schema(description = "有观测值的日期") LocalDate date,
        @Schema(description = "本次登记时的发布日") LocalDate publishedOn,
        @Schema(description = "本次登记时的平台标题") String title,
        @Schema(description = "累计值") Values values,
        @Schema(description = "来源 ID") String sourceId,
        @Schema(description = "登记方式") String sourceType,
        @Schema(description = "当次标注的作品形式") String contentType,
        @Schema(description = "当次标注的作品主题") String category) {}

}
