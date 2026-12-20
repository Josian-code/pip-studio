package com.pip.studio.module.account.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/** 当前空间的平台聚合摘要，不携带规则正文或其他空间账号。 */
@Data
public class WorkspacePlatformSummaryDTO {
    @Schema(description = "发布平台稳定键，不是灵感来源平台键")
    private String platformKey;
    @Schema(description = "目录名称，目录缺失时显示已有平台键")
    private String name;
    @Schema(description = "目录平台 Logo，缺失时由前台品牌资产兜底")
    private String logoUrl;
    @Schema(description = "是否存在未删除的平台目录记录")
    private boolean catalogAvailable;
    @Schema(description = "目录状态 active/disabled；历史目录缺失时为空")
    private String status;
    @Schema(description = "当前空间有效账号数量，不是授权成功数量")
    private long accountCount;
    @Schema(description = "目录允许新增账号；仍需服务端权限检查")
    private boolean allowAddAccount;
    @Schema(description = "目录准备开关，不等于有效准备能力")
    private boolean allowPrepare;
    @Schema(description = "目录提交开关，不等于账号授权或有效提交能力")
    private boolean allowSubmit;
    @Schema(description = "平台已登记的作品形式，供目录筛选使用")
    private String contentTypesJson;
    @Schema(description = "当前空间有仍在灰度期的有效账号，具体能力按账号核对")
    private boolean canaryCandidate;
}
