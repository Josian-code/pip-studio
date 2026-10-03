package com.pip.studio.module.execution.service;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.module.execution.entity.TbJob;
import com.pip.studio.module.execution.mapper.TbJobMapper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LegacyPublishJobCompletionServiceTest {
    @BeforeAll
    static void initTableInfo() {
        if (TableInfoHelper.getTableInfo(TbJob.class) == null) {
            TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new Configuration(), ""), TbJob.class);
        }
    }

    @Mock
    private TbJobMapper mapper;

    @Test
    void originalWorkerCanCompleteOnlyWhileItsRunningClaimIsCurrent() {
        TbJob claimed = job("running", "worker-token", 1);
        TbJob current = job("running", "worker-token", 1);
        when(mapper.selectById(501L)).thenReturn(current);
        when(mapper.update(isNull(), any(LambdaUpdateWrapper.class))).thenReturn(1);
        ObjectNode receipt = JobPayloads.objectNode().put("media_id", "wechat-media-1");

        TbJob saved = service().finishLegacyPublishJob(claimed, "completed", receipt, "草稿已创建");

        assertThat(saved.getStatus()).isEqualTo("completed");
        assertThat(saved.getVersion()).isEqualTo(4L);
        assertThat(JobPayloads.parseObject(saved.getOutputJson()).path("media_id").asText()).isEqualTo("wechat-media-1");
        ArgumentCaptor<LambdaUpdateWrapper<TbJob>> update = updateCaptor();
        verify(mapper).update(isNull(), update.capture());
        assertThat(update.getValue().getSqlSegment()).contains("f_status", "f_execution_token");
        assertThat(update.getValue().getParamNameValuePairs().values())
                .contains("running", "worker-token", "completed", 3L, 4L);
    }

    @Test
    void lateReceiptAddsEvidenceButNeverReclassifiesUnknownAsCompleted() {
        TbJob claimed = job("running", "worker-token", 1);
        TbJob current = job("unknown", null, 1);
        current.setOutputJson("{\"publishPackageId\":8001,\"externalEffectUnknown\":true}");
        when(mapper.selectById(501L)).thenReturn(current);
        when(mapper.update(isNull(), any(LambdaUpdateWrapper.class))).thenReturn(1);
        ObjectNode receipt = JobPayloads.objectNode().put("media_id", "wechat-media-2").put("published", true);

        TbJob saved = service().finishLegacyPublishJob(claimed, "completed", receipt, "草稿已创建");

        assertThat(saved.getStatus()).isEqualTo("unknown");
        assertThat(saved.getVersion()).isEqualTo(4L);
        ObjectNode output = JobPayloads.parseObject(saved.getOutputJson());
        assertThat(output.path("externalEffectUnknown").asBoolean()).isTrue();
        assertThat(output.path("publishPackageId").asLong()).isEqualTo(8001L);
        assertThat(output.path("media_id").asText()).isEqualTo("wechat-media-2");
        assertThat(output.has("published")).isFalse();
        ArgumentCaptor<LambdaUpdateWrapper<TbJob>> update = updateCaptor();
        verify(mapper).update(isNull(), update.capture());
        assertThat(update.getValue().getSqlSegment()).contains("f_status", "f_output_json");
        assertThat(update.getValue().getParamNameValuePairs().values()).contains("unknown", current.getOutputJson());
    }

    @Test
    void concurrentResolutionRejectsStaleWorkerWrite() {
        TbJob claimed = job("running", "worker-token", 1);
        when(mapper.selectById(501L)).thenReturn(job("running", "worker-token", 1));
        when(mapper.update(isNull(), any(LambdaUpdateWrapper.class))).thenReturn(0);

        assertThat(service().finishLegacyPublishJob(claimed, "failed", JobPayloads.objectNode(), "失败"))
                .isNull();
    }

    @Test
    void differentAttemptCannotChangePreviousExecution() {
        TbJob claimed = job("running", "worker-token", 1);
        when(mapper.selectById(501L)).thenReturn(job("running", "new-token", 2));

        assertThat(service().finishLegacyPublishJob(claimed, "failed", JobPayloads.objectNode(), "失败"))
                .isNull();
        verify(mapper, never()).update(isNull(), any(LambdaUpdateWrapper.class));
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private ArgumentCaptor<LambdaUpdateWrapper<TbJob>> updateCaptor() {
        return ArgumentCaptor.forClass((Class) LambdaUpdateWrapper.class);
    }

    private TbJob job(String status, String token, int attempts) {
        TbJob task = new TbJob();
        task.setId(501L);
        task.setWorkspaceId(100L);
        task.setType("article_publish");
        task.setStatus(status);
        task.setAttempts(attempts);
        task.setVersion(3L);
        task.setExecutionToken(token);
        task.setOutputJson("{}");
        return task;
    }

    private JobService service() {
        return new JobService(mapper, null, null, null, null, null, null, null, null);
    }
}
