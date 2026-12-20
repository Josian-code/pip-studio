package com.pip.studio.module.operation.model.dto;

import com.pip.studio.module.operation.model.form.AnalyticsForm.Entry;

import java.time.LocalDate;

/** 运营写入内部数据，快照以同日累计值整体为一个版本。 */
public final class AnalyticsWriteDTO {
    private AnalyticsWriteDTO() {}

    /** 当前账号内稳定标识的解析结果。 */
    public record Post(Long postId, Long accountId, int identityVersion, String externalId,
                       String viewKind, Long groupId, Long contentItemId, Long version,
                       LocalDate publishedOn, String title, String contentType) {}

    /** 同日已有观测，用于校验修订与重传。 */
    public record Previous(Long sourceId, LocalDate publishedOn, String title, Long views, Long likes,
                           Long comments, Long shares, Long favorites, Long followers, String contentType, String category) {}

    /** 经预览确认的原始值以及预览时观察到的并发版本。 */
    public record Checked(Entry entry, Long postId, Long version, Long previousSourceId, Long previousFansId,
                          boolean writePost, boolean writeFans) {}

    /** 批量插入的不可变观测。 */
    public record Snapshot(long id, Long postId, Entry entry) {}
}
