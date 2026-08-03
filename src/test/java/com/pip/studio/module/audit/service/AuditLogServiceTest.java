package com.pip.studio.module.audit.service;

import com.pip.studio.common.constant.BasicConstant;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.audit.entity.TbAuditLog;
import com.pip.studio.module.audit.mapper.TbAuditLogMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class AuditLogServiceTest {

    @Mock
    private TbAuditLogMapper auditLogMapper;

    @Test
    void recordsSystemAdminResultAndExecutionLinksWithRedactedSummary() {
        AuditLogService service = new AuditLogService(auditLogMapper);

        service.recordSystemExecutionAction(
                101L,
                "inspiration_channel",
                202L,
                "channel.update",
                "active",
                "paused",
                "failed",
                "VERSION_CONFLICT",
                JsonPayloads.parseJson("{\"reason\":\"manual\",\"accessToken\":\"secret-value\"}"),
                303L,
                404L
        );

        ArgumentCaptor<TbAuditLog> captor = ArgumentCaptor.forClass(TbAuditLog.class);
        verify(auditLogMapper).insert(captor.capture());
        TbAuditLog audit = captor.getValue();
        assertThat(audit.getWorkspaceId()).isEqualTo(BasicConstant.SYSTEM_WORKSPACE_ID);
        assertThat(audit.getOperatorUserId()).isEqualTo(101L);
        assertThat(audit.getRequestSource()).isEqualTo("system_admin");
        assertThat(audit.getResult()).isEqualTo("failed");
        assertThat(audit.getCode()).isEqualTo("VERSION_CONFLICT");
        assertThat(audit.getCommandId()).isEqualTo(303L);
        assertThat(audit.getJobId()).isEqualTo(404L);
        assertThat(audit.getSummaryJson()).contains("\"accessToken\":\"[REDACTED]\"");
        assertThat(audit.getSummaryJson()).doesNotContain("secret-value");
    }

    @Test
    void rejectsSystemAuditWithoutTheRealAdministratorId() {
        AuditLogService service = new AuditLogService(auditLogMapper);

        assertThatThrownBy(() -> service.recordSystemAction(
                null,
                "inspiration_platform",
                1L,
                "platform.update",
                "active",
                "paused",
                "succeeded",
                "200",
                JsonPayloads.objectNode()
        )).isInstanceOf(IllegalArgumentException.class);
    }
}
