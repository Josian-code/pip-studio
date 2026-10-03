package com.pip.studio.module.execution.service;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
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
class LegacyStickerImageClaimTest {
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
    void frozenImageInputCanBeClaimedOnce() throws Exception {
        JsonNode input = input();
        when(commands.lockLegacyStickerCommand(100L, 900L, "content.generate_media"))
                .thenReturn(command(input, "approved", "{}"));
        when(commands.update(isNull(), any(LambdaUpdateWrapper.class))).thenReturn(1);

        assertThat(service().claimLegacyStickerImage(context(9L), 900L, 200L, input)).isNull();
        verify(commands).update(isNull(), any(LambdaUpdateWrapper.class));
    }

    @Test
    void historicalUnfrozenOrChangedInputCannotCallModel() throws Exception {
        JsonNode input = input();
        TbCommandRequest original = command(input, "approved", "{}");
        original.setRequestJson("{\"promptChars\":12}");
        when(commands.lockLegacyStickerCommand(100L, 900L, "content.generate_media"))
                .thenReturn(original).thenReturn(command(input, "approved", "{}"));

        assertInvalid(() -> service().claimLegacyStickerImage(context(9L), 900L, 200L, input));
        assertInvalid(() -> service().claimLegacyStickerImage(context(9L), 900L, 200L,
                MAPPER.readTree("{\"contentItemId\":700,\"promptHash\":\"different\",\"ratio\":\"1280:1707\"}")));
        verify(commands, never()).update(isNull(), any(LambdaUpdateWrapper.class));
    }

    @Test
    void exactHistoricalHighIntegerCanBeClaimedWithStringIdButChangedInputCannot() throws Exception {
        JsonNode frozen = MAPPER.readTree(
                "{\"contentItemId\":9007199254740993,\"promptHash\":\"abc123\",\"ratio\":\"1280:1707\"}");
        JsonNode current = MAPPER.readTree(
                "{\"contentItemId\":\"9007199254740993\",\"promptHash\":\"abc123\",\"ratio\":\"1280:1707\"}");
        when(commands.lockLegacyStickerCommand(100L, 900L, "content.generate_media"))
                .thenReturn(command(frozen, "approved", "{}"))
                .thenReturn(command(frozen, "approved", "{}"))
                .thenReturn(command(frozen, "approved", "{}"));
        when(commands.update(isNull(), any(LambdaUpdateWrapper.class))).thenReturn(1);

        assertThat(service().claimLegacyStickerImage(context(9L), 900L, 200L, current)).isNull();
        assertInvalid(() -> service().claimLegacyStickerImage(context(9L), 900L, 200L,
                MAPPER.readTree("{\"contentItemId\":\"9007199254740992\","
                        + "\"promptHash\":\"abc123\",\"ratio\":\"1280:1707\"}")));
        assertInvalid(() -> service().claimLegacyStickerImage(context(9L), 900L, 200L,
                MAPPER.readTree("{\"contentItemId\":\"9007199254740993\","
                        + "\"promptHash\":\"different\",\"ratio\":\"1280:1707\"}")));
    }

    @Test
    void unboundHistoricalAccountCannotClaimAnImageButCanSettleAnExistingExecution() throws Exception {
        JsonNode input = input();
        TbCommandRequest pending = command(input, "approved", "{}");
        pending.setActivePlatformAccountId(null);
        TbCommandRequest executing = command(input, "approved", "{\"legacyStickerImagePhase\":\"executing\"}");
        executing.setActivePlatformAccountId(null);
        when(commands.lockLegacyStickerCommand(100L, 900L, "content.generate_media"))
                .thenReturn(pending).thenReturn(executing);
        when(commands.update(isNull(), any(LambdaUpdateWrapper.class))).thenReturn(1);

        assertInvalid(() -> service().claimLegacyStickerImage(context(9L), 900L, 200L, input));
        service().completeLegacyStickerImage(context(9L), 900L, 200L,
                MAPPER.readTree("{\"url\":\"https://example.com/asset.png\"}"));
        verify(commands).update(isNull(), any(LambdaUpdateWrapper.class));
    }

    @Test
    void inFlightResultAndWrongOperatorAreRejected() throws Exception {
        JsonNode input = input();
        when(commands.lockLegacyStickerCommand(100L, 900L, "content.generate_media"))
                .thenReturn(command(input, "approved", "{\"legacyStickerImagePhase\":\"executing\"}"));
        assertInvalid(() -> service().claimLegacyStickerImage(context(9L), 900L, 200L, input));
        assertThatThrownBy(() -> service().claimLegacyStickerImage(context(8L), 900L, 200L, input))
                .isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.COMMAND_NOT_FOUND.getCode());
        verify(commands, never()).update(isNull(), any(LambdaUpdateWrapper.class));
    }

    @Test
    void completedImageReplaysWithoutAnotherClaim() throws Exception {
        JsonNode input = input();
        when(commands.lockLegacyStickerCommand(100L, 900L, "content.generate_media"))
                .thenReturn(command(input, "succeeded",
                        "{\"legacyStickerImagePhase\":\"completed\",\"response\":{\"url\":\"https://example.com/asset.png\",\"name\":\"asset.png\"}}"));

        JsonNode replay = service().claimLegacyStickerImage(context(9L), 900L, 200L, input);
        assertThat(replay.path("url").asText()).endsWith("asset.png");
        verify(commands, never()).update(isNull(), any(LambdaUpdateWrapper.class));
    }

    @Test
    void readOnlyReplayReturnsCompletedResultWithoutClaiming() throws Exception {
        JsonNode input = input();
        when(commands.selectOne(any(LambdaQueryWrapper.class)))
                .thenReturn(command(input, "succeeded",
                        "{\"legacyStickerImagePhase\":\"completed\",\"response\":{\"url\":\"https://example.com/asset.png\","
                                + "\"mediaAssetId\":\"9007199254740993\"}}"));

        JsonNode replay = service().replayLegacyStickerImage(context(9L), 900L, 200L, input);

        assertThat(replay.path("mediaAssetId").asText()).isEqualTo("9007199254740993");
        verify(commands, never()).update(isNull(), any(LambdaUpdateWrapper.class));
    }

    @Test
    void readOnlyReplayOnlyAllowsOriginalBoundInputAndKnownCompletion() throws Exception {
        JsonNode input = input();
        when(commands.selectOne(any(LambdaQueryWrapper.class)))
                .thenReturn(command(input, "approved", "{}"))
                .thenReturn(command(input, "approved", "{\"legacyStickerImagePhase\":\"executing\"}"))
                .thenReturn(command(input, "succeeded",
                        "{\"legacyStickerImagePhase\":\"completed\",\"response\":{\"url\":\"https://example.com/asset.png\"}}"))
                .thenReturn(command(input, "succeeded",
                        "{\"legacyStickerImagePhase\":\"completed\",\"response\":{\"url\":\"https://example.com/asset.png\"}}"))
                .thenReturn(command(input, "succeeded",
                        "{\"legacyStickerImagePhase\":\"completed\",\"response\":{\"url\":\"https://example.com/asset.png\"}}"));

        assertThat(service().replayLegacyStickerImage(context(9L), 900L, 200L, input)).isNull();
        assertInvalid(() -> service().replayLegacyStickerImage(context(9L), 900L, 200L, input));
        assertInvalid(() -> service().replayLegacyStickerImage(context(9L), 900L, 200L,
                MAPPER.readTree("{\"contentItemId\":700,\"promptHash\":\"different\",\"ratio\":\"1280:1707\"}")));
        assertThatThrownBy(() -> service().replayLegacyStickerImage(context(9L), 900L, 201L, input))
                .isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.COMMAND_NOT_FOUND.getCode());
        assertThatThrownBy(() -> service().replayLegacyStickerImage(context(8L), 900L, 200L, input))
                .isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.COMMAND_NOT_FOUND.getCode());
        verify(commands, never()).update(isNull(), any(LambdaUpdateWrapper.class));
    }

    @Test
    void onlyClaimedImageCanComplete() throws Exception {
        JsonNode input = input();
        JsonNode response = MAPPER.readTree("{\"url\":\"https://example.com/asset.png\"}");
        when(commands.lockLegacyStickerCommand(100L, 900L, "content.generate_media"))
                .thenReturn(command(input, "approved", "{\"legacyStickerImagePhase\":\"executing\"}"))
                .thenReturn(command(input, "approved", "{}"));
        when(commands.update(isNull(), any(LambdaUpdateWrapper.class))).thenReturn(1);

        service().completeLegacyStickerImage(context(9L), 900L, 200L, response);
        verify(commands).update(isNull(), any(LambdaUpdateWrapper.class));
        assertInvalid(() -> service().completeLegacyStickerImage(context(9L), 900L, 200L, response));
    }

    private JsonNode input() throws Exception {
        return MAPPER.readTree("{\"contentItemId\":700,\"promptHash\":\"abc123\",\"ratio\":\"1280:1707\"}");
    }

    private TbCommandRequest command(JsonNode input, String status, String result) {
        TbCommandRequest row = new TbCommandRequest();
        row.setId(900L);
        row.setWorkspaceId(100L);
        row.setOperatorUserId(9L);
        row.setActivePlatformAccountId(200L);
        row.setCommandType("content.generate_media");
        row.setStatus(status);
        row.setRequestJson("{\"stickerImageInput\":" + input + "}");
        row.setResultJson(result);
        return row;
    }

    private WorkspaceRequestContext context(Long userId) {
        return WorkspaceRequestContext.builder().workspaceId(100L).operatorUserId(userId).build();
    }

    private CommandService service() {
        return new CommandService(commands, confirmations, jobs, workspaces, audit, briefs, billing);
    }

    private void assertInvalid(org.assertj.core.api.ThrowableAssert.ThrowingCallable action) {
        assertThatThrownBy(action)
                .isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.COMMAND_STATUS_INVALID.getCode());
    }
}
