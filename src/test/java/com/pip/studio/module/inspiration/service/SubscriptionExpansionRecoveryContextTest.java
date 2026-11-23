package com.pip.studio.module.inspiration.service;

import cn.hutool.crypto.digest.DigestUtil;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.enums.BudgetedGenerationTypeEnum;
import com.pip.studio.common.enums.CreationContentTypeEnum;
import com.pip.studio.common.enums.CreationModeEnum;
import com.pip.studio.common.enums.CreativeSourceScopeEnum;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.account.service.AccountProfileService;
import com.pip.studio.module.ai.model.dto.ManagedTextStepInputDTO;
import com.pip.studio.module.ai.service.ManagedTextModelInvocationService;
import com.pip.studio.module.billing.model.dto.CreationBudgetPolicyDTO;
import com.pip.studio.module.content.model.dto.CreativeBriefInputDTO;
import com.pip.studio.module.content.model.dto.CreativeRequirementMergeDTO;
import com.pip.studio.module.content.service.CreativeBriefService;
import com.pip.studio.module.execution.model.dto.CommandRefDTO;
import com.pip.studio.module.execution.service.CommandService;
import com.pip.studio.module.execution.service.JobService;
import com.pip.studio.module.inspiration.model.dto.InspirationCreationRefDTO;
import com.pip.studio.module.inspiration.model.dto.InspirationSourceContentDTO;
import com.pip.studio.module.inspiration.model.dto.SubscriptionExpansionSessionDTO;
import com.pip.studio.module.inspiration.model.form.SubscriptionExpansionPrepareForm;
import com.pip.studio.module.inspiration.service.content.OriginalContentFetchService;
import com.pip.studio.module.inspiration.service.hotspot.HotspotExpansionSessionService;
import com.pip.studio.module.inspiration.service.subscription.SubscriptionExpansionService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SubscriptionExpansionRecoveryContextTest {
    private static final String REQUEST_ID = "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa";
    private static final WorkspaceRequestContext CONTEXT = WorkspaceRequestContext.builder()
            .workspaceId(11L).operatorUserId(9L).build();
    @Mock private OriginalContentFetchService originalContent;
    @Mock private AccountProfileService profiles;
    @Mock private CreativeBriefService briefs;
    @Mock private ManagedTextModelInvocationService textService;
    @Mock private HotspotExpansionSessionService sessions;
    @Mock private CommandService commands;
    @Mock private JobService jobs;
    @Mock private WorkspaceService workspaces;
    @Spy private ObjectMapper objectMapper = new ObjectMapper();
    @InjectMocks private SubscriptionExpansionService service;

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void recoveryReturnsOriginalFactorsWithoutRecomputingCurrentDefaultsOrExposingSourceAndPrompt(boolean hotspot)
            throws Exception {
        var input = objectMapper.readValue("""
                {"entry":"creation","creationMode":"social","creationMethod":"inspiration",
                 "contentType":"article","accountId":7,"intent":"面向新手介绍跑步",
                 "requirements":{"audience":"新手","writingStyle":""},
                 "sources":[{"kind":"text","text":"PRIVATE_SOURCE"}]}
                """, CreativeBriefInputDTO.class);
        var request = new SubscriptionExpansionPrepareForm(11L, REQUEST_ID, 21L, CreationModeEnum.SOCIAL,
                7L, 2, 3, CreationContentTypeEnum.ARTICLE, "本轮要求", hotspot ? 29L : null, input);
        var reference = JsonPayloads.objectNode().put("sessionId", REQUEST_ID).put("channelItemId", 21L)
                .put("requestHash", "request-hash").put("inputHash", "input-hash");
        if (hotspot) reference.put("hotspotItemId", 29L);
        var budget = new CreationBudgetPolicyDTO(1, 41L, BigDecimal.TEN,
                DigestUtil.sha256Hex(reference.toString()));
        var type = hotspot ? BudgetedGenerationTypeEnum.HOTSPOT_EXPANSION
                : BudgetedGenerationTypeEnum.SUBSCRIPTION_EXPANSION;
        var command = new CommandRefDTO(31L, 11L, 9L, 7L, type.getCommandType(), "web", REQUEST_ID,
                "confirmed", true, "low", null, reference.toString(), null, JsonPayloads.toJsonString(budget),
                null, null, null, null, null, null, null, null);
        var source = new InspirationSourceContentDTO(new InspirationCreationRefDTO(hotspot ? 29L : null,
                21L, "运动新闻", "article"), "https://example.com/item", CreativeSourceScopeEnum.SUMMARY,
                "PRIVATE_SOURCE", false, false);
        var text = new ManagedTextStepInputDTO(1, 5L, "a".repeat(64), "PRIVATE_SYSTEM_PROMPT",
                "PRIVATE_USER_PROMPT", 0.4D);
        var requirements = new CreativeRequirementMergeDTO(input.requirements(), List.of(), List.of(), null, null);
        var session = new SubscriptionExpansionSessionDTO(REQUEST_ID, 11L, 9L, 31L, "request-hash", "input-hash",
                "2026-10-23T00:00:00Z", request, source, null, text, "prepared", "", List.of(), requirements);
        when(commands.findCreationRequest(CONTEXT, REQUEST_ID)).thenReturn(command);
        when(commands.requireCommandRef(11L, 31L)).thenReturn(command);
        when(sessions.requireManaged(11L, 9L, REQUEST_ID, hotspot)).thenReturn(session);
        when(textService.frozenInputHash(text)).thenReturn("input-hash");

        var result = hotspot ? service.recoverHotspot(CONTEXT, REQUEST_ID) : service.recover(CONTEXT, REQUEST_ID);

        assertThat(result.creationContext().expectedIdentityVersion()).isEqualTo(2);
        assertThat(result.creationContext().expectedProfileVersion()).isEqualTo(3);
        assertThat(result.creationContext().input().intent()).isEqualTo(input.intent());
        assertThat(result.creationContext().input().requirements()).isEqualTo(input.requirements());
        assertThat(result.creationContext().requirements()).isSameAs(requirements);
        assertThat(result.creationContext().input().accountId()).isEqualTo("7");
        assertThat(objectMapper.writeValueAsString(result)).doesNotContain("PRIVATE_SOURCE", "PRIVATE_SYSTEM_PROMPT",
                "PRIVATE_USER_PROMPT", "accountProfile");
        verifyNoInteractions(profiles, briefs);
        verify(textService).frozenInputHash(text);
        verifyNoMoreInteractions(textService);

        var legacy = objectMapper.valueToTree(session);
        ((com.fasterxml.jackson.databind.node.ObjectNode) legacy).remove("creationRequirements");
        assertThat(objectMapper.treeToValue(legacy, SubscriptionExpansionSessionDTO.class).creationRequirements()).isNull();
        assertThat(session.withResult("completed", "", List.of()).creationRequirements()).isSameAs(requirements);
    }
}
