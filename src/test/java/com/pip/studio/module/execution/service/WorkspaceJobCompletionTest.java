package com.pip.studio.module.execution.service;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.BudgetedGenerationTypeEnum;
import com.pip.studio.common.enums.JobCompletionStatusEnum;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.execution.entity.TbJob;
import com.pip.studio.module.execution.entity.TbJobEvent;
import com.pip.studio.module.execution.mapper.TbJobMapper;
import com.pip.studio.module.execution.model.dto.JobExecutionLeaseDTO;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class WorkspaceJobCompletionTest {
    @BeforeAll static void initTableInfo() {
        if (TableInfoHelper.getTableInfo(TbJob.class) == null) {
            TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new Configuration(), ""), TbJob.class);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"completed", "failed", "canceled", "expired"})
    @SuppressWarnings({"unchecked", "rawtypes"})
    void terminalJobsRetainOriginalModelEvidence(String terminal) {
        var mapper = mock(TbJobMapper.class);
        var commands = mock(CommandService.class);
        var service = spy(new JobService(mapper, null, null, null, commands, null, null, null, null));
        doReturn(new TbJobEvent()).when(service).appendJobEvent(any(), any(), any(), any(), any(), any(), any());
        var job = new TbJob();
        job.setId(81L);
        job.setWorkspaceId(11L);
        job.setCommandId(71L);
        job.setUserId(12L);
        job.setType(BudgetedGenerationTypeEnum.IMAGE_EDIT.getValue());
        job.setStatus("running");
        job.setVersion(3L);
        job.setAttempts(1);
        job.setMaxAttempts(1);
        job.setWorkerId("worker");
        job.setLeaseOwner("worker");
        job.setExecutionToken("token");
        job.setTraceId("trace");
        job.setLeaseExpireTime(Instant.now().plusSeconds("expired".equals(terminal) ? -60 : 60).toString());
        job.setCancelRequested("canceled".equals(terminal));
        var previous = JsonPayloads.objectNode().put("temporaryOutput", "discard");
        previous.putObject("workspaceCalls").putObject("image_edit:0")
                .put("inputHash", "a".repeat(64)).put("status", "returned")
                .putObject("evidence").put("assetId", "91").put("checksum", "b".repeat(64));
        job.setOutputJson(previous.toString());
        when(mapper.lockExecutionJob(11L, 81L)).thenReturn(job);
        when(mapper.selectById(81L)).thenReturn(job);
        when(mapper.update(isNull(), any(LambdaUpdateWrapper.class))).thenReturn(1);
        var lease = new JobExecutionLeaseDTO(81L, 11L, 71L, 12L, null, job.getType(), "worker", "token", "trace");

        if ("completed".equals(terminal)) {
            var output = JsonPayloads.objectNode().put("candidateId", "101");
            output.putObject("workspaceCalls").put("forged", true);
            service.finishLeasedJob(lease, JobCompletionStatusEnum.COMPLETED, output, "完成");
        } else if ("expired".equals(terminal)) {
            assertThat(service.recoverConfirmedJob(11L, 81L)).isTrue();
        } else {
            service.failLeasedAction(lease, Code.IMAGE_MODEL_REQUEST_FAILED);
        }

        ArgumentCaptor<LambdaUpdateWrapper<TbJob>> update = ArgumentCaptor.forClass((Class) LambdaUpdateWrapper.class);
        verify(mapper).update(isNull(), update.capture());
        var output = update.getValue().getParamNameValuePairs().values().stream()
                .filter(value -> value instanceof String text && text.startsWith("{"))
                .map(value -> JsonPayloads.parseJson((String) value)).findFirst().orElseThrow();
        assertThat(output.get("workspaceCalls")).isEqualTo(previous.get("workspaceCalls"));
        assertThat(output.has("temporaryOutput")).isFalse();
        assertThat(output.path("errorCode").asText()).isEqualTo(switch (terminal) {
            case "failed" -> Code.IMAGE_MODEL_REQUEST_FAILED.name();
            case "canceled" -> Code.JOB_CANCELED.name();
            case "expired" -> Code.CREATIVE_GENERATION_INTERRUPTED.name();
            default -> "";
        });
    }
}
