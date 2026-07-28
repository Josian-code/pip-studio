package com.pip.studio.common.exception;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.pip.studio.common.code.BaseCode;

/**
 * 业务异常。
 */
public final class BusinessException extends BaseException {
    /**
     * code和空data
     *
     * @param code 错误码
     */
    public BusinessException(BaseCode code) {
        super(code.getCode(), code.getMessage(), emptyData());
    }

    /**
     * 使用错误码和动态提示文案构造业务异常。
     *
     * @param code    错误码
     * @param message 动态提示文案
     */
    public BusinessException(BaseCode code, String message) {
        super(code.getCode(), effectiveMessage(code, message), emptyData());
    }

    /**
     * 使用错误码和原始异常构造业务异常。
     *
     * @param code  错误码
     * @param cause 原始异常
     */
    public BusinessException(BaseCode code, Throwable cause) {
        super(code.getCode(), code.getMessage(), emptyData(), cause);
    }

    /**
     * 使用错误码、动态提示文案和原始异常构造业务异常。
     *
     * @param code    错误码
     * @param message 动态提示文案
     * @param cause   原始异常
     */
    public BusinessException(BaseCode code, String message, Throwable cause) {
        super(code.getCode(), effectiveMessage(code, message), emptyData(), cause);
    }

    private static String effectiveMessage(BaseCode code, String message) {
        String text = message == null ? "" : message.trim();
        return text.isBlank() ? code.getMessage() : text;
    }

    /**
     * 构造默认空响应数据。
     *
     * @param <T> 响应数据类型
     * @return 空响应数据
     */
    private static JsonNode emptyData() {
        return JsonNodeFactory.instance.objectNode();
    }

}
