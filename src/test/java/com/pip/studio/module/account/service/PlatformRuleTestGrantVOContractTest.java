package com.pip.studio.module.account.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.module.account.model.dto.PlatformRuleTestGrantDTO;
import com.pip.studio.module.account.model.vo.PlatformRuleTestGrantVO;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

/** 联调资格 HTTP VO 的静态契约；可空凭据版本必须保持 JSON null。 */
class PlatformRuleTestGrantVOContractTest {
    @Test
    void nullableCredentialVersionIsNotSerializedAsTextNull() throws Exception {
        var dto = new PlatformRuleTestGrantDTO(
                1L, 2L, 3L, 4L, "wechat_mp", "wechat_mp.article", 5L, 6L, 7L,
                "a".repeat(64), "wechat_protocol", "saveDraft", 1, 1, null,
                "wechat_secret", null, LocalDateTime.of(2026, 9, 29, 10, 0),
                "issued", "request-1", 8L, 0L, LocalDateTime.of(2026, 9, 29, 9, 0));

        var mapper = new ObjectMapper().findAndRegisterModules();
        var payload = mapper.readTree(mapper.writeValueAsString(PlatformRuleTestGrantVO.from(dto)));

        assertThat(payload.path("credentialVersion").isNull()).isTrue();
        assertThat(payload.path("credentialVersion").isTextual()).isFalse();
        assertThat(payload.path("credentialVersion").asText()).isNotEqualTo("null");
    }
}
