package com.pip.studio.module.content.service;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.CreationContentTypeEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.content.entity.TbContentBody;
import com.pip.studio.module.content.entity.TbContentItem;
import com.pip.studio.module.content.mapper.TbContentBodyMapper;
import com.pip.studio.module.content.mapper.TbContentItemMapper;
import com.pip.studio.module.content.model.dto.ContentDocumentDTO;
import com.pip.studio.module.content.model.dto.ContentEditSelectionDTO;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** 仅核对精确工作稿选区冻结前的权限和 CAS；不调用模型或数据库。 */
@ExtendWith(MockitoExtension.class)
class ContentEditSelectionSnapshotTest {
    @Mock private TbContentItemMapper items;
    @Mock private TbContentBodyMapper bodies;
    @Mock private ContentDocumentService documents;
    @Mock private ContentDocumentMediaService media;
    @Mock private ContentTextSelectionPatchService patches;
    @Mock private WorkspaceService workspaces;
    @InjectMocks private ContentRevisionService revisions;

    private final WorkspaceRequestContext context = WorkspaceRequestContext.builder()
            .workspaceId(11L).operatorUserId(12L).requestSource("test").build();
    private final ContentDocumentDTO document = new ContentDocumentDTO(2, CreationContentTypeEnum.ARTICLE, null,
            "标题", "", "", List.of(), new com.fasterxml.jackson.databind.ObjectMapper().createObjectNode()
                .put("type", "doc"));
    private final String hash = "a".repeat(64);

    @Test
    void bindsSelectionToTheLockedCurrentWorkingRevision() {
        arrange();
        var path = new ArrayList<>(List.of(0, 0));
        var selected = selection(path, 7L, hash);
        when(patches.replace(document, selected, "原文")).thenReturn(document);
        path.set(0, 1);

        var snapshot = revisions.lockEditSelection(context, selected);

        assertThat(snapshot.workspaceId()).isEqualTo(11L);
        assertThat(snapshot.itemVersion()).isEqualTo(7L);
        assertThat(snapshot.base().contentBodyId()).isEqualTo(43L);
        assertThat(snapshot.base().bodyHash()).isEqualTo(hash);
        assertThat(snapshot.selection().path()).containsExactly(0, 0);
        verify(media).validate(context, document);
        verify(patches).replace(document, selected, "原文");
    }

    @Test
    void rejectsStaleHeadBeforeReadingBody() {
        when(items.lockRevisionHead(11L, 42L)).thenReturn(item());
        assertThatThrownBy(() -> revisions.lockEditSelection(context, selection(List.of(0, 0), 6L, hash)))
                .isInstanceOf(BusinessException.class)
                .satisfies(error -> assertThat(((BusinessException) error).getCodeInt())
                        .isEqualTo(Code.CONTENT_REVISION_CONFLICT.getCode()));
        verify(bodies, never()).selectOne(any());
    }

    @Test
    void rejectsDifferentCurrentWorkingBodyOrHash() {
        arrange();
        assertThatThrownBy(() -> revisions.lockEditSelection(context, selection(List.of(0, 0), 7L, "b".repeat(64))))
                .isInstanceOf(BusinessException.class)
                .satisfies(error -> assertThat(((BusinessException) error).getCodeInt())
                        .isEqualTo(Code.CONTENT_REVISION_CONFLICT.getCode()));
        verify(patches, never()).replace(any(), any(ContentEditSelectionDTO.class), any());
    }

    @Test
    void rejectsAnOldBodyEvenIfItsDocumentAndHashAreStillReadable() {
        var item = item();
        item.setWorkingBodyId(44L);
        when(items.lockRevisionHead(11L, 42L)).thenReturn(item);
        when(bodies.selectOne(any())).thenReturn(body());
        when(documents.read("payload", hash)).thenReturn(document);
        when(documents.contentFormat(document)).thenReturn(ContentDocumentService.CONTENT_FORMAT);
        when(documents.encode(List.of())).thenReturn("[]");

        assertThatThrownBy(() -> revisions.lockEditSelection(context, selection(List.of(0, 0), 7L, hash)))
                .isInstanceOf(BusinessException.class)
                .satisfies(error -> assertThat(((BusinessException) error).getCodeInt())
                        .isEqualTo(Code.CONTENT_REVISION_IMMUTABLE.getCode()));
        verify(patches, never()).replace(any(), any(ContentEditSelectionDTO.class), any());
    }

    private void arrange() {
        when(items.lockRevisionHead(11L, 42L)).thenReturn(item());
        when(bodies.selectOne(any())).thenReturn(body());
        when(documents.read("payload", hash)).thenReturn(document);
        when(documents.contentFormat(document)).thenReturn(ContentDocumentService.CONTENT_FORMAT);
        when(documents.encode(List.of())).thenReturn("[]");
    }

    private ContentEditSelectionDTO selection(List<Integer> path, Long itemVersion, String bodyHash) {
        return new ContentEditSelectionDTO(42L, 43L, itemVersion, 2L, bodyHash, path, 0, 2, "原文");
    }

    private TbContentItem item() {
        var item = new TbContentItem();
        item.setId(42L);
        item.setWorkspaceId(11L);
        item.setRevisionSchemaVersion(1);
        item.setContentType("article");
        item.setVersion(7L);
        item.setDistributionIdentity(42L);
        item.setBriefId(21L);
        item.setNextVersionNo(3);
        item.setWorkingBodyId(43L);
        return item;
    }

    private TbContentBody body() {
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
        body.setTitle("标题");
        body.setSummary("");
        body.setMarkdownContent("");
        body.setPayloadJson("payload");
        body.setBodyHash(hash);
        body.setMediaManifestJson("[]");
        return body;
    }
}
