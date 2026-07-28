package com.pip.studio.common.exception;


import com.fasterxml.jackson.databind.JsonNode;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 基础异常对象，保存业务状态码、提示文案和响应数据。
 */
@Data
@EqualsAndHashCode(callSuper = false)
public abstract class BaseException extends RuntimeException {

    /**
     * 业务状态码。
     */
    private Integer codeInt;

    /**
     * 业务提示文案。
     */
    private String message;

    /**
     * 响应数据。
     */
    private JsonNode data;

    /**
     * 构造空基础异常。
     */
    public BaseException() {
        super();
    }

    /**
     * 使用状态码、提示文案和响应数据构造基础异常。
     *
     * @param codeInt 业务状态码
     * @param message 业务提示文案
     * @param data    响应数据
     */
    public BaseException(Integer codeInt, String message, JsonNode data) {
        super(message);
        this.codeInt = codeInt;
        this.message = message;
        this.data = data;
    }

    /**
     * 使用错误码、提示文案、响应数据和原始异常构造基础异常。
     *
     * @param codeInt 错误码
     * @param message 提示文案
     * @param data    响应数据
     * @param cause   原始异常
     */
    public BaseException(Integer codeInt, String message, JsonNode data, Throwable cause) {
        super(message, cause);
        this.codeInt = codeInt;
        this.message = message;
        this.data = data;
    }
}
