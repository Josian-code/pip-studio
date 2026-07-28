package com.pip.studio.common.result;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ResponseContractTest {

    @Test
    void emptySuccessUsesTypedEmptyResult() {
        BaseResult<JsonNode> result = BaseResultFactory.creatEmptySuccessResult();

        assertThat(result.getCode()).isEqualTo(Code.SUCCESS.getCode());
        assertThat(result.getData().isObject()).isTrue();
        assertThat(result.getData()).isEmpty();
    }

    @Test
    void businessExceptionWithoutDataUsesTypedEmptyJsonNode() {
        BusinessException exception = new BusinessException(Code.STATUS_ERROR);

        assertThat(exception.getData().isObject()).isTrue();
        assertThat(exception.getData()).isEmpty();
    }

    @Test
    void businessExceptionUsesCodeMessageAndEmptyData() {
        BusinessException exception = new BusinessException(Code.NOT_LOGIN);

        assertThat(exception.getCodeInt()).isEqualTo(Code.NOT_LOGIN.getCode());
        assertThat(exception.getMessage()).isEqualTo(Code.NOT_LOGIN.getMessage());
        assertThat(exception.getData().isObject()).isTrue();
        assertThat(exception.getData()).isEmpty();
    }

    @Test
    void businessExceptionCanUseDynamicMessageWithCodeAndEmptyData() {
        BusinessException exception = new BusinessException(Code.TEXT_MODEL_REQUEST_FAILED, "HTTP 401 Unauthorized: invalid_api_key");

        assertThat(exception.getCodeInt()).isEqualTo(Code.TEXT_MODEL_REQUEST_FAILED.getCode());
        assertThat(exception.getMessage()).isEqualTo("HTTP 401 Unauthorized: invalid_api_key");
        assertThat(exception.getData().isObject()).isTrue();
        assertThat(exception.getData()).isEmpty();
    }

}
