package com.pip.studio.module.external.ai.client;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ImageModelAgentScopeClientTest {

    @Test
    void openAiGatewayMessageExplainsCliProxyImageGenerationError() {
        ImageModelAgentScopeClient service = new ImageModelAgentScopeClient(new ImageModelHttpClient());

        String message = service.openAiGatewayMessageIfNeeded(
                "http://127.0.0.1:8317/v1",
                "gpt-image-1",
                "Tool choice 'image_generation' not found in 'tools' parameter"
        );

        assertThat(message).contains("CLIProxyAPI");
        assertThat(message).contains("gpt-image-1");
        assertThat(message).contains("127.0.0.1:8317");
    }
}
