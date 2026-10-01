package com.pip.studio.module.account.model.vo;

import com.pip.studio.module.account.model.dto.SocialPlatformRefDTO;
import io.swagger.v3.oas.annotations.media.Schema;

/** HTTP 发布目录摘要；ID 与 CAS 使用十进制字符串无损传输。 */
public record SocialPlatformVO(
        @Schema(description = "目录 ID，十进制字符串") String id,
        @Schema(description = "真实平台唯一标识") String platformKey,
        @Schema(description = "平台名称") String name,
        @Schema(description = "目录状态") String status,
        @Schema(description = "允许新增账号") boolean allowAddAccount,
        @Schema(description = "允许准备的目录开关，不代表有效能力") boolean allowPrepare,
        @Schema(description = "允许提交的目录开关，不替代规则、授权和确认") boolean allowSubmit,
        @Schema(description = "CAS 版本，十进制字符串") String version
) {
    /** 转换公开目录快照，不额外查询业务事实。 */
    public static SocialPlatformVO from(SocialPlatformRefDTO ref) {
        return new SocialPlatformVO(String.valueOf(ref.id()), ref.platformKey(), ref.name(), ref.status(),
                ref.allowAddAccount(), ref.allowPrepare(), ref.allowSubmit(), String.valueOf(ref.version()));
    }
}
