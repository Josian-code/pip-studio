package com.pip.studio.module.account.model.vo;

import com.pip.studio.module.account.model.dto.WorkspacePlatformSummaryDTO;
import com.pip.studio.common.util.JsonPayloads;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.ArrayList;
import java.util.List;

/** 前台平台分页摘要，与后台使用同一个发布目录。 */
public record WorkspacePlatformSummaryVO(
        @Schema(description = "发布平台稳定键") String platformKey,
        @Schema(description = "平台目录名称或历史平台键") String name,
        @Schema(description = "目录平台 Logo；缺失时为空，不影响已有账号") String logoUrl,
        @Schema(description = "是否存在平台目录") boolean catalogAvailable,
        @Schema(description = "目录状态 active/disabled；目录缺失时为空") String status,
        @Schema(description = "当前空间有效账号数量，不表示已授权数量") long accountCount,
        @Schema(description = "允许新增账号的目录开关") boolean allowAddAccount,
        @Schema(description = "允许准备的目录开关，不是有效能力") boolean allowPrepare,
        @Schema(description = "允许提交的目录开关，不是有效能力") boolean allowSubmit,
        @Schema(description = "平台声明的作品形式，空集合表示未登记") List<String> declaredContentTypes,
        @Schema(description = "当前空间存在灰度候选账号，不表示已取得提交资格") boolean canaryCandidate
) {
    /** 转换聚合结果，不读取租户凭据或规则正文。 */
    public static WorkspacePlatformSummaryVO from(WorkspacePlatformSummaryDTO ref) {
        var types = new ArrayList<String>();
        var declared = JsonPayloads.parseJson(ref.getContentTypesJson());
        if (declared != null && declared.isArray()) {
            declared.forEach(value -> {
                if (value.isTextual()) types.add(value.textValue());
            });
        }
        return new WorkspacePlatformSummaryVO(ref.getPlatformKey(), ref.getName(), ref.getLogoUrl(), ref.isCatalogAvailable(),
                ref.getStatus(), ref.getAccountCount(), ref.isAllowAddAccount(), ref.isAllowPrepare(),
                ref.isAllowSubmit(), List.copyOf(types), ref.isCanaryCandidate());
    }
}
