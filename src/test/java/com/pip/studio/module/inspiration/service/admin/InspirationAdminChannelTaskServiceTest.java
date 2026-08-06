package com.pip.studio.module.inspiration.service.admin;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.inspiration.entity.TbInspirationChannel;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelMapper;
import com.pip.studio.module.inspiration.model.form.admin.InspirationAdminChannelCollectJobForm;
import com.pip.studio.module.inspiration.model.vo.HotspotRefreshVO;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminChannelCollectJobVO;
import com.pip.studio.module.inspiration.service.hotspot.HotspotRefreshOrchestrationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class InspirationAdminChannelTaskServiceTest {

    @Mock
    private TbInspirationChannelMapper channelMapper;

    @Mock
    private HotspotRefreshOrchestrationService orchestrationService;

    @Mock
    private AuditLogService auditLogService;

    private InspirationAdminChannelTaskService service;

    @BeforeEach
    void setUp() {
        service = new InspirationAdminChannelTaskService(channelMapper, orchestrationService, auditLogService);
    }

    @Test
    void dispatchesValidationToExplicitValidationSubmission() {
        TbInspirationChannel channel = channel(71L, "demo-channel");
        when(channelMapper.selectOne(any())).thenReturn(channel);
        when(orchestrationService.submitAdminSourceValidationJob(any(), eq("demo-channel"), eq("key-1")))
                .thenReturn(HotspotRefreshVO.builder()
                        .ok(true)
                        .commandId(101L)
                        .jobId(201L)
                        .jobStatus("queued")
                        .traceId("trace-1")
                        .message("已提交")
                        .build());

        InspirationAdminChannelCollectJobVO result = service.submit(form("validate", "key-1"), 9L);

        assertThat(result.getAccepted()).isTrue();
        assertThat(result.getAction()).isEqualTo("validate");
        assertThat(result.getJobId()).isEqualTo(201L);
        verify(auditLogService).recordSystemExecutionAction(
                eq(9L),
                eq("inspiration_channel"),
                eq(71L),
                eq("channel.validate"),
                any(),
                any(),
                eq("accepted"),
                eq("200"),
                any(),
                eq(101L),
                eq(201L)
        );
    }

    @Test
    void recoveryRequiresOperatorReason() {
        assertThatThrownBy(() -> service.submit(form("recover", "key-1"), 9L))
                .isInstanceOf(BusinessException.class)
                .hasMessage("恢复采集必须填写处理原因");

        verify(channelMapper, org.mockito.Mockito.never()).selectOne(any());
        verify(orchestrationService, org.mockito.Mockito.never())
                .submitAdminSourceRecoveryJob(any(), any(), any());
    }

    @Test
    void unsupportedActionIsRejectedBeforeCreatingTask() {
        assertThatThrownBy(() -> service.submit(form("replay", "key-1"), 9L))
                .isInstanceOf(BusinessException.class)
                .hasMessage("不支持的渠道任务动作");

        verify(channelMapper, org.mockito.Mockito.never()).selectOne(any());
        verify(orchestrationService, org.mockito.Mockito.never())
                .submitAdminSourceCollectJob(any(), any(), any());
    }

    private InspirationAdminChannelCollectJobForm form(String action, String idempotencyKey) {
        InspirationAdminChannelCollectJobForm form = new InspirationAdminChannelCollectJobForm();
        form.setChannelId(71L);
        form.setAction(action);
        form.setIdempotencyKey(idempotencyKey);
        return form;
    }

    private TbInspirationChannel channel(Long id, String key) {
        TbInspirationChannel channel = new TbInspirationChannel();
        channel.setId(id);
        channel.setChannelKey(key);
        channel.setLifecycleStatus("active");
        return channel;
    }
}
