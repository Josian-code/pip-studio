package com.pip.studio.module.execution.service;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.billing.service.BillingService;
import com.pip.studio.module.execution.entity.TbCommandRequest;
import com.pip.studio.module.execution.mapper.TbCommandConfirmationMapper;
import com.pip.studio.module.execution.mapper.TbCommandRequestMapper;
import com.pip.studio.module.execution.mapper.TbJobMapper;
import com.pip.studio.module.operation.service.OperatingBriefService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LegacyStickerPlanClaimTest {
    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Mock private TbCommandRequestMapper commands;
    @Mock private TbCommandConfirmationMapper confirmations;
    @Mock private TbJobMapper jobs;
    @Mock private WorkspaceService workspaces;
    @Mock private AuditLogService audit;
    @Mock private OperatingBriefService briefs;
    @Mock private BillingService billing;

    @BeforeEach
    void initializeTableMetadata() {
        if (TableInfoHelper.getTableInfo(TbCommandRequest.class) == null) {
            TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new Configuration(), ""), TbCommandRequest.class);
        }
    }

    @Test
    void newCommandCanBeClaimedOnlyWithItsExactFrozenInput() throws Exception {
        JsonNode input = MAPPER.readTree("{\"sourceType\":\"custom\",\"imageCount\":2}");
        when(commands.lockLegacyStickerCommand(100L, 900L, "content.generate_sticker_post")).thenReturn(command(input, "approved", "{}"));
        when(commands.update(isNull(), any(LambdaUpdateWrapper.class))).thenReturn(1);

        assertThat(service().claimLegacyStickerPlan(context(9L), 900L, 200L, input)).isNull();
        verify(commands).update(isNull(), any(LambdaUpdateWrapper.class));
    }

    @Test
    void stringEncodedLongIdsMatchTheExactServerInputWithoutRounding() throws Exception {
        JsonNode original = MAPPER.readTree("{\"sourceType\":\"custom\",\"contentItemId\":\"9007199254740993\","
                + "\"publishPackageId\":\"9007199254740995\",\"sourceContentItemId\":\"9007199254740997\"}");
        JsonNode input = MAPPER.readTree("{\"sourceType\":\"custom\",\"contentItemId\":9007199254740993,"
                + "\"publishPackageId\":9007199254740995,\"sourceContentItemId\":9007199254740997}");
        when(commands.lockLegacyStickerCommand(100L, 900L, "content.generate_sticker_post"))
                .thenReturn(command(original, "approved", "{}"));
        when(commands.update(isNull(), any(LambdaUpdateWrapper.class))).thenReturn(1);

        assertThat(service().claimLegacyStickerPlan(context(9L), 900L, 200L, input)).isNull();
        verify(commands).update(isNull(), any(LambdaUpdateWrapper.class));
    }

    @Test
    void changedOrNoncanonicalFrozenIdsCannotClaimTheOriginalCommand() throws Exception {
        JsonNode input = MAPPER.readTree("{\"sourceType\":\"custom\",\"contentItemId\":9007199254740993}");
        when(commands.lockLegacyStickerCommand(100L, 900L, "content.generate_sticker_post"))
                .thenReturn(command(MAPPER.readTree("{\"sourceType\":\"custom\","
                        + "\"contentItemId\":\"9007199254740994\"}"), "approved", "{}"))
                .thenReturn(command(MAPPER.readTree("{\"sourceType\":\"custom\","
                        + "\"contentItemId\":\"09007199254740993\"}"), "approved", "{}"));

        assertInvalid(() -> service().claimLegacyStickerPlan(context(9L), 900L, 200L, input));
        assertInvalid(() -> service().claimLegacyStickerPlan(context(9L), 900L, 200L, input));
        verify(commands, never()).update(isNull(), any(LambdaUpdateWrapper.class));
    }

    @Test
    void oldUnfrozenCommandCannotBeExecutedAgain() throws Exception {
        JsonNode input = MAPPER.readTree("{\"sourceType\":\"custom\"}");
        TbCommandRequest original = command(input, "approved", "{}");
        original.setRequestJson("{\"sourceType\":\"custom\"}");
        when(commands.lockLegacyStickerCommand(100L, 900L, "content.generate_sticker_post")).thenReturn(original);

        assertInvalid(() -> service().claimLegacyStickerPlan(context(9L), 900L, 200L, input));
        verify(commands, never()).update(isNull(), any(LambdaUpdateWrapper.class));
    }

    @Test
    void unboundHistoricalAccountCannotClaimOrReplayAPlanUnderTheCurrentAccount() throws Exception {
        JsonNode input = MAPPER.readTree("{\"sourceType\":\"custom\"}");
        TbCommandRequest pending = command(input, "approved", "{}");
        pending.setActivePlatformAccountId(null);
        TbCommandRequest completed = command(input, "succeeded",
                "{\"legacyStickerPlanPhase\":\"completed\",\"response\":{\"plan\":{},\"contentItemId\":801}}");
        completed.setActivePlatformAccountId(0L);
        when(commands.lockLegacyStickerCommand(100L, 900L, "content.generate_sticker_post"))
                .thenReturn(pending).thenReturn(completed);

        assertInvalid(() -> service().claimLegacyStickerPlan(context(9L), 900L, 200L, input));
        assertInvalid(() -> service().claimLegacyStickerPlan(context(9L), 900L, 200L, input));
        verify(commands, never()).update(isNull(), any(LambdaUpdateWrapper.class));
    }

    @Test
    void unboundHistoricalPlanAlreadyExecutingCanSettleItsOriginalResult() throws Exception {
        JsonNode input = MAPPER.readTree("{\"sourceType\":\"custom\"}");
        TbCommandRequest executing = command(input, "approved", "{\"legacyStickerPlanPhase\":\"executing\"}");
        executing.setActivePlatformAccountId(null);
        when(commands.lockLegacyStickerCommand(100L, 900L, "content.generate_sticker_post")).thenReturn(executing);
        when(commands.update(isNull(), any(LambdaUpdateWrapper.class))).thenReturn(1);

        service().completeLegacyStickerPlan(context(9L), 900L, 200L,
                MAPPER.readTree("{\"plan\":{},\"contentItemId\":801}"));
        verify(commands).update(isNull(), any(LambdaUpdateWrapper.class));
    }

    @Test
    void changedInputAndAnotherOperatorCannotReplay() throws Exception {
        JsonNode input = MAPPER.readTree("{\"sourceType\":\"custom\",\"imageCount\":2}");
        when(commands.lockLegacyStickerCommand(100L, 900L, "content.generate_sticker_post")).thenReturn(command(input, "approved", "{}"));
        assertInvalid(() -> service().claimLegacyStickerPlan(context(9L), 900L, 200L,
                MAPPER.readTree("{\"sourceType\":\"custom\",\"imageCount\":3}")));
        assertThatThrownBy(() -> service().claimLegacyStickerPlan(context(8L), 900L, 200L, input))
                .isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.COMMAND_NOT_FOUND.getCode());
        verify(commands, never()).update(isNull(), any(LambdaUpdateWrapper.class));
    }

    @Test
    void inFlightOrUnknownResultMustNotBeClaimedAgain() throws Exception {
        JsonNode input = MAPPER.readTree("{\"sourceType\":\"custom\"}");
        when(commands.lockLegacyStickerCommand(100L, 900L, "content.generate_sticker_post"))
                .thenReturn(command(input, "approved", "{\"legacyStickerPlanPhase\":\"executing\"}"))
                .thenReturn(command(input, "approved", "{\"unclassified\":\"historical\"}"));

        assertInvalid(() -> service().claimLegacyStickerPlan(context(9L), 900L, 200L, input));
        assertInvalid(() -> service().claimLegacyStickerPlan(context(9L), 900L, 200L, input));
        verify(commands, never()).update(isNull(), any(LambdaUpdateWrapper.class));
    }

    @Test
    void completedResultReplaysWithoutNewWrite() throws Exception {
        JsonNode input = MAPPER.readTree("{\"sourceType\":\"custom\"}");
        String result = "{\"legacyStickerPlanPhase\":\"completed\",\"response\":"
                + "{\"ok\":true,\"plan\":{\"title\":\"原稿\"},\"contentItemId\":801,\"commandId\":900}}";
        when(commands.lockLegacyStickerCommand(100L, 900L, "content.generate_sticker_post"))
                .thenReturn(command(input, "succeeded", result));

        JsonNode replay = service().claimLegacyStickerPlan(context(9L), 900L, 200L, input);
        assertThat(replay.path("contentItemId").asLong()).isEqualTo(801L);
        verify(commands, never()).update(isNull(), any(LambdaUpdateWrapper.class));
    }

    @Test
    void onlyClaimedCommandCanBeCompleted() throws Exception {
        JsonNode input = MAPPER.readTree("{\"sourceType\":\"custom\"}");
        JsonNode response = MAPPER.readTree("{\"plan\":{\"title\":\"原稿\"},\"contentItemId\":801}");
        when(commands.lockLegacyStickerCommand(100L, 900L, "content.generate_sticker_post"))
                .thenReturn(command(input, "approved", "{\"legacyStickerPlanPhase\":\"executing\"}"))
                .thenReturn(command(input, "approved", "{}"));
        when(commands.update(isNull(), any(LambdaUpdateWrapper.class))).thenReturn(1);

        service().completeLegacyStickerPlan(context(9L), 900L, 200L, response);
        verify(commands).update(isNull(), any(LambdaUpdateWrapper.class));
        assertInvalid(() -> service().completeLegacyStickerPlan(context(9L), 900L, 200L, response));
    }

    private CommandService service() {
        return new CommandService(commands, confirmations, jobs, workspaces, audit, briefs, billing);
    }

    private WorkspaceRequestContext context(Long userId) {
        return WorkspaceRequestContext.builder().workspaceId(100L).operatorUserId(userId).build();
    }

    private TbCommandRequest command(JsonNode input, String status, String result) {
        TbCommandRequest row = new TbCommandRequest();
        row.setId(900L);
        row.setWorkspaceId(100L);
        row.setOperatorUserId(9L);
        row.setActivePlatformAccountId(200L);
        row.setCommandType("content.generate_sticker_post");
        row.setStatus(status);
        row.setRequestJson("{\"stickerPlanInput\":" + input + "}");
        row.setResultJson(result);
        return row;
    }

    private void assertInvalid(org.assertj.core.api.ThrowableAssert.ThrowingCallable action) {
        assertThatThrownBy(action)
                .isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.COMMAND_STATUS_INVALID.getCode());
    }
}
