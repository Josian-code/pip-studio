package com.pip.studio.module.ai.service;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ModelProfilePayloadsTest {

    @Test
    void resolvesProviderDefaultsWithoutReadingUserModelFields() {
        assertThat(ModelProfilePayloads.normalizeProtocol("openai-compatible-api", "anthropic")).isEqualTo("openai");
        assertThat(ModelProfilePayloads.defaultBaseUrlForProtocol("anthropic")).isEqualTo("https://api.anthropic.com/v1");
        assertThat(ModelProviderCatalogService.resolveTextProtocol(
                "anthropic",
                "https://api.openai.com/v1",
                "gpt-4.1-mini",
                "openai"
        )).isEqualTo("openai");
        assertThat(ModelProfilePayloads.resolveImageProvider("", "https://ark.cn-beijing.volces.com/api/v3", "", "openai")).isEqualTo("doubao");
        assertThat(ModelProfilePayloads.defaultImageModelForProvider("doubao")).isEqualTo("doubao-seedream-5-0-260128");
        assertThat(ModelProfilePayloads.normalizeTextModelName("MiMo V2.5 Standard")).isEqualTo("mimo-v2.5");
    }
}
