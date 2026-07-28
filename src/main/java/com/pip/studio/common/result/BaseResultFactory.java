package com.pip.studio.common.result;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.pip.studio.common.code.BaseCode;
import com.pip.studio.common.code.Code;


/**
 * 统一响应工厂方法。
 */
public final class BaseResultFactory {

    /**
     * 禁止创建统一响应工厂实例。
     */
    private BaseResultFactory() {
    }

    /**
     * 构造成功响应并携带响应数据。
     *
     * @param data 响应数据
     * @param <T>  响应数据类型
     * @return 成功响应
     */
    public static <T> BaseResult<T> creatSuccessResult(T data) {
        return new BaseResult(Code.SUCCESS, data);

    }

    /**
     * 构造成功响应并携带空对象。
     *
     * @return 成功响应
     */
    public static BaseResult<JsonNode> creatEmptySuccessResult() {
        return new BaseResult<>(Code.SUCCESS, emptyData());
    }


    /**
     * 按错误码构造空数据响应。
     *
     * @param code 错误码枚举
     * @param <T>  响应数据类型
     * @return 统一响应
     */
    public static BaseResult<JsonNode> produceEmptyResult(BaseCode code) {
        return new BaseResult<>(code, emptyData());
    }

    /**
     * 按错误码和响应数据构造响应。
     *
     * @param code 错误码枚举
     * @param data 响应数据
     * @param <T>  响应数据类型
     * @return 统一响应
     */
    public static <T> BaseResult<T> produceResult(BaseCode code, T data) {
        return new BaseResult(code, data);
    }

    /**
     * 使用指定状态码、提示文案和响应数据构造响应。
     *
     * @param codeInt 业务状态码
     * @param message 响应提示文案
     * @param data    响应数据
     * @param <T>     响应数据类型
     * @return 统一响应
     */
    public static <T> BaseResult<T> produceResult(int codeInt, String message, T data) {
        return new BaseResult(codeInt, message, data);
    }

    private static JsonNode emptyData() {
        return JsonNodeFactory.instance.objectNode();
    }

}
