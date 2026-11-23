package com.pip.studio.module.content.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.BudgetedGenerationTypeEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.ai.service.ManagedTextModelInvocationService;
import com.pip.studio.module.content.entity.TbContentBody;
import com.pip.studio.module.content.entity.TbContentEditCandidate;
import com.pip.studio.module.content.entity.TbContentEditInput;
import com.pip.studio.module.content.entity.TbContentItem;
import com.pip.studio.module.content.mapper.TbContentBodyMapper;
import com.pip.studio.module.content.mapper.TbContentEditCandidateMapper;
import com.pip.studio.module.content.mapper.TbContentEditInputMapper;
import com.pip.studio.module.content.mapper.TbContentItemMapper;
import com.pip.studio.module.content.model.dto.ContentEditSelectionDTO;
import com.pip.studio.module.content.model.dto.ContentEditTextRangeDTO;
import com.pip.studio.module.content.service.document.ArticleDocumentCodec;
import com.pip.studio.module.content.service.document.ContentDocumentCodecRegistry;
import com.pip.studio.module.content.service.document.ImageDocumentCodec;
import com.pip.studio.module.execution.model.dto.JobExecutionLeaseDTO;
import com.pip.studio.module.execution.model.dto.JobRefDTO;
import com.pip.studio.module.execution.service.CommandService;
import com.pip.studio.module.execution.service.JobService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import com.baomidou.mybatisplus.core.incrementer.IdentifierGenerator;
import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** 手工固定编码的兼容夹具，不声称来自生产存量；真实 reader/Codec/patch，不调用模型。 */
@ExtendWith(MockitoExtension.class)
class ContentEditFrozenInputCompatibilityTest {
    private static final ValidatorFactory VALIDATION = Validation.buildDefaultValidatorFactory();
    private static final String BODY_HASH = "d78a9838250c9377734599fec1c0dfdb0c3fa45c89959566dce5af85a62fd435";
    private static final String STEP_HASH = "06e9e8b65a3faf7748bc5ce848a801721bf05dd5e8501e42bec1d12fbeae5cd7";
    private static final List<String> INPUT_HASHES = List.of(
            "f1f5420caf02fef70f627ef1a984883c9e8b77d5b0478e4ffb8e4d93f5ef01ea",
            "338035ec422dc3b05a4e60830c5099abcf8bf783d6ae917bc547deb698d48beb",
            "b6b436b2ae77b78f9ea749b1876507b4bd1d249c2a35a3c706d0632328e362b8");
    private static final String DOCUMENT = """
            {"schemaVersion":2,"contentType":"article","presentationSubtype":null,"title":"Title","summary":"","markdown":"","media":[],"richText":{"type":"doc","content":[{"type":"paragraph","content":[{"type":"text","text":"plain"},{"type":"text","text":"bold","marks":[{"type":"bold"}]}]}]}}
            """.strip();
    private static final String STEP = """
            {"schemaVersion":1,"policyId":23,"configurationHash":"bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb","systemPrompt":"system","userPrompt":"revise","temperature":0.3}
            """.strip();

    @Mock private TbContentItemMapper items;
    @Mock private TbContentBodyMapper bodies;
    @Mock private TbContentEditInputMapper inputs;
    @Mock private TbContentEditCandidateMapper candidates;
    @Mock private ContentEditTextInputService compiler;
    @Mock private ContentDocumentMediaService media;
    @Mock private WorkspaceService workspaces;
    @Mock private JobService jobs;
    @Mock private CommandService commands;
    @Mock private IdentifierGenerator identifiers;
    private final ObjectMapper mapper = new ObjectMapper();
    private final ContentDocumentService documents = new ContentDocumentService(mapper, VALIDATION.getValidator(),
            new ContentDocumentCodecRegistry(List.of(new ArticleDocumentCodec(new ContentRichTextService()),
                    new ImageDocumentCodec())));
    private final ContentTextSelectionPatchService patches = new ContentTextSelectionPatchService(documents);
    @Spy private final ManagedTextModelInvocationService text = new ManagedTextModelInvocationService(
            null, null, null, null, null, null, mapper, VALIDATION.getValidator());
    private final WorkspaceRequestContext context = WorkspaceRequestContext.builder()
            .workspaceId(11L).operatorUserId(12L).requestSource("test").build();

    @AfterAll
    static void closeValidation() {
        VALIDATION.close();
    }

    @Test
    void readsFixedOriginalJsonAndHashesWithoutAddingFieldsOrChangingModelInputs() {
        for (int version = 1; version <= 3; version++) {
            var row = row(version);
            when(inputs.findRequest(11L, 12L, "edit-12345")).thenReturn(row);

            var result = revisions().editInputByRequest(context, "edit-12345");

            assertThat(result.inputHash()).isEqualTo(INPUT_HASHES.get(version - 1));
            assertThat(documents.hash(row.getInputJson())).isEqualTo(result.inputHash());
            assertThat(result.input().schemaVersion()).isEqualTo(version);
            assertThat(documents.encode(result.input())).isEqualTo(row.getInputJson());
            assertThat(result.input().executable()).isEqualTo(version != 1);
            if (version != 1) {
                assertThat(result.input().textInput().policyId()).isEqualTo(23L);
                assertThat(result.input().textInputHash()).isEqualTo(STEP_HASH);
                assertThat(result.input().maximumQuotaUnits()).isEqualByComparingTo(BigDecimal.TEN);
            }
        }
        verifyNoInteractions(compiler, commands, jobs, items, bodies);
    }

    @Test
    void rejectsCorruptionMixedVersionsDuplicateFieldsAndUnknownSchemas() {
        for (String raw : List.of(
                frozenJson(2).replace("\"schemaVersion\":2", "\"schemaVersion\":9"),
                frozenJson(2).replace("\"instruction\":", "\"selectionVersion\":null,\"instruction\":"),
                frozenJson(3).replace("\"instruction\":", "\"startOffset\":0,\"instruction\":"),
                frozenJson(3).replace("\"selectionVersion\":2", "\"selectionVersion\":1"),
                frozenJson(3).replace("\"workspaceId\":11", "\"workspaceId\":11,\"workspaceId\":11"),
                frozenJson(3).replace("\"endOffset\":2", "\"endOffset\":1"))) {
            var row = row(3);
            row.setInputJson(raw);
            row.setInputHash(documents.hash(raw));
            when(inputs.findRequest(11L, 12L, "edit-12345")).thenReturn(row);
            invalid(() -> revisions().editInputByRequest(context, "edit-12345"));
        }
        var corrupt = row(2);
        corrupt.setInputHash("0".repeat(64));
        when(inputs.findRequest(11L, 12L, "edit-12345")).thenReturn(corrupt);
        invalid(() -> revisions().editInputByRequest(context, "edit-12345"));
        verifyNoInteractions(compiler, commands, jobs);
    }

    @Test
    void oldSchemaOneCannotBindANewBillableCommand() {
        when(inputs.find(11L, 71L)).thenReturn(row(1));

        assertThatThrownBy(() -> revisions().bindEditCommand(context, 71L, 81L))
                .isInstanceOf(BusinessException.class)
                .satisfies(error -> assertThat(((BusinessException) error).getCodeInt())
                        .isEqualTo(Code.CONTENT_REVISION_INVALID.getCode()));
        verifyNoInteractions(commands, compiler);
        verify(inputs, never()).bindCommand(anyLong(), anyLong(), anyLong());
    }

    @Test
    void freezesTheExactRangeWithSchemaThreeThenReadsTheSameImmutableInput() throws Exception {
        arrangeBody(7L);
        var step = mapper.readValue(STEP, com.pip.studio.module.ai.model.dto.ManagedTextStepInputDTO.class);
        when(compiler.compile(eq(context), any(), eq("revise")))
                .thenReturn(new ContentEditTextInputService.Compiled(step, STEP_HASH, BigDecimal.TEN));
        when(identifiers.nextId(any())).thenReturn(71L);
        when(inputs.insertIfAbsent(any())).thenReturn(1);
        var selection = new ContentEditSelectionDTO(42L, 43L, 7L, 2L, BODY_HASH,
                null, null, null, "inbo", 2, new ContentEditTextRangeDTO(List.of(0), 0, 3, 1, 2));

        assertThat(revisions().freezeEditInput(context, selection, "revise", "edit-12345")).isEqualTo(71L);

        var captured = ArgumentCaptor.forClass(TbContentEditInput.class);
        verify(inputs).insertIfAbsent(captured.capture());
        var stored = captured.getValue();
        assertThat(stored.getInputJson()).isEqualTo(frozenJson(3));
        assertThat(stored.getInputHash()).isEqualTo(INPUT_HASHES.get(2));
        when(inputs.findRequest(11L, 12L, "edit-12345")).thenReturn(stored);
        assertThat(revisions().editInputByRequest(context, "edit-12345").input().selection())
                .isEqualTo(selection);
    }

    @Test void freezesAndReadsWorkspaceCursorInputWithoutManagedBudgetFields() {
        arrangeBody(7L);
        var model = new com.pip.studio.module.ai.model.dto.ModelSelectionPreviewDTO(
                com.pip.studio.common.enums.CreationModelRoleEnum.EXECUTOR,
                com.pip.studio.common.enums.CreationModelSourceEnum.WORKSPACE, 23L, 1L, "a".repeat(64), "用户执行模型", "test",
                com.pip.studio.common.enums.ModelConnectionProtocolEnum.TEXT_OPENAI,
                com.pip.studio.common.enums.ModelSelectionReasonEnum.CONFIGURED, "", null, null);
        var step = new com.pip.studio.module.ai.model.dto.WorkspaceTextStepInputDTO(1, model, "system", "data", 0.3, 4096, 240);
        when(compiler.compile(eq(context), any(), eq("revise"), eq("insertAfter")))
                .thenReturn(new ContentEditTextInputService.Compiled(null, STEP_HASH, null, step));
        when(compiler.workspaceHash(step)).thenReturn(STEP_HASH);
        when(identifiers.nextId(any())).thenReturn(71L);
        when(inputs.insertIfAbsent(any())).thenReturn(1);
        var selection = new ContentEditSelectionDTO(42L, 43L, 7L, 2L, BODY_HASH,
                null, null, null, "", 2, new ContentEditTextRangeDTO(List.of(0), 0, 3, 0, 3));

        revisions().freezeEditInput(context, selection, "revise", "edit-12345", "insertAfter");

        var captured = ArgumentCaptor.forClass(TbContentEditInput.class);
        verify(inputs).insertIfAbsent(captured.capture());
        when(inputs.findRequest(11L, 12L, "edit-12345")).thenReturn(captured.getValue());
        var restored = revisions().editInputByRequest(context, "edit-12345").input();
        assertThat(restored.schemaVersion()).isEqualTo(4);
        assertThat(restored.selection()).isEqualTo(selection);
        assertThat(restored.workspaceInput()).isEqualTo(step);
        assertThat(restored.operation()).isEqualTo("insertAfter");
        assertThat(restored.textInput()).isNull();
        assertThat(restored.maximumQuotaUnits()).isNull();
        verifyNoInteractions(text);
    }

    @Test
    void workerRangeCreatesAFullCandidateWithoutWritingTheWorkingBody() {
        when(inputs.find(11L, 71L)).thenReturn(row(3));
        when(identifiers.nextId(any())).thenReturn(91L);
        when(candidates.insertIfAbsent(any())).thenReturn(1);
        var lease = new JobExecutionLeaseDTO(83L, 11L, 81L, 12L, null,
                BudgetedGenerationTypeEnum.ARTICLE_EDIT.getValue(), "worker", "token", "trace");

        var result = revisions().appendEditCandidate(context, lease, 71L, "new");

        assertThat(result.document().richText().at("/content/0/content/0/text").asText()).isEqualTo("planew");
        assertThat(result.document().richText().at("/content/0/content/1/text").asText()).isEqualTo("ld");
        assertThat(result.adoptedBodyId()).isNull();
        verify(jobs).requireExecutionLease(lease, false);
        verifyNoInteractions(items, bodies, compiler, commands);
    }

    @Test
    void newerManualHeadBlocksAdoptionButLeavesTheRangeCandidateReadable() {
        var document = patches.replaceRange(documents.read(DOCUMENT, BODY_HASH),
                new ContentEditTextRangeDTO(List.of(0), 0, 3, 1, 2), "inbo", "new");
        String json = documents.encode(document);
        var candidate = new TbContentEditCandidate();
        candidate.setId(91L);
        candidate.setWorkspaceId(11L);
        candidate.setCreateUserId(12L);
        candidate.setEditInputId(71L);
        candidate.setJobId(83L);
        candidate.setDocumentJson(json);
        candidate.setDocumentHash(documents.hash(json));
        when(candidates.find(11L, 91L, true)).thenReturn(candidate);
        when(inputs.find(11L, 71L)).thenReturn(row(3));
        when(jobs.findJobRef(83L)).thenReturn(new JobRefDTO(83L, 11L, 81L, null,
                "confirmed:81", "trace", 12L, null, null,
                BudgetedGenerationTypeEnum.ARTICLE_EDIT.getValue(), "completed", "{}", "{}", "",
                1, 1, 300, false, null, null, null));
        when(items.lockRevisionHead(11L, 42L)).thenReturn(item(8L));

        assertThatThrownBy(() -> revisions().adoptEditCandidate(context, 91L, candidate.getDocumentHash(), 8L))
                .isInstanceOf(BusinessException.class)
                .satisfies(error -> assertThat(((BusinessException) error).getCodeInt())
                        .isEqualTo(Code.CONTENT_REVISION_CONFLICT.getCode()));
        assertThat(candidate.getAdoptedBodyId()).isNull();
        assertThat(candidate.getDocumentJson()).isEqualTo(json);
        verify(bodies, never()).insertRevision(any());
        verify(candidates, never()).markAdopted(anyLong(), anyLong(), anyLong());
    }

    private ContentRevisionService revisions() {
        return new ContentRevisionService(items, bodies, inputs, candidates, null, null, null,
                documents, patches, compiler, text, media, workspaces, jobs, commands,
                null, identifiers, VALIDATION.getValidator(), mapper, null, null, null);
    }

    private String frozenJson(int schema) {
        return "{\"schemaVersion\":" + schema + ",\"workspaceId\":11,\"contentItemId\":42,"
                + "\"baseBodyId\":43,\"baseItemVersion\":7,\"baseBodyVersion\":2,\"baseBodyHash\":\"" + BODY_HASH + "\","
                + (schema == 3 ? "" : "\"path\":[0,0],\"startOffset\":0,\"endOffset\":5,")
                + "\"selectedText\":\"" + (schema == 3 ? "inbo" : "plain") + "\",\"instruction\":\"revise\",\"document\":"
                + DOCUMENT + ",\"textInput\":" + (schema == 1 ? "null" : STEP)
                + ",\"textInputHash\":" + (schema == 1 ? "null" : "\"" + STEP_HASH + "\"")
                + ",\"maximumQuotaUnits\":" + (schema == 1 ? "null" : "10")
                + (schema == 3 ? ",\"selectionVersion\":2,\"range\":{\"blockPath\":[0],\"startChildIndex\":0,"
                        + "\"startOffset\":3,\"endChildIndex\":1,\"endOffset\":2}" : "") + "}";
    }

    private TbContentEditInput row(int schema) {
        var row = new TbContentEditInput();
        row.setId(71L);
        row.setWorkspaceId(11L);
        row.setCreateUserId(12L);
        row.setCommandId(81L);
        row.setContentItemId(42L);
        row.setBaseBodyId(43L);
        row.setBaseItemVersion(7L);
        row.setBaseBodyVersion(2L);
        row.setBaseBodyHash(BODY_HASH);
        row.setInputJson(frozenJson(schema));
        row.setInputHash(INPUT_HASHES.get(schema - 1));
        return row;
    }

    private void arrangeBody(Long version) {
        when(items.lockRevisionHead(11L, 42L)).thenReturn(item(version));
        var body = new TbContentBody();
        body.setId(43L);
        body.setWorkspaceId(11L);
        body.setContentItemId(42L);
        body.setSchemaVersion(2);
        body.setBodyType(ContentService.BODY_TYPE_PRIMARY);
        body.setContentFormat(ContentDocumentService.CONTENT_FORMAT);
        body.setVersionNo(2);
        body.setVersion(2L);
        body.setStatus("working");
        body.setTitle("Title");
        body.setSummary("");
        body.setMarkdownContent("");
        body.setPayloadJson(DOCUMENT);
        body.setBodyHash(BODY_HASH);
        body.setMediaManifestJson("[]");
        when(bodies.selectOne(any())).thenReturn(body);
    }

    private TbContentItem item(Long version) {
        var item = new TbContentItem();
        item.setId(42L);
        item.setWorkspaceId(11L);
        item.setRevisionSchemaVersion(1);
        item.setContentType("article");
        item.setVersion(version);
        item.setDistributionIdentity(42L);
        item.setBriefId(21L);
        item.setNextVersionNo(3);
        item.setWorkingBodyId(43L);
        return item;
    }

    private void invalid(Runnable action) {
        assertThatThrownBy(action::run).isInstanceOf(BusinessException.class)
                .satisfies(error -> assertThat(((BusinessException) error).getCodeInt())
                        .isEqualTo(Code.CONTENT_REVISION_DATA_INVALID.getCode()));
    }
}
