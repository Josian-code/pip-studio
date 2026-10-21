package com.pip.studio.module.account.model.vo;

import com.pip.studio.module.external.publish.model.dto.PlatformConnectivityResultDTO;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

/** 平台网络检测回执，不含账号授权事实。 */
public record PlatformConnectivityVO(
    @Schema(description = "平台标识") String platformKey,
    @Schema(description = "reachable 网络响应、limited 限流或服务异常、failed 网络失败、unsupported 暂不支持") String status,
    @Schema(description = "受控官方 API 入口") String endpoint,
    @Schema(description = "HTTP 状态码，未响应时为空") Integer httpStatus,
    @Schema(description = "耗时，毫秒") long elapsedMs,
    @Schema(description = "检测时间，UTC") Instant checkedAt,
    @Schema(description = "检测范围和结果说明") String message) {
    public static PlatformConnectivityVO from(PlatformConnectivityResultDTO value) {
        return new PlatformConnectivityVO(value.platformKey(), value.status(), value.endpoint(), value.httpStatus(),
            value.elapsedMs(), value.checkedAt(), value.message());
    }
}
