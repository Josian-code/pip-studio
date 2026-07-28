package com.pip.studio.module.external.hotspot;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BaseException;
import com.pip.studio.common.util.JsonPayloads;

/**
 * 携带短期失败证据候选的热点抓取异常。响应字节只能交给受控证据服务脱敏和加密。
 */
public final class HotspotFetchEvidenceException extends RuntimeException {

    private final int codeInt;
    private final int statusCode;
    private final HotspotFailureEvidencePayload evidencePayload;

    public HotspotFetchEvidenceException(
            Throwable cause,
            HotspotFailureEvidencePayload evidencePayload
    ) {
        this(cause, evidencePayload, 0);
    }

    public HotspotFetchEvidenceException(
            Throwable cause,
            HotspotFailureEvidencePayload evidencePayload,
            int statusCode
    ) {
        super(safeMessage(cause), cause);
        this.codeInt = cause instanceof BaseException baseException && baseException.getCodeInt() != null
                ? baseException.getCodeInt()
                : Code.HOTSPOT_SOURCE_PARSE_FAILED.getCode();
        this.statusCode = Math.max(0, statusCode);
        this.evidencePayload = evidencePayload == null
                ? new HotspotFailureEvidencePayload(new byte[0], "")
                : evidencePayload;
    }

    /**
     * 返回原业务错误码。
     *
     * @return 业务错误码
     */
    public int codeInt() {
        return codeInt;
    }

    /**
     * 返回上游 HTTP 状态码；非 HTTP 或请求尚未取得响应时返回 0。
     *
     * @return HTTP 状态码
     */
    public int statusCode() {
        return statusCode;
    }

    /**
     * 返回原始响应候选副本。
     *
     * @return 失败证据候选
     */
    public HotspotFailureEvidencePayload evidencePayload() {
        return evidencePayload;
    }

    private static String safeMessage(Throwable cause) {
        String message = cause == null ? "" : JsonPayloads.valueOrEmpty(cause.getMessage()).strip();
        return message.isBlank() ? Code.HOTSPOT_SOURCE_PARSE_FAILED.getMessage() : message;
    }
}
