package com.pip.studio.module.external.publish.wechat.client;

import com.pip.studio.module.external.account.client.WechatAccessTokenClient;
import com.pip.studio.module.external.publish.model.dto.PlatformApplicationProbeRequestDTO;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.mock.env.MockEnvironment;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

class WechatPlatformApplicationProbeTest {

    @Test
    void parsesOnlyStructuredEnvironmentCredential() {
        assertThat(WechatPlatformApplicationProbe.parseCredentials(
                "{\"appId\":\"wx1234567890123456\",\"secret\":\"secret\"}"))
                .isEqualTo(new WechatPlatformApplicationProbe.Credentials("wx1234567890123456", "secret"));
        assertThat(WechatPlatformApplicationProbe.parseCredentials("wx1234567890123456:secret")).isNull();
        assertThat(WechatPlatformApplicationProbe.parseCredentials(
                "{\"appId\":\"\",\"secret\":\"secret\"}")).isNull();
    }

    @Test
    void probesWechatApplicationThroughOfficialTokenClient() throws Exception {
        WechatAccessTokenClient tokens = Mockito.mock(WechatAccessTokenClient.class);
        when(tokens.probe(eq("wx1234567890123456"), eq("secret")))
                .thenReturn(Instant.parse("2026-10-01T12:00:00Z"));
        MockEnvironment environment = new MockEnvironment()
                .withProperty("WECHAT_MP_CREDENTIAL",
                        "{\"appId\":\"wx1234567890123456\",\"secret\":\"secret\"}");
        var probe = new WechatPlatformApplicationProbe(tokens, environment);

        var result = probe.probe(new PlatformApplicationProbeRequestDTO(
                1L, "wechat_mp", "wechat_default", "appCredential", "env:WECHAT_MP_CREDENTIAL"));

        assertThat(result.status()).isEqualTo("healthy");
        assertThat(result.reasonCode()).isEqualTo("wechat_probe_succeeded");
        Mockito.verify(tokens).probe("wx1234567890123456", "secret");
    }

    @Test
    void missingEnvironmentCredentialIsReportedWithoutCallingProvider() throws Exception {
        WechatAccessTokenClient tokens = Mockito.mock(WechatAccessTokenClient.class);
        var probe = new WechatPlatformApplicationProbe(tokens, new MockEnvironment());

        var result = probe.probe(new PlatformApplicationProbeRequestDTO(
                1L, "wechat_mp", "wechat_default", "appCredential", "env:MISSING_CREDENTIAL"));

        assertThat(result.status()).isEqualTo("fault");
        assertThat(result.reasonCode()).isEqualTo("wechat_probe_credential_missing");
        Mockito.verifyNoInteractions(tokens);
    }
}
