package com.pip.studio.module.publish.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.enums.PublishCommandTypeEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.execution.model.dto.CommandRefDTO;
import com.pip.studio.module.execution.service.CommandService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class LegacyPublishResolutionInputTest {
    private final CommandService commands = mock(CommandService.class);
    private final WorkspaceService workspaces = mock(WorkspaceService.class);
    private final ObjectMapper mapper = new ObjectMapper();
    private final LegacyPublishResolutionService service = new LegacyPublishResolutionService(
            null, null, null, null, null, commands, null, workspaces, null, mapper, null);
    private final WorkspaceRequestContext context = WorkspaceRequestContext.builder()
            .workspaceId(1L).operatorUserId(2L).build();

    @Test
    void recoversValidFrozenEvidence() throws Exception {
        var result = recover(input("package", "unknownLegacy", "checked", 4L, 5L));

        assertThat(result.recordKind()).isEqualTo("package");
        assertThat(result.evidenceReference()).isEqualTo("checked");
    }

    @Test
    void rejectsTamperedFrozenEvidenceBeforeReplayingConfirmation() throws Exception {
        assertThatThrownBy(() -> recover(input("draft", "noEffectConfirmed", "checked", 4L, 5L)))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> recover(input("package", "unknownLegacy", "", 4L, 5L)))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> recover(input("package", "unknownLegacy", "x".repeat(257), 4L, 5L)))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> recover(input("package", "unknownLegacy", "checked", 0L, 5L)))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> recover(input("package", "unknownLegacy", "checked", 4L, -1L)))
                .isInstanceOf(BusinessException.class);
    }

    private com.pip.studio.module.publish.model.vo.LegacyPublishResolveConfirmationVO recover(String json) {
        when(commands.findConfirmedActionRequest(context, PublishCommandTypeEnum.LEGACY_RECORD_RESOLVE.getValue(), "request"))
                .thenReturn(command(json));
        return service.recover(context, "request");
    }

    private String input(String kind, String outcome, String evidence, long contentItemId, long previousId)
            throws Exception {
        var input = mapper.createObjectNode();
        input.put("recordKind", kind).put("recordId", 3L).put("contentItemId", contentItemId)
                .put("accountId", 6L).put("platformKey", "wechat_mp")
                .put("sourceHash", "a".repeat(64)).put("previousResolutionId", previousId)
                .put("outcome", outcome).put("evidenceSource", "platformConsole")
                .put("evidenceReference", evidence).put("note", "");
        return mapper.writeValueAsString(input);
    }

    private CommandRefDTO command(String json) {
        return new CommandRefDTO(7L, 1L, 2L, 6L, PublishCommandTypeEnum.LEGACY_RECORD_RESOLVE.getValue(), null, null, "pending",
                true, null, null, json, null, null, null, null, null, null, null,
                LocalDateTime.now(), null, null);
    }
}
