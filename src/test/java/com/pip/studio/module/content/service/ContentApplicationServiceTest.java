package com.pip.studio.module.content.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.account.model.dto.PlatformAccountShellDTO;
import com.pip.studio.module.content.entity.TbArticle;
import com.pip.studio.module.user.entity.TbUser;
import com.pip.studio.module.user.model.dto.UserRefDTO;
import com.pip.studio.module.content.mapper.TbArticleMapper;
import com.pip.studio.module.content.mapper.TbArticleVersionMapper;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.content.model.dto.ContentCreationPreferenceSnapshotDTO;
import com.pip.studio.module.content.model.dto.ContentDetail;
import com.pip.studio.module.content.model.dto.StickerPostPublishPayloadSnapshot;
import com.pip.studio.module.content.model.dto.StickerPostPublishPayloadResult;
import com.pip.studio.module.content.entity.TbContentBody;
import com.pip.studio.module.content.mapper.TbContentBodyMapper;
import com.pip.studio.module.content.entity.TbContentItem;
import com.pip.studio.module.content.mapper.TbContentItemMapper;
import com.pip.studio.module.content.entity.TbContentRelation;
import com.pip.studio.module.content.mapper.TbContentRelationMapper;
import com.pip.studio.module.content.entity.TbPlatformContentVariant;
import com.pip.studio.module.content.mapper.TbPlatformContentVariantMapper;
import com.pip.studio.module.material.entity.TbMediaAsset;
import com.pip.studio.module.material.model.dto.MediaAssetRefDTO;
import com.pip.studio.module.material.service.MediaAssetService;
import com.pip.studio.module.material.service.ObjectStorageService;
import com.pip.studio.module.workspace.service.WorkspaceService;
import com.pip.studio.module.workspace.entity.TbWorkspace;
import com.pip.studio.module.workspace.entity.TbWorkspaceMember;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ContentApplicationServiceTest {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    @BeforeAll
    static void initMybatisPlusTableInfo() {
        initTableInfo(TbContentItem.class);
        initTableInfo(TbContentBody.class);
        initTableInfo(TbPlatformContentVariant.class);
        initTableInfo(TbMediaAsset.class);
        initTableInfo(TbContentRelation.class);
        initTableInfo(TbArticle.class);
    }

    @Mock
    private TbContentItemMapper contentItemMapper;

    @Mock
    private TbContentBodyMapper contentBodyMapper;

    @Mock
    private TbPlatformContentVariantMapper platformContentVariantMapper;

    @Mock
    private MediaAssetService mediaAssetService;

    @Mock
    private ObjectStorageService objectStorageService;

    @Mock
    private TbContentRelationMapper contentRelationMapper;

    @Mock
    private TbArticleMapper articleMapper;

    @Mock
    private TbArticleVersionMapper articleVersionMapper;

    @Mock
    private WorkspaceService workspaceApplicationService;

    @Mock
    private AuditLogService auditLogApplicationService;

    @Test
    void stickerSourcePreflightRequiresArticleInTargetAccountWorkspace() {
        TbContentItem article = contentItem(501L, ContentService.CONTENT_TYPE_ARTICLE);
        when(contentItemMapper.selectOne(any(LambdaQueryWrapper.class))).thenReturn(article);

        service().validateStickerSourceArticle(new UserRefDTO(9L, "owner", ""), platformAccount(), article.getId());

        ArgumentCaptor<LambdaQueryWrapper> query = ArgumentCaptor.forClass(LambdaQueryWrapper.class);
        verify(contentItemMapper).selectOne(query.capture());
        assertThat(query.getValue().getCustomSqlSegment()).contains("f_workspace_id", "f_id");
        assertThat(query.getValue().getParamNameValuePairs().values()).contains(100L, article.getId());
        verify(workspaceApplicationService).requirePermission(100L, 9L, WorkspacePermissionEnum.CONTENT_READ);
    }

    @Test
    void stickerSourcePreflightRejectsMissingContentReadBeforeFetchingArticle() {
        doThrow(new BusinessException(Code.WORKSPACE_FORBIDDEN)).when(workspaceApplicationService)
                .requirePermission(100L, 9L, WorkspacePermissionEnum.CONTENT_READ);

        assertThatThrownBy(() -> service().validateStickerSourceArticle(
                new UserRefDTO(9L, "owner", ""), platformAccount(), 501L))
                .isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.WORKSPACE_FORBIDDEN.getCode());
        verify(contentItemMapper, never()).selectOne(any());
    }

    @Test
    void stickerSourcePreflightRejectsNonArticle() {
        TbContentItem sticker = contentItem(501L, ContentService.CONTENT_TYPE_STICKER_POST);
        when(contentItemMapper.selectOne(any(LambdaQueryWrapper.class))).thenReturn(sticker);

        assertThatThrownBy(() -> service().validateStickerSourceArticle(
                new UserRefDTO(9L, "owner", ""), platformAccount(), sticker.getId()))
                .isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.STICKER_PARAM_INVALID.getCode());
    }

    @Test
    @SuppressWarnings({"unchecked", "rawtypes"})
    void getContentItemDetailReturnsBodyVariantsMediaAndRelations() {
        TbContentItem item = contentItem(1000L, ContentService.CONTENT_TYPE_STICKER_POST);
        TbContentBody olderBody = body(2000L, "secondary", 1);
        TbContentBody primaryBody = body(2001L, ContentService.BODY_TYPE_PRIMARY, 2);
        TbPlatformContentVariant variant = variant(3000L);
        TbMediaAsset mediaAsset = mediaAsset(5000L);
        TbContentRelation outgoing = relation(4000L, item.getId(), 1002L);
        TbContentRelation incoming = relation(4001L, 1001L, item.getId());

        when(contentItemMapper.selectOne(any(LambdaQueryWrapper.class))).thenReturn(item);
        when(contentBodyMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of(olderBody, primaryBody));
        when(platformContentVariantMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of(variant));
        when(mediaAssetService.listContentMediaAssetRefs(100L, item.getId())).thenReturn(List.of(mediaAssetRef(mediaAsset)));
        when(contentRelationMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of(outgoing), List.of(incoming));

        ContentDetail detail = service().getContentItemDetail(100L, item.getId(), 9L);

        assertThat(detail.getItem().getContentItemId()).isEqualTo(item.getId());
        assertThat(detail.getPrimaryBody().getContentBodyId()).isEqualTo(primaryBody.getId());
        assertThat(detail.getBodies()).extracting("contentBodyId").containsExactly(olderBody.getId(), primaryBody.getId());
        assertThat(detail.getVariants()).extracting("variantId").containsExactly(variant.getId());
        assertThat(detail.getMediaAssets()).containsExactly(mediaAssetRef(mediaAsset));
        assertThat(detail.getOutgoingRelations()).extracting("relationId").containsExactly(outgoing.getId());
        assertThat(detail.getIncomingRelations()).extracting("relationId").containsExactly(incoming.getId());

        ArgumentCaptor<LambdaQueryWrapper> contentItemQueryCaptor = ArgumentCaptor.forClass(LambdaQueryWrapper.class);
        verify(contentItemMapper).selectOne(contentItemQueryCaptor.capture());
        assertThat(contentItemQueryCaptor.getValue().getCustomSqlSegment())
                .contains("f_workspace_id")
                .contains("f_id");

        ArgumentCaptor<LambdaQueryWrapper> relationQueryCaptor = ArgumentCaptor.forClass(LambdaQueryWrapper.class);
        verify(contentRelationMapper, org.mockito.Mockito.times(2)).selectList(relationQueryCaptor.capture());
        assertThat(relationQueryCaptor.getAllValues().get(0).getCustomSqlSegment())
                .contains("f_source_content_item_id");
        assertThat(relationQueryCaptor.getAllValues().get(1).getCustomSqlSegment())
                .contains("f_target_content_item_id");
    }

    @Test
    void getContentItemDetailRejectsNonWorkspaceMemberBeforeReadingContentFacts() {
        doThrow(new BusinessException(Code.WORKSPACE_FORBIDDEN)).when(workspaceApplicationService)
                .requirePermission(100L, 88L, WorkspacePermissionEnum.CONTENT_READ);

        assertThatThrownBy(() -> service().getContentItemDetail(100L, 1000L, 88L))
                .isInstanceOf(BusinessException.class)
                .extracting("codeInt").isEqualTo(Code.WORKSPACE_FORBIDDEN.getCode());

        verify(contentItemMapper, never()).selectOne(any());
        verify(contentBodyMapper, never()).selectList(any());
        verify(contentRelationMapper, never()).selectList(any());
    }

    @Test
    void contentCreationPreferenceSnapshotSummarizesRecentWorkspaceResults() {
        TbArticle first = article(301L, "hotspot_expansion", "professional-clean", "优秀");
        first.setTitle("AI Agent 工作流怎么写成公众号");
        first.setSummary("从热点切入，拆解工具链变化。");
        TbArticle second = article(302L, "hotspot_expansion", "professional-clean", "优秀");
        second.setTitle("普通创作者如何使用 Agent");
        second.setSummary("强调步骤和案例。");
        TbArticle third = article(303L, "manual", "minimal", "可优化");
        third.setTitle("手工选题复盘");
        third.setSummary("复盘历史内容表现。");
        when(articleMapper.selectList(any())).thenReturn(List.of(first, second, third));

        ContentCreationPreferenceSnapshotDTO snapshot = service().contentCreationPreferenceSnapshot(100L, 200L, 5);

        assertThat(snapshot.getWorkspaceId()).isEqualTo(100L);
        assertThat(snapshot.getAccountId()).isEqualTo(200L);
        assertThat(snapshot.getSampleCount()).isEqualTo(3);
        assertThat(snapshot.getSourceTypePreferences()).extracting("value", "count")
                .contains(org.assertj.core.groups.Tuple.tuple("hotspot_expansion", 2));
        assertThat(snapshot.getThemePreferences()).extracting("value", "count")
                .contains(org.assertj.core.groups.Tuple.tuple("professional-clean", 2));
        assertThat(snapshot.getQualityLabelPreferences()).extracting("value", "count")
                .contains(org.assertj.core.groups.Tuple.tuple("优秀", 2));
        assertThat(snapshot.getRecentContents()).extracting("title")
                .containsExactly("AI Agent 工作流怎么写成公众号", "普通创作者如何使用 Agent", "手工选题复盘");
    }

    @Test
    void saveArticleContentVersionAppendsContentBodyAndUpdatesVariant() {
        TbUser user = new TbUser();
        user.setId(9L);
        user.setName("owner");
        PlatformAccountShellDTO account = platformAccount();
        TbWorkspace workspace = new TbWorkspace();
        workspace.setId(100L);
        TbArticle article = new TbArticle();
        article.setId(300L);
        article.setUserId(user.getId());
        article.setAccountId(account.getId());
        article.setTitle("新版文章");
        article.setSummary("新版摘要");
        article.setStatus("draft");
        article.setSourceType("manual");
        article.setSourcePayloadJson("{\"articleId\":300}");
        article.setMarkdownContent("新版正文");
        article.setHtmlContent("");
        article.setThemeName("professional-clean");
        article.setPublishedMediaId("");
        article.setLastTaskId(700L);

        TbContentItem existingItem = contentItem(1000L, ContentService.CONTENT_TYPE_ARTICLE);
        existingItem.setMetaJson("{\"articleId\":300}");
        TbContentBody latestBody = body(2000L, ContentService.BODY_TYPE_PRIMARY, 2);
        TbPlatformContentVariant existingVariant = variant(3000L);

        when(contentItemMapper.selectList(any())).thenReturn(List.of(existingItem));
        when(contentItemMapper.selectOne(any())).thenReturn(existingItem);
        when(contentBodyMapper.selectOne(any())).thenReturn(latestBody);
        when(platformContentVariantMapper.selectOne(any())).thenReturn(existingVariant);
        when(contentItemMapper.update(any(TbContentItem.class), any())).thenReturn(1);
        when(contentBodyMapper.insert(any(TbContentBody.class))).thenReturn(1);
        when(platformContentVariantMapper.updateById(any(TbPlatformContentVariant.class))).thenReturn(1);

        TbContentItem result = service().saveArticleContentVersion(userRef(user), account, article);

        assertThat(result).isSameAs(existingItem);
        ArgumentCaptor<TbContentBody> bodyCaptor = ArgumentCaptor.forClass(TbContentBody.class);
        verify(contentBodyMapper).insert(bodyCaptor.capture());
        TbContentBody body = bodyCaptor.getValue();
        assertThat(body.getId()).isNull();
        assertThat(body.getContentItemId()).isEqualTo(existingItem.getId());
        assertThat(body.getBodyType()).isEqualTo(ContentService.BODY_TYPE_PRIMARY);
        assertThat(body.getVersionNo()).isEqualTo(3);
        assertThat(body.getMarkdownContent()).isEqualTo("新版正文");

        ArgumentCaptor<TbPlatformContentVariant> variantCaptor = ArgumentCaptor.forClass(TbPlatformContentVariant.class);
        verify(platformContentVariantMapper).updateById(variantCaptor.capture());
        TbPlatformContentVariant variant = variantCaptor.getValue();
        assertThat(variant.getId()).isEqualTo(existingVariant.getId());
        assertThat(variant.getTitle()).isEqualTo("新版文章");
        assertThat(variant.getBodyJson()).contains("\"markdownContent\":\"新版正文\"");
    }

    @Test
    void savesArticleStickerRelationWhenStickerPayloadCarriesArticleId() {
        TbUser user = new TbUser();
        user.setId(9L);
        user.setName("owner");
        PlatformAccountShellDTO account = platformAccount();
        TbWorkspace workspace = new TbWorkspace();
        workspace.setId(100L);
        TbArticle article = new TbArticle();
        article.setId(300L);
        article.setUserId(user.getId());
        article.setAccountId(account.getId());
        article.setTitle("源文章");
        article.setStatus("draft");

        AtomicLong contentIds = new AtomicLong(1000L);
        Map<Long, TbContentItem> inserted = new HashMap<>();
        when(articleMapper.selectOne(any())).thenReturn(article);
        when(contentItemMapper.insert(any(TbContentItem.class))).thenAnswer(invocation -> {
            TbContentItem entity = invocation.getArgument(0);
            entity.setId(contentIds.getAndIncrement());
            inserted.put(entity.getId(), entity);
            return 1;
        });
        when(contentItemMapper.selectOne(any())).thenAnswer(invocation -> {
            LambdaQueryWrapper<TbContentItem> query = invocation.getArgument(0);
            query.getSqlSegment();
            return inserted.values().stream().filter(item ->
                    query.getParamNameValuePairs().containsValue(item.getId())).findFirst().orElse(null);
        });
        when(contentBodyMapper.selectOne(any())).thenReturn(null);
        when(contentBodyMapper.insert(any(TbContentBody.class))).thenReturn(1);
        when(platformContentVariantMapper.selectOne(any())).thenReturn(null);
        when(platformContentVariantMapper.insert(any(TbPlatformContentVariant.class))).thenReturn(1);
        when(contentRelationMapper.selectOne(any())).thenReturn(null);
        when(contentRelationMapper.insert(any(TbContentRelation.class))).thenAnswer(invocation -> {
            TbContentRelation relation = invocation.getArgument(0);
            relation.setId(4000L);
            return 1;
        });

        ObjectNode payload = objectNode();
        payload.put("articleId", article.getId());
        payload.put("title", "伴生贴图");
        payload.put("content", "贴图文案");
        payload.set("images", arrayNode());

        StickerPostPublishPayloadResult result = service().saveStickerPostPublishPayload(userRef(user), account, stickerPublishSnapshot(payload, null));
        JsonNode enrichedPayload = result.requestPayload();

        ArgumentCaptor<TbContentRelation> relationCaptor = ArgumentCaptor.forClass(TbContentRelation.class);
        verify(contentRelationMapper).insert(relationCaptor.capture());
        TbContentRelation relation = relationCaptor.getValue();
        assertThat(relation.getWorkspaceId()).isEqualTo(workspace.getId());
        assertThat(relation.getSourceContentItemId()).isEqualTo(1001L);
        assertThat(relation.getTargetContentItemId()).isEqualTo(1000L);
        assertThat(relation.getRelationType()).isEqualTo(ContentService.RELATION_ARTICLE_STICKER_COMPANION);
        assertThat(relation.getRelationJson()).contains("\"source\":\"stickerPostPayload\"");
        assertThat(enrichedPayload.path("sourceContentItemId").asLong()).isEqualTo(1001L);
        assertThat(enrichedPayload.path("contentRelationId").asLong()).isEqualTo(4000L);
        assertThat(enrichedPayload.path("articleId").asLong()).isEqualTo(article.getId());
    }

    @Test
    void reusesExistingArticleStickerRelationWhenPublishPayloadOnlyCarriesStickerContentItemId() {
        TbUser user = new TbUser();
        user.setId(9L);
        user.setName("owner");
        PlatformAccountShellDTO account = platformAccount();
        TbWorkspace workspace = new TbWorkspace();
        workspace.setId(100L);
        TbContentItem stickerItem = new TbContentItem();
        stickerItem.setId(1000L);
        stickerItem.setWorkspaceId(workspace.getId());
        stickerItem.setContentType(ContentService.CONTENT_TYPE_STICKER_POST);
        stickerItem.setTitle("已有贴图");
        TbContentItem articleItem = new TbContentItem();
        articleItem.setId(1001L);
        articleItem.setWorkspaceId(workspace.getId());
        articleItem.setContentType(ContentService.CONTENT_TYPE_ARTICLE);
        articleItem.setMetaJson("{\"articleId\":300}");
        TbContentRelation existingRelation = new TbContentRelation();
        existingRelation.setId(4000L);
        existingRelation.setWorkspaceId(workspace.getId());
        existingRelation.setSourceContentItemId(articleItem.getId());
        existingRelation.setTargetContentItemId(stickerItem.getId());
        existingRelation.setRelationType(ContentService.RELATION_ARTICLE_STICKER_COMPANION);
        existingRelation.setRelationJson("{}");

        when(contentItemMapper.selectOne(any())).thenAnswer(invocation -> {
            LambdaQueryWrapper<TbContentItem> query = invocation.getArgument(0);
            query.getSqlSegment();
            return query.getParamNameValuePairs().containsValue(articleItem.getId()) ? articleItem : stickerItem;
        });
        when(contentItemMapper.update(any(TbContentItem.class), any())).thenReturn(1);
        when(contentBodyMapper.selectOne(any())).thenReturn(null);
        when(contentBodyMapper.insert(any(TbContentBody.class))).thenReturn(1);
        when(platformContentVariantMapper.selectOne(any())).thenReturn(null);
        when(platformContentVariantMapper.insert(any(TbPlatformContentVariant.class))).thenReturn(1);
        when(contentRelationMapper.selectOne(any())).thenReturn(existingRelation);
        when(contentRelationMapper.updateById(any(TbContentRelation.class))).thenReturn(1);

        ObjectNode payload = objectNode();
        payload.put("contentItemId", stickerItem.getId());
        payload.put("title", "伴生贴图");
        payload.put("content", "贴图文案");
        payload.set("images", arrayNode());

        ObjectNode publishResult = objectNode();
        publishResult.put("media_id", "remote-draft-1");
        StickerPostPublishPayloadResult result = service().saveStickerPostPublishPayload(userRef(user), account, stickerPublishSnapshot(payload, publishResult));
        JsonNode enrichedPayload = result.requestPayload();

        ArgumentCaptor<TbContentRelation> relationCaptor = ArgumentCaptor.forClass(TbContentRelation.class);
        verify(contentRelationMapper).updateById(relationCaptor.capture());
        TbContentRelation relation = relationCaptor.getValue();
        assertThat(relation.getSourceContentItemId()).isEqualTo(articleItem.getId());
        assertThat(relation.getTargetContentItemId()).isEqualTo(stickerItem.getId());
        assertThat(relation.getRelationJson()).contains("\"stage\":\"publish\"");
        assertThat(enrichedPayload.path("sourceContentItemId").asLong()).isEqualTo(articleItem.getId());
        assertThat(enrichedPayload.path("contentRelationId").asLong()).isEqualTo(existingRelation.getId());
        assertThat(enrichedPayload.path("articleId").asLong()).isEqualTo(300L);
        verify(workspaceApplicationService).requireWorkspaceMember(100L, 9L);
        verify(workspaceApplicationService, never()).requirePermission(100L, 9L, WorkspacePermissionEnum.CONTENT_WRITE);
    }

    @Test
    void recordStickerImageAssetDelegatesObjectStorageMetadataToMediaService() {
        TbUser user = new TbUser();
        user.setId(9L);
        user.setName("owner");
        PlatformAccountShellDTO account = platformAccount();
        TbWorkspace workspace = new TbWorkspace();
        workspace.setId(100L);
        TbContentItem stickerItem = contentItem(1000L, ContentService.CONTENT_TYPE_STICKER_POST);

        when(contentItemMapper.selectOne(any())).thenReturn(stickerItem);
        TbMediaAsset mediaAsset = mediaAsset(5000L);
        when(mediaAssetService.upsertMediaAssetRef(
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any(),
                any()
        )).thenReturn(mediaAssetRef(mediaAsset));

        MediaAssetRefDTO result = service().recordStickerImageAsset(
                userRef(user),
                account,
                stickerItem.getId(),
                "generatedStickerImage",
                "image.png",
                "image/png",
                1024L,
                "生成一张增长主题贴图",
                "object_storage",
                "pipfile/100/stickers/2026/07/10/image.png",
                "sha256-value",
                1280,
                1707
        );

        assertThat(result).isEqualTo(mediaAssetRef(mediaAsset));
        verify(mediaAssetService).upsertMediaAssetRef(
                any(),
                org.mockito.Mockito.eq(stickerItem.getId()),
                org.mockito.Mockito.eq("image"),
                org.mockito.Mockito.eq("generatedStickerImage"),
                org.mockito.Mockito.eq("image.png"),
                org.mockito.Mockito.eq("image/png"),
                org.mockito.Mockito.eq(1024L),
                org.mockito.Mockito.eq("生成一张增长主题贴图"),
                org.mockito.Mockito.eq("object_storage"),
                org.mockito.Mockito.eq("pipfile/100/stickers/2026/07/10/image.png"),
                org.mockito.Mockito.eq("sha256-value"),
                org.mockito.Mockito.eq(1280),
                org.mockito.Mockito.eq(1707)
        );
    }

    private ContentService service() {
        return new ContentService(
                contentItemMapper,
                contentBodyMapper,
                platformContentVariantMapper,
                contentRelationMapper,
                articleMapper,
                articleVersionMapper,
                mediaAssetService,
                objectStorageService,
                workspaceApplicationService,
                auditLogApplicationService
        );
    }

    private StickerPostPublishPayloadSnapshot stickerPublishSnapshot(JsonNode requestPayload, JsonNode publishResult) {
        return new StickerPostPublishPayloadSnapshot(objectOrEmpty(requestPayload), objectOrEmpty(publishResult));
    }

    private JsonNode objectOrEmpty(JsonNode payload) {
        return payload == null || payload.isNull() ? objectNode() : payload;
    }

    private ObjectNode objectNode() {
        return OBJECT_MAPPER.createObjectNode();
    }

    private ArrayNode arrayNode() {
        return OBJECT_MAPPER.createArrayNode();
    }

    private static void initTableInfo(Class<?> entityType) {
        if (TableInfoHelper.getTableInfo(entityType) == null) {
            TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new Configuration(), ""), entityType);
        }
    }

    private TbWorkspaceMember member() {
        TbWorkspaceMember member = new TbWorkspaceMember();
        member.setWorkspaceId(100L);
        member.setUserId(9L);
        member.setRole(WorkspaceService.ROLE_OWNER);
        member.setStatus(WorkspaceService.STATUS_ACTIVE);
        return member;
    }

    private PlatformAccountShellDTO platformAccount() {
        return PlatformAccountShellDTO.builder()
                .id(200L)
                .workspaceId(100L)
                .platformKey("wechat_mp")
                .platformLabel("微信公众号")
                .name("增长研究所")
                .active(true)
                .topics(List.of("AI", "增长"))
                .build();
    }

    private UserRefDTO userRef(TbUser user) {
        return new UserRefDTO(user.getId(), user.getName(), user.getRole());
    }

    private TbContentItem contentItem(Long contentItemId, String contentType) {
        TbContentItem item = new TbContentItem();
        item.setId(contentItemId);
        item.setWorkspaceId(100L);
        item.setContentType(contentType);
        item.setTitle("内容资产");
        item.setStatus("draft");
        return item;
    }

    private TbContentBody body(Long bodyId, String bodyType, int versionNo) {
        TbContentBody body = new TbContentBody();
        body.setId(bodyId);
        body.setWorkspaceId(100L);
        body.setContentItemId(1000L);
        body.setBodyType(bodyType);
        body.setVersionNo(versionNo);
        body.setTitle("内容正文");
        return body;
    }

    private TbPlatformContentVariant variant(Long variantId) {
        TbPlatformContentVariant variant = new TbPlatformContentVariant();
        variant.setId(variantId);
        variant.setWorkspaceId(100L);
        variant.setContentItemId(1000L);
        variant.setPlatformKey("wechat_mp");
        variant.setVariantType("wechatStickerPost");
        return variant;
    }

    private TbMediaAsset mediaAsset(Long mediaAssetId) {
        TbMediaAsset asset = new TbMediaAsset();
        asset.setId(mediaAssetId);
        asset.setWorkspaceId(100L);
        asset.setContentItemId(1000L);
        asset.setAssetType("image");
        asset.setStatus("active");
        return asset;
    }

    private MediaAssetRefDTO mediaAssetRef(TbMediaAsset asset) {
        return new MediaAssetRefDTO(
                asset.getId(),
                asset.getContentItemId(),
                asset.getPlatformAccountId(),
                asset.getAssetType(),
                asset.getSourceType(),
                asset.getStorageKind(),
                asset.getStorageKey(),
                "",
                asset.getFileName(),
                asset.getContentType(),
                asset.getSizeBytes(),
                asset.getWidth(),
                asset.getHeight(),
                asset.getStatus(),
                asset.getMetaJson()
        );
    }

    private TbContentRelation relation(Long relationId, Long sourceContentItemId, Long targetContentItemId) {
        TbContentRelation relation = new TbContentRelation();
        relation.setId(relationId);
        relation.setWorkspaceId(100L);
        relation.setSourceContentItemId(sourceContentItemId);
        relation.setTargetContentItemId(targetContentItemId);
        relation.setRelationType(ContentService.RELATION_ARTICLE_STICKER_COMPANION);
        relation.setStatus("active");
        return relation;
    }

    private TbArticle article(Long articleId, String sourceType, String themeName, String qualityLabel) {
        TbArticle article = new TbArticle();
        article.setId(articleId);
        article.setWorkspaceId(100L);
        article.setUserId(9L);
        article.setAccountId(200L);
        article.setTitle("文章 " + articleId);
        article.setSummary("摘要 " + articleId);
        article.setStatus("published");
        article.setSourceType(sourceType);
        article.setThemeName(themeName);
        article.setQualityJson("{\"label\":\"" + qualityLabel + "\",\"composite_score\":88}");
        return article;
    }
}
