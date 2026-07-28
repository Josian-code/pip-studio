package com.pip.studio.module.external.ai.client;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ImageModelHttpClientTest {

    @Test
    void parseJsonBodyRejectsNonJsonResponse() {
        ImageModelHttpClient service = new ImageModelHttpClient();

        assertThatThrownBy(() -> service.parseJsonBody("not-json", "OpenAI", 502))
                .isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.IMAGE_MODEL_OUTPUT_INVALID.getCode());
    }
}
