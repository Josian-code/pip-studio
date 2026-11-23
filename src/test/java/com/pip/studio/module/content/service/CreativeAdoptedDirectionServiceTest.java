package com.pip.studio.module.content.service;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.enums.CreationSourceKindEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.content.entity.TbCreativeBriefAdoption;
import com.pip.studio.module.content.mapper.TbCreativeBriefAdoptionMapper;
import com.pip.studio.module.content.model.dto.CreativeSourceInputDTO;
import com.pip.studio.module.inspiration.model.dto.HotspotAdoptionSelectionDTO;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import org.junit.jupiter.api.Test;
import java.util.List;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class CreativeAdoptedDirectionServiceTest {
    private final TbCreativeBriefAdoptionMapper records = mock(TbCreativeBriefAdoptionMapper.class);
    private final ObjectMapper mapper = new ObjectMapper();
    private final CreativeAdoptedDirectionService service = new CreativeAdoptedDirectionService(records, mapper);
    private final WorkspaceRequestContext context = WorkspaceRequestContext.builder().workspaceId(11L).operatorUserId(12L).build();
    private final CreativeSourceInputDTO source = new CreativeSourceInputDTO(CreationSourceKindEnum.INSPIRATION,
            21L, 22L, null, null, null, "已选灵感", "", null, "11111111-1111-4111-8111-111111111111");

    @Test void directlySelectedInspirationNeedsNoInventedCreationAngle() throws Exception {
        selected(null, null, "", 22L);
        var result = service.read(context, 31L, source);
        assertThat(result.requestId()).isEqualTo(source.adoptionRequestId());
        assertThat(result.sessionId()).isNull();
        assertThat(result.candidateId()).isNull();
        assertThat(result.adoptedAngle()).isEmpty();
    }

    @Test void generatedDirectionStillRequiresTheAdoptedAngleAndCompleteCandidateIdentity() throws Exception {
        selected("session", 41L, "", 22L);
        assertThatThrownBy(() -> service.read(context, 31L, source)).isInstanceOf(BusinessException.class);
        selected(null, 41L, "方向", 22L);
        assertThatThrownBy(() -> service.read(context, 31L, source)).isInstanceOf(BusinessException.class);
        selected("session", 41L, "采用的方向", 22L);
        assertThat(service.read(context, 31L, source).adoptedAngle()).isEqualTo("采用的方向");
    }

    @Test void missingRecordAndMismatchedSourceAreStillRejected() throws Exception {
        assertThatThrownBy(() -> service.read(context, 31L, source)).isInstanceOf(BusinessException.class);
        selected(null, null, "", 23L);
        assertThatThrownBy(() -> service.read(context, 31L, source)).isInstanceOf(BusinessException.class);
    }

    private void selected(String session, Long candidate, String angle, Long channel) throws Exception {
        var selection = new HotspotAdoptionSelectionDTO(21L, channel, "已选灵感", session, candidate,
                null, null, List.of(), List.of(), List.of(), null, null);
        var payload = mapper.createObjectNode().put("finalAngle", angle);
        payload.set("source", mapper.valueToTree(selection));
        var row = new TbCreativeBriefAdoption();
        row.setWorkspaceId(11L); row.setBriefId(31L); row.setHotspotItemId(21L);
        row.setRequestId(source.adoptionRequestId()); row.setSessionId(session); row.setCandidateId(candidate);
        row.setSelectedJson(mapper.writeValueAsString(payload));
        when(records.selectOne(any(Wrapper.class))).thenReturn(row);
    }
}
