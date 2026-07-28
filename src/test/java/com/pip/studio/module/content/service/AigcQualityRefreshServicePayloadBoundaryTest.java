package com.pip.studio.module.content.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.code.Code;
import com.pip.studio.module.user.model.dto.UserRefDTO;
import com.pip.studio.module.user.service.UserReferenceService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AigcQualityRefreshServicePayloadBoundaryTest {
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    @Test
    void refreshNowBuildsJacksonPayloadForOwnerQualityRefresh() {
        UserRefDTO user = new UserRefDTO(7L, "tester", "", true);
        UserReferenceService userReferenceService = mock(UserReferenceService.class);
        ContentQualityService aigcService = mock(ContentQualityService.class);
        when(userReferenceService.userRef(7L)).thenReturn(user);
        when(aigcService.refreshArticleQualityForOwner(eq(user), eq(99L), org.mockito.ArgumentMatchers.any(JsonNode.class)))
                .thenReturn(new ContentQualityService.OperationResult(Code.SUCCESS, OBJECT_MAPPER.createObjectNode()));

        boolean refreshed = new AigcQualityRefreshService(userReferenceService, aigcService)
                .refreshNow(7L, 99L, "post_rewrite", "fast");

        ArgumentCaptor<JsonNode> payloadCaptor = ArgumentCaptor.forClass(JsonNode.class);
        verify(aigcService).refreshArticleQualityForOwner(eq(user), eq(99L), payloadCaptor.capture());
        JsonNode payload = payloadCaptor.getValue();
        assertThat(refreshed).isTrue();
        assertThat(payload.get("force_llm").asBoolean()).isTrue();
        assertThat(payload.get("source").asText()).isEqualTo("post_rewrite");
        assertThat(payload.get("ai_taste_mode").asText()).isEqualTo("fast");
    }
}
