package com.pip.studio.module.inspiration.service.websub;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class HotspotWebSubSecretProviderTest {

    @Test
    void storesOnlyVersionedReferenceAndDerivesStablePerCallbackSecret() {
        HotspotWebSubProperties properties = properties();
        HotspotWebSubSecretProvider provider = new HotspotWebSubSecretProvider(properties);
        String callbackKey = "0123456789abcdef0123456789abcdef";

        String reference = provider.secretReference(callbackKey);
        String first = provider.resolveSecret(reference);
        String second = provider.resolveSecret(reference);

        assertThat(provider.operational()).isTrue();
        assertThat(reference).isEqualTo("derived-hmac-sha256:v2:" + callbackKey);
        assertThat(reference).doesNotContain(properties.getSecretMasterKey());
        assertThat(first).isNotBlank().isEqualTo(second);
        assertThat(provider.callbackUrl(callbackKey))
                .isEqualTo(
                        "https://studio.example.com/pip/inspiration/hotspot/websub/callback"
                                + "?callbackKey=" + callbackKey
                );
    }

    @Test
    void resolvesPreviousKeyVersionDuringRotationWindow() {
        HotspotWebSubProperties properties = properties();
        properties.setPreviousSecretKeyId("v1");
        properties.setPreviousSecretMasterKey("previous-websub-master-key-1234567890");
        HotspotWebSubSecretProvider provider = new HotspotWebSubSecretProvider(properties);

        String secret = provider.resolveSecret(
                "derived-hmac-sha256:v1:abcdef0123456789abcdef0123456789"
        );

        assertThat(secret).isNotBlank();
    }

    @Test
    void staysDisabledWithoutPublicCallbackOrStrongMasterKey() {
        HotspotWebSubProperties properties = properties();
        properties.setCallbackBaseUrl("");
        properties.setSecretMasterKey("short");

        assertThat(new HotspotWebSubSecretProvider(properties).operational()).isFalse();
    }

    private HotspotWebSubProperties properties() {
        HotspotWebSubProperties properties = new HotspotWebSubProperties();
        properties.setEnabled(true);
        properties.setCallbackBaseUrl("https://studio.example.com/pip/");
        properties.setSecretKeyId("v2");
        properties.setSecretMasterKey("current-websub-master-key-12345678901");
        return properties;
    }
}
