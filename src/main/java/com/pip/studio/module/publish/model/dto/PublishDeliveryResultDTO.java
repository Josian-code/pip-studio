package com.pip.studio.module.publish.model.dto;

/**
 * 平台执行器返回的无供应商依赖结果。
 */
public record PublishDeliveryResultDTO(
        boolean success,
        boolean externalEffectUnknown,
        String step,
        String message,
        String externalRefId,
        String responseJson
) {
    public PublishDeliveryResultDTO {
        step = step == null || step.isBlank() ? "submit" : step;
        message = message == null ? "" : message;
        responseJson = responseJson == null || responseJson.isBlank() ? "{}" : responseJson;
    }
}
