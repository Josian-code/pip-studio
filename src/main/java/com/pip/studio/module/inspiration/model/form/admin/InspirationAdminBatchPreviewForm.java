package com.pip.studio.module.inspiration.model.form.admin;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

/**
 * 灵感资讯后台批量治理预览请求。
 */
@Data
public class InspirationAdminBatchPreviewForm {

    @NotBlank
    @Size(max = 48)
    private String action;

    @Valid
    private InspirationAdminChannelListForm filter = new InspirationAdminChannelListForm();

    /**
     * 当前页选择时的有限目标集合；按筛选全选时为空，不能提交万级对象 ID。
     */
    @Size(max = 100)
    private List<@NotNull @Positive Long> channelIds = List.of();

    /** hotlist、subscription 或 both。 */
    @Size(max = 16)
    private String catalog = "both";

    /** 一并验证已由 IT 完成处理的渠道，提交时需要填写实际处理记录。 */
    private boolean verifyIt;

    private Boolean visible;

    private Boolean followable;

    private Long platformId;

    private Boolean hotlistEnabled;

    private Boolean subscriptionEnabled;

    @Size(max = 500)
    private String reason = "";
}
