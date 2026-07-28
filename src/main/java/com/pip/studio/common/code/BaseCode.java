package com.pip.studio.common.code;

public interface BaseCode {

    /**
     * 获取业务错误码。
     *
     * @return 业务错误码
     */
    int getCode();

    /**
     * 获取业务错误文案。
     *
     * @return 业务错误文案
     */
    String getMessage();

}
