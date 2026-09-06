package com.pip.studio.module.inspiration.service.admin;

import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.inspiration.mapper.InspirationNewsAdminMapper;
import com.pip.studio.module.inspiration.model.dto.InspirationAdminRunRow;
import org.junit.jupiter.api.Test;

import java.time.Clock;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class InspirationAdminRunQueryServiceTest {
    @Test
    void diagnosisPreservesOnlyHttpStatusWithoutLeakingUpstreamCredentials() {
        var mapper = mock(InspirationNewsAdminMapper.class);
        var row = new InspirationAdminRunRow();
        row.setRecordId(10L);
        row.setDiagnosticJson("""
                {"statusCode":403,"headers":{"Authorization":"secret-value"},"body":"private-body"}
                """);
        when(mapper.selectRun(10L)).thenReturn(row);
        var service = new InspirationAdminRunQueryService(mapper, null, null, Clock.systemUTC());
        String summary = service.getRun(10L).getDiagnosticSummary();
        assertThat(JsonPayloads.parseJson(summary).path("statusCode").asInt()).isEqualTo(403);
        assertThat(summary).doesNotContain("secret-value", "private-body");
        row.setDiagnosticJson("null");
        assertThat(service.getRun(10L).getDiagnosticSummary()).isEqualTo("{\"redacted\":true}");
    }
}
