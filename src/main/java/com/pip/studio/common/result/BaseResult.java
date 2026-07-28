package com.pip.studio.common.result;

import com.pip.studio.common.code.BaseCode;
import lombok.Data;

import java.io.Serializable;

/**
 * 统一接口响应结构。
 */
@Data
public final class BaseResult<T> implements Serializable {

    /**
     * 序列化版本号。
     */
    private static final long serialVersionUID = 1L;

    /**
     * 业务状态码。
     */
    private int code;

    /**
     * 响应提示文案。
     */
    private String message;

    /**
     * 响应数据。
     */
    private T data;

    /**
     * 构造空响应对象。
     */
    public BaseResult() {
    }

    /**
     * 使用自定义状态码和响应数据构造响应对象。
     *
     * @param code 业务状态码
     * @param data 响应数据
     */
    public BaseResult(int code, T data) {
        this.code = code;
        this.data = data;
    }

    /**
     * 使用自定义状态码、提示文案和响应数据构造响应对象。
     *
     * @param code    业务状态码
     * @param message 响应提示文案
     * @param data    响应数据
     */
    public BaseResult(int code, String message, T data) {
        this.code = code;
        this.message = message;
        this.data = data;
    }

    /**
     * 使用错误码枚举和响应数据构造响应对象。
     *
     * @param code 错误码枚举
     * @param data 响应数据
     */
    public BaseResult(BaseCode code, T data) {
        this();
        this.code = code.getCode();
        this.message = code.getMessage();
        this.data = data;
    }

    /**
     * 使用错误码枚举构造无数据响应对象。
     *
     * @param code 错误码枚举
     */
    public BaseResult(BaseCode code) {
        this();
        this.code = code.getCode();
        this.message = code.getMessage();
    }
}
