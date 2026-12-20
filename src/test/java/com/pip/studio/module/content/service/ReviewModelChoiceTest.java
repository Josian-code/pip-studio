package com.pip.studio.module.content.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.enums.*;
import com.pip.studio.module.ai.model.dto.ModelSelectionPreviewDTO;
import com.pip.studio.module.ai.model.dto.TextModelPriceSpecDTO;
import com.pip.studio.module.ai.service.CreationModelSelectionService;
import com.pip.studio.module.ai.service.MemberModelService;
import com.pip.studio.module.content.model.form.ContentWorkbenchReviewForm;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ReviewModelChoiceTest {
    private final CreationModelSelectionService choices = mock(CreationModelSelectionService.class);
    private final MemberModelService members = mock(MemberModelService.class);
    private final ObjectMapper json = new ObjectMapper();
    private final WorkspaceRequestContext ctx = WorkspaceRequestContext.builder().workspaceId(1L).operatorUserId(2L).build();
    private final ContentWorkbenchReviewService reviews = new ContentWorkbenchReviewService(null, null,
            new ContentDocumentService(json,null,null),null,null,null,null,null,null,mock(WorkspaceService.class),
            null,json,null,null,members,choices,null,null,null);

    private ContentWorkbenchReviewForm input(String operation, String confirmed) {
        return new ContentWorkbenchReviewForm(1L,2L,3L,1L,1L,"a".repeat(64),"test-request",
                operation,"fast","standard",confirmed);
    }

    @Test void standaloneDetectorDoesNotRequireOrReserveText() {
        when(members.detector(ctx)).thenReturn(new MemberModelService.DetectorRef(true,"revision"));
        assertNull(reviews.quote(ctx,input("quality",null)).hash());
        verifyNoInteractions(choices);
    }

    @Test void confirmedMaximumBindsTheChosenModelAndDetectorRevision() {
        var executor = CreationModelRoleEnum.EXECUTOR;
        var price = new TextModelPriceSpecDTO(1,BigDecimal.ONE,null,BigDecimal.ONE,BigDecimal.TEN,List.of("demo"));
        when(choices.selected(ctx,executor)).thenReturn(new ModelSelectionPreviewDTO(executor,CreationModelSourceEnum.MANAGED,
                3L,1L,"b".repeat(64),"demo","demo",ModelConnectionProtocolEnum.TEXT_OPENAI,
                ModelSelectionReasonEnum.CONFIGURED,"",price,null));
        when(members.detector(ctx)).thenReturn(new MemberModelService.DetectorRef(false,""));
        var quote = reviews.quote(ctx,input("humanize",null));
        assertTrue(quote.hash().matches("[a-f0-9]{64}"));
        assertEquals(0, new BigDecimal(quote.maximumUnits()).compareTo(
                price.maximumQuotaUnits().multiply(BigDecimal.valueOf(quote.maximumCalls()))));
        assertEquals(quote,reviews.quote(ctx,input("humanize",quote.hash())));
        when(members.detector(ctx)).thenReturn(new MemberModelService.DetectorRef(true,"revision"));
        assertNotEquals(quote.hash(),reviews.quote(ctx,input("humanize",quote.hash())).hash());
    }
}
