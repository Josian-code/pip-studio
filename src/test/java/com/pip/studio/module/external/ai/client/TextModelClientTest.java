package com.pip.studio.module.external.ai.client;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class TextModelClientTest {

    @Test
    void streamDeltaReturnsOnlyAppendedTextWhenProviderSendsCumulativeContent() {
        TextModelClient service = new TextModelClient();

        String delta = service.streamDelta("hello", "hello world");

        assertThat(delta).isEqualTo(" world");
    }

    @Test
    void modelRequestFailedMessagePrefersProviderResponseBody() {
        TextModelClient service = new TextModelClient();
        RuntimeException cause = new RuntimeException("""
                Failed to parse OpenAI response: Failed to deserialize JSON. Response body:
                data: {"id":"","object":"chat.completion.chunk","model":"gpt-5.5","choices":[]}
                data: [DONE] | Unrecognized token 'data': was expecting JSON
                """);

        String message = service.modelRequestFailedMessage(cause);

        assertThat(message).startsWith("响应：{\"id\":\"\"");
        assertThat(message).contains("\"model\":\"gpt-5.5\"");
        assertThat(message).doesNotContain("Failed to deserialize");
        assertThat(message).doesNotContain("[DONE]");
        assertThat(message).doesNotContain("Unrecognized token");
    }
}
