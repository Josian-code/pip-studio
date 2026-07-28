package com.pip.studio.module.external.ai.model.dto;

/**
 * 文本模型连通性探测结果。
 *
 * @param ok              HTTP 状态是否代表连通成功
 * @param httpStatus      上游 HTTP 状态码，网络异常时为 0
 * @param endpoint        实际请求端点
 * @param responsePreview 上游响应摘要
 * @param retryCount      自动重试次数
 * @param message         对外展示的探测结果或上游错误摘要
 */
public record TextModelConnectionProbeResultDTO(
        boolean ok,
        int httpStatus,
        String endpoint,
        String responsePreview,
        int retryCount,
        String message
) {
}
