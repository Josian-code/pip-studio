package com.pip.studio.module.content.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.content.entity.TbArticle;
import com.pip.studio.module.content.entity.TbContentBody;
import com.pip.studio.module.content.entity.TbContentItem;
import com.pip.studio.module.content.mapper.TbArticleMapper;
import com.pip.studio.module.content.mapper.TbContentBodyMapper;
import com.pip.studio.module.content.mapper.TbContentItemMapper;
import com.pip.studio.module.material.service.ImmutableImageService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LegacyContentArticleReviewTest {
    @Mock TbContentItemMapper items;
    @Mock TbContentBodyMapper bodies;
    @Mock ContentDocumentService documents;
    @Mock WorkspaceService workspaces;
    @Mock ImmutableImageService images;
    @Mock TbArticleMapper articles;

    @BeforeEach
    void prepareTableMetadata() {
        for (var entity : List.of(TbContentItem.class, TbContentBody.class)) {
            if (TableInfoHelper.getTableInfo(entity) == null) {
                TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new Configuration(), ""), entity);
            }
        }
    }

    @Test
    void resolvesOnlyVerifiedLegacyItemWithPrimaryBody() {
        when(articles.selectById(13L)).thenReturn(article(2L, 3L));
        when(items.findLegacyArticleContentItemIds(2L, "13")).thenReturn(List.of(19L));
        when(bodies.selectPage(any(Page.class), any())).thenReturn(new Page<TbContentBody>().setRecords(List.of(new TbContentBody())));

        assertThat(service().resolveArticleContentItem(context(), 13L)).isEqualTo(19L);
        verify(workspaces).requirePermission(2L, 3L, WorkspacePermissionEnum.CONTENT_READ);
    }

    @Test
    void rejectsAmbiguousOldArticleMapping() {
        when(articles.selectById(13L)).thenReturn(article(2L, 3L));
        when(items.findLegacyArticleContentItemIds(2L, "13")).thenReturn(List.of(19L, 20L));

        assertThatThrownBy(() -> service().resolveArticleContentItem(context(), 13L))
                .isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.CONTENT_REVISION_INVALID.getCode());
        verify(bodies, never()).selectPage(any(Page.class), any());
    }

    @Test
    void rejectsForeignArticleBeforeReadingContentItems() {
        when(articles.selectById(13L)).thenReturn(article(2L, 7L));

        assertThatThrownBy(() -> service().resolveArticleContentItem(context(), 13L))
                .isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.CONTENT_REVISION_NOT_FOUND.getCode());
        verify(items, never()).findLegacyArticleContentItemIds(any(), any());
    }

    @Test
    void rejectsArticleFromAnotherWorkspaceBeforeReadingContentItems() {
        when(articles.selectById(13L)).thenReturn(article(8L, 3L));

        assertThatThrownBy(() -> service().resolveArticleContentItem(context(), 13L))
                .isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.CONTENT_REVISION_NOT_FOUND.getCode());
        verify(items, never()).findLegacyArticleContentItemIds(any(), any());
    }

    @Test
    void revokedReadPermissionDoesNotProbeOriginalArticle() {
        when(workspaces.requirePermission(2L, 3L, WorkspacePermissionEnum.CONTENT_READ))
                .thenThrow(new BusinessException(Code.WORKSPACE_FORBIDDEN));

        assertThatThrownBy(() -> service().resolveArticleContentItem(context(), 13L))
                .isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.WORKSPACE_FORBIDDEN.getCode());
        verify(articles, never()).selectById(any());
    }

    @Test
    void missingLegacyBodyDoesNotOpenReview() {
        when(articles.selectById(13L)).thenReturn(article(2L, 3L));
        when(items.findLegacyArticleContentItemIds(2L, "13")).thenReturn(List.of(19L));
        when(bodies.selectPage(any(Page.class), any())).thenReturn(new Page<TbContentBody>().setRecords(List.of()));

        assertThatThrownBy(() -> service().resolveArticleContentItem(context(), 13L))
                .isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.CONTENT_REVISION_NOT_FOUND.getCode());
    }

    @Test
    void uniquelyLinkedStickerPlanWithOriginalBodyCanBeReviewed() {
        when(items.findLegacyStickerPlanContentItemIds(2L, 3L, 12L, 4L)).thenReturn(List.of(19L));
        when(items.selectOne(any())).thenReturn(stickerItem(19L));
        when(bodies.selectPage(any(Page.class), any()))
                .thenReturn(new Page<TbContentBody>().setRecords(List.of(new TbContentBody())));

        var result = service().findStickerPlanEvidence(context(), 4L, 12L, null);

        assertThat(result.contentItemId()).isEqualTo(19L);
        assertThat(result.candidateCountAtLeast()).isEqualTo(1);
    }

    @Test
    void multipleLinkedStickerPlansStayAmbiguous() {
        when(items.findLegacyStickerPlanContentItemIds(2L, 3L, null, 4L)).thenReturn(List.of(19L, 20L));

        var result = service().findStickerPlanEvidence(context(), 4L, null, null);

        assertThat(result.contentItemId()).isNull();
        assertThat(result.candidateCountAtLeast()).isEqualTo(2);
        verify(items, never()).selectOne(any());
    }

    @Test
    void stickerPlanWithoutLegacyBodyDoesNotOfferReview() {
        when(items.findLegacyStickerPlanContentItemIds(2L, 3L, null, 4L)).thenReturn(List.of(19L));
        when(items.selectOne(any())).thenReturn(stickerItem(19L));
        when(bodies.selectPage(any(Page.class), any())).thenReturn(new Page<TbContentBody>().setRecords(List.of()));

        var result = service().findStickerPlanEvidence(context(), 4L, null, null);

        assertThat(result.contentItemId()).isNull();
        assertThat(result.candidateCountAtLeast()).isEqualTo(1);
    }

    @Test
    void completedResponseItemIsCheckedEvenWithoutLegacySourceLink() {
        when(items.findLegacyStickerPlanContentItemIds(2L, 3L, 12L, 4L)).thenReturn(List.of());
        when(items.selectOne(any())).thenReturn(stickerItem(19L));
        when(bodies.selectPage(any(Page.class), any()))
                .thenReturn(new Page<TbContentBody>().setRecords(List.of(new TbContentBody())));

        assertThat(service().findStickerPlanEvidence(context(), 4L, 12L, 19L).contentItemId()).isEqualTo(19L);
    }

    @Test
    void unverifiedCompletedItemDoesNotOfferReview() {
        when(items.findLegacyStickerPlanContentItemIds(2L, 3L, 12L, 4L)).thenReturn(List.of());

        var result = service().findStickerPlanEvidence(context(), 4L, 12L, 19L);

        assertThat(result.contentItemId()).isNull();
        assertThat(result.candidateCountAtLeast()).isZero();
    }

    @Test
    void foreignOwnerOrAccountCannotClaimCompletedItem() {
        when(items.findLegacyStickerPlanContentItemIds(2L, 3L, 12L, 4L)).thenReturn(List.of());
        var foreign = stickerItem(19L);
        foreign.setCreateUserId(7L);
        when(items.selectOne(any())).thenReturn(foreign);
        assertThat(service().findStickerPlanEvidence(context(), 4L, 12L, 19L).contentItemId()).isNull();

        foreign.setCreateUserId(3L);
        foreign.setPlatformAccountId(77L);
        assertThat(service().findStickerPlanEvidence(context(), 4L, 12L, 19L).contentItemId()).isNull();
    }

    @Test
    void revokedPermissionDoesNotProbeStickerPlan() {
        when(workspaces.requirePermission(2L, 3L, WorkspacePermissionEnum.CONTENT_READ))
                .thenThrow(new BusinessException(Code.WORKSPACE_FORBIDDEN));

        assertThatThrownBy(() -> service().findStickerPlanEvidence(context(), 4L, null, null))
                .isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.WORKSPACE_FORBIDDEN.getCode());
        verify(items, never()).findLegacyStickerPlanContentItemIds(any(), any(), any(), any());
    }

    private LegacyContentMigrationService service() {
        return new LegacyContentMigrationService(items, bodies, documents, workspaces, images, articles);
    }

    private WorkspaceRequestContext context() {
        return WorkspaceRequestContext.builder().workspaceId(2L).operatorUserId(3L).build();
    }

    private TbArticle article(Long workspaceId, Long userId) {
        var article = new TbArticle();
        article.setWorkspaceId(workspaceId);
        article.setUserId(userId);
        return article;
    }

    private TbContentItem stickerItem(Long id) {
        var item = new TbContentItem();
        item.setId(id);
        item.setWorkspaceId(2L);
        item.setCreateUserId(3L);
        item.setPlatformAccountId(12L);
        item.setContentType(ContentService.CONTENT_TYPE_STICKER_POST);
        return item;
    }

}
