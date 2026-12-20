package com.pip.studio.module.content.service;

import com.pip.studio.module.content.model.dto.ContentDetail;
import com.pip.studio.module.content.model.dto.WorkspaceWorkSummaryDTO;
import com.pip.studio.common.enums.CreationContentTypeEnum;
import com.pip.studio.module.content.model.dto.ArticleMediaContextDTO;
import com.pip.studio.module.content.model.dto.ArticlePublishConfirmationSnapshotDTO;
import com.pip.studio.module.content.model.dto.ArticlePublishSnapshotDTO;
import com.pip.studio.module.content.model.dto.ArticleWorkspaceArticleRefDTO;
import com.pip.studio.module.content.model.dto.ArticleWorkspaceDeleteResultDTO;
import com.pip.studio.module.content.model.dto.ArticleWorkspaceRowDTO;
import com.pip.studio.module.content.model.dto.ContentCreationPreferenceSnapshotDTO;
import com.pip.studio.module.content.model.dto.JobTaskArticleSnapshotDTO;
import com.pip.studio.module.content.model.dto.OperatingBriefContentSummaryDTO;
import com.pip.studio.module.content.model.dto.StickerPostPublishPayloadSnapshot;
import com.pip.studio.module.content.model.dto.StickerPostPublishPayloadResult;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.WorkspacePermissionEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.account.model.dto.PlatformAccountShellDTO;
import com.pip.studio.module.content.entity.TbArticle;
import com.pip.studio.module.content.entity.TbArticleVersion;
import com.pip.studio.module.user.model.dto.UserRefDTO;
import com.pip.studio.module.content.mapper.TbArticleMapper;
import com.pip.studio.module.content.mapper.TbArticleVersionMapper;
import com.pip.studio.module.audit.service.AuditLogService;
import com.pip.studio.module.content.model.form.ContentItemListForm;
import com.pip.studio.module.content.model.vo.ContentBodyVO;
import com.pip.studio.module.content.model.vo.ContentItemDetailVO;
import com.pip.studio.module.content.model.vo.ContentItemListVO;
import com.pip.studio.module.content.model.vo.ContentItemVO;
import com.pip.studio.module.content.model.vo.ContentRelationVO;
import com.pip.studio.module.content.model.vo.MediaAssetVO;
import com.pip.studio.module.content.model.vo.PlatformContentVariantVO;
import com.pip.studio.module.content.entity.TbContentBody;
import com.pip.studio.module.content.mapper.TbContentBodyMapper;
import com.pip.studio.module.content.entity.TbContentItem;
import com.pip.studio.module.content.mapper.TbContentItemMapper;
import com.pip.studio.module.content.entity.TbContentRelation;
import com.pip.studio.module.content.mapper.TbContentRelationMapper;
import com.pip.studio.module.content.entity.TbPlatformContentVariant;
import com.pip.studio.module.content.mapper.TbPlatformContentVariantMapper;
import com.pip.studio.module.material.model.dto.MediaAssetRefDTO;
import com.pip.studio.module.material.service.MediaAssetService;
import com.pip.studio.module.material.service.ObjectStorageService;
import com.pip.studio.module.workspace.service.WorkspaceService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * 内容资产用例服务。
 */
@Service
@RequiredArgsConstructor
public class ContentService {

    public static final String CONTENT_TYPE_ARTICLE = "article";
    public static final String CONTENT_TYPE_STICKER_POST = "stickerPost";
    public static final String RELATION_ARTICLE_STICKER_COMPANION = "articleStickerCompanion";
    public static final String BODY_TYPE_PRIMARY = "primary";
    private static final String PLATFORM_WECHAT_OFFICIAL_ACCOUNT = "wechat_mp";
    private static final String STATUS_DRAFT = "draft";
    private static final String STATUS_ACTIVE = "active";
    /**
     * 文章已进入发布准备状态。
     */
    private static final String STATUS_READY_TO_PUBLISH = "ready_to_publish";
    /**
     * 文章已完成发布状态。
     */
    private static final String STATUS_PUBLISHED = "published";
    /**
     * 文章仍在生成中的状态。
     */
    private static final String STATUS_GENERATING = "generating";
    /**
     * 文章已取消状态。
     */
    private static final String STATUS_CANCELED = "canceled";
    /**
     * 工作台作品列表可展示的文章状态。
     */
    private static final List<String> DASHBOARD_RESULT_STATUSES = List.of("ready", STATUS_READY_TO_PUBLISH, STATUS_PUBLISHED);
    /**
     * 工作区时间展示格式。
     */
    private static final DateTimeFormatter DATE_TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private final TbContentItemMapper contentItemMapper;
    private final TbContentBodyMapper contentBodyMapper;
    private final TbPlatformContentVariantMapper platformContentVariantMapper;
    private final TbContentRelationMapper contentRelationMapper;
    private final TbArticleMapper articleMapper;
    private final TbArticleVersionMapper articleVersionMapper;
    private final MediaAssetService mediaAssetService;
    private final ObjectStorageService objectStorageService;
    private final WorkspaceService workspaceApplicationService;
    private final AuditLogService auditLogApplicationService;

    /** 只读获取中立作品头的标题和摘要。冻结不代表已经发布或仍可修改。 */
    public List<WorkspaceWorkSummaryDTO> recentWorks(Long workspaceId, Long userId, boolean workingOnly,
            LocalDateTime start, LocalDateTime end, int limit) {
        requireContentRead(workspaceId, userId);
        if (limit < 1 || limit > 50) throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        return contentItemMapper.recentWorkHeads(workspaceId, ContentDocumentService.SCHEMA_VERSION, workingOnly,
                start, end, limit).stream().map(item -> {
            String kind = java.util.Arrays.stream(CreationContentTypeEnum.values())
                    .filter(type -> type.getValue().equals(item.getContentType()))
                    .map(CreationContentTypeEnum::getDesc).findFirst().orElse("作品");
            return new WorkspaceWorkSummaryDTO(item.getId().toString(), blankDefault(item.getTitle(), "未命名" + kind),
                    blank(item.getSummary()), item.getContentType(), kind, item.getWorkingBodyId() == null ? "已定稿" : "编辑中",
                    formatDateTime(item.getUpdateTime()));
        }).toList();
    }

    /**
     * 查询内容资产列表。
     *
     * @param query          查询条件
     * @param operatorUserId 操作者用户 ID
     * @return 内容资产列表
     */
    public List<TbContentItem> listContentItems(ContentItemListForm query, Long operatorUserId) {
        requireContentRead(query.getWorkspaceId(), operatorUserId);
        LambdaQueryWrapper<TbContentItem> wrapper = new LambdaQueryWrapper<TbContentItem>()
                .eq(TbContentItem::getWorkspaceId, query.getWorkspaceId())
                .isNull(TbContentItem::getRevisionSchemaVersion)
                .orderByDesc(TbContentItem::getUpdateTime)
                .orderByDesc(TbContentItem::getId);
        if (!blank(query.getContentType()).isBlank()) {
            wrapper.eq(TbContentItem::getContentType, query.getContentType().trim());
        }
        if (!blank(query.getStatus()).isBlank()) {
            wrapper.eq(TbContentItem::getStatus, query.getStatus().trim());
        }
        wrapper.last("limit " + limit(query.getLimit()));
        return contentItemMapper.selectList(wrapper);
    }

    /**
     * 查询内容资产列表并返回 HTTP 展示对象。
     *
     * @param query          查询条件
     * @param operatorUserId 操作者用户 ID
     * @return 内容资产列表响应
     */
    public ContentItemListVO listContentItemsResponse(ContentItemListForm query, Long operatorUserId) {
        return ContentItemListVO.builder()
                .items(listContentItems(query, operatorUserId).stream().map(this::toContentItemVO).toList())
                .build();
    }

    /**
     * 查询内容资产详情。
     *
     * @param workspaceId    工作空间 ID
     * @param contentItemId  内容资产 ID
     * @param operatorUserId 操作者用户 ID
     * @return 内容资产详情
     */
    public ContentDetail getContentItemDetail(Long workspaceId, Long contentItemId, Long operatorUserId) {
        requireContentRead(workspaceId, operatorUserId);
        TbContentItem item = requireContentItem(workspaceId, contentItemId);
        requireLegacyItem(item);
        List<TbContentBody> bodies = contentBodyMapper.selectList(new LambdaQueryWrapper<TbContentBody>()
                .eq(TbContentBody::getWorkspaceId, workspaceId)
                .eq(TbContentBody::getContentItemId, contentItemId)
                .orderByDesc(TbContentBody::getVersionNo)
                .orderByDesc(TbContentBody::getUpdateTime)
                .orderByDesc(TbContentBody::getId));
        List<TbPlatformContentVariant> variants = platformContentVariantMapper.selectList(new LambdaQueryWrapper<TbPlatformContentVariant>()
                .eq(TbPlatformContentVariant::getWorkspaceId, workspaceId)
                .eq(TbPlatformContentVariant::getContentItemId, contentItemId)
                .orderByDesc(TbPlatformContentVariant::getUpdateTime)
                .orderByDesc(TbPlatformContentVariant::getId));
        List<MediaAssetRefDTO> mediaAssets = mediaAssetService.listContentMediaAssetRefs(workspaceId, contentItemId);
        List<TbContentRelation> outgoingRelations = contentRelationMapper.selectList(new LambdaQueryWrapper<TbContentRelation>()
                .eq(TbContentRelation::getWorkspaceId, workspaceId)
                .eq(TbContentRelation::getSourceContentItemId, contentItemId)
                .orderByAsc(TbContentRelation::getCreateTime)
                .orderByAsc(TbContentRelation::getId));
        List<TbContentRelation> incomingRelations = contentRelationMapper.selectList(new LambdaQueryWrapper<TbContentRelation>()
                .eq(TbContentRelation::getWorkspaceId, workspaceId)
                .eq(TbContentRelation::getTargetContentItemId, contentItemId)
                .orderByAsc(TbContentRelation::getCreateTime)
                .orderByAsc(TbContentRelation::getId));
        return ContentDetail.builder()
                .item(toContentItemVO(item))
                .primaryBody(toContentBodyVO(primaryBody(bodies)))
                .bodies(bodies.stream().map(this::toContentBodyVO).toList())
                .variants(variants.stream().map(this::toPlatformContentVariantVO).toList())
                .mediaAssets(mediaAssets)
                .outgoingRelations(outgoingRelations.stream().map(this::toContentRelationVO).toList())
                .incomingRelations(incomingRelations.stream().map(this::toContentRelationVO).toList())
                .build();
    }

    /**
     * 按内容资产 ID 查询详情，并用内容资产所属 Workspace 校验操作者权限。
     *
     * @param contentItemId  内容资产 ID
     * @param operatorUserId 操作者用户 ID
     * @return 内容资产详情
     */
    public ContentDetail getContentItemDetail(Long contentItemId, Long operatorUserId) {
        if (contentItemId == null || contentItemId <= 0) {
            throw new BusinessException(Code.CONTENT_ITEM_NOT_FOUND);
        }
        TbContentItem item = contentItemMapper.selectById(contentItemId);
        if (item == null) {
            throw new BusinessException(Code.CONTENT_ITEM_NOT_FOUND);
        }
        requireContentRead(item.getWorkspaceId(), operatorUserId);
        return getContentItemDetail(item.getWorkspaceId(), item.getId(), operatorUserId);
    }

    /**
     * 查询内容资产详情并返回 HTTP 展示对象。
     *
     * @param workspaceId    工作空间 ID
     * @param contentItemId  内容资产 ID
     * @param operatorUserId 操作者用户 ID
     * @return 内容资产详情响应
     */
    public ContentItemDetailVO getContentItemDetailResponse(Long workspaceId, Long contentItemId, Long operatorUserId) {
        ContentDetail detail = getContentItemDetail(workspaceId, contentItemId, operatorUserId);
        return ContentItemDetailVO.builder()
                .item(detail.getItem())
                .primaryBody(detail.getPrimaryBody())
                .bodies(detail.getBodies())
                .variants(detail.getVariants())
                .mediaAssets(detail.getMediaAssets().stream().map(this::toMediaAssetVO).toList())
                .outgoingRelations(detail.getOutgoingRelations())
                .incomingRelations(detail.getIncomingRelations())
                .build();
    }

    /**
     * 按内容资产 ID 查询详情并返回 HTTP 展示对象。
     *
     * @param contentItemId  内容资产 ID
     * @param operatorUserId 操作者用户 ID
     * @return 内容资产详情响应
     */
    public ContentItemDetailVO getContentItemDetailResponse(Long contentItemId, Long operatorUserId) {
        ContentDetail detail = getContentItemDetail(contentItemId, operatorUserId);
        return ContentItemDetailVO.builder()
                .item(detail.getItem())
                .primaryBody(detail.getPrimaryBody())
                .bodies(detail.getBodies())
                .variants(detail.getVariants())
                .mediaAssets(detail.getMediaAssets().stream().map(this::toMediaAssetVO).toList())
                .outgoingRelations(detail.getOutgoingRelations())
                .incomingRelations(detail.getIncomingRelations())
                .build();
    }

    /**
     * 根据内容资产 ID 解析当前文章编辑器内核使用的编辑器内核文章 ID。
     *
     * @param contentItemId  内容资产 ID
     * @param operatorUserId 操作者用户 ID
     * @return 编辑器内核文章 ID
     */
    public Long requireArticleIdForContentItem(Long contentItemId, Long operatorUserId) {
        if (contentItemId == null || contentItemId <= 0) {
            throw new BusinessException(Code.CONTENT_ITEM_NOT_FOUND);
        }
        TbContentItem item = contentItemMapper.selectById(contentItemId);
        if (item != null) {
            requireContentRead(item.getWorkspaceId(), operatorUserId);
            requireLegacyItem(item);
            Long articleId = articleIdOfContentItem(item);
            if (!CONTENT_TYPE_ARTICLE.equals(item.getContentType()) || articleId == null) {
                throw new BusinessException(Code.CONTENT_ITEM_NOT_FOUND);
            }
            return articleId;
        }
        TbArticle article = articleMapper.selectOne(new LambdaQueryWrapper<TbArticle>()
                .eq(TbArticle::getId, contentItemId)
                .eq(TbArticle::getUserId, operatorUserId)
                .last("limit 1"));
        if (article == null) {
            throw new BusinessException(Code.CONTENT_ITEM_NOT_FOUND);
        }
        ensureArticleContentItem(new UserRefDTO(operatorUserId, "", ""), (PlatformAccountShellDTO) null, toArticlePublishSnapshot(article));
        return article.getId();
    }

    /**
     * 反查编辑器内核文章对应的内容资产 ID。
     *
     * @param articleId      编辑器内核文章 ID
     * @param operatorUserId 操作者用户 ID
     * @return 内容资产 ID，未同步时返回 null
     */
    public Long findArticleContentItemId(Long articleId, Long operatorUserId) {
        if (articleId == null || operatorUserId == null) {
            return null;
        }
        TbArticle article = articleMapper.selectById(articleId);
        if (article == null || !operatorUserId.equals(article.getUserId())) {
            return null;
        }
        Long workspaceId = workspaceApplicationService.ensureDefaultWorkspaceId(operatorUserId, "");
        if (workspaceId == null) {
            return null;
        }
        TbContentItem item = findArticleContentItemBySourceArticle(workspaceId, articleId);
        return item == null ? null : item.getId();
    }

    /**
     * 查询文章媒体处理上下文快照。
     *
     * @param articleId 文章 ID
     * @return 文章媒体上下文，文章不存在时返回 null
     */
    public ArticleMediaContextDTO findArticleMediaContext(Long articleId) {
        if (articleId == null || articleId <= 0) {
            return null;
        }
        return toArticleMediaContext(articleMapper.selectById(articleId));
    }

    /**
     * 查询当前操作者拥有的文章媒体处理上下文快照。
     *
     * @param operatorUserId 操作者用户 ID
     * @param articleId      文章 ID
     * @return 文章媒体上下文，文章不存在或不属于操作者时返回 null
     */
    public ArticleMediaContextDTO findOwnedArticleMediaContext(Long operatorUserId, Long articleId) {
        if (operatorUserId == null) {
            return null;
        }
        ArticleMediaContextDTO article = findArticleMediaContext(articleId);
        if (article == null || !Objects.equals(article.userId(), operatorUserId)) {
            return null;
        }
        return article;
    }

    /**
     * 查询必须存在的文章媒体处理上下文快照。
     *
     * @param articleId 文章 ID
     * @return 文章媒体上下文
     */
    public ArticleMediaContextDTO requireArticleMediaContext(Long articleId) {
        ArticleMediaContextDTO article = findArticleMediaContext(articleId);
        if (article == null) {
            throw new BusinessException(Code.ARTICLE_NOT_FOUND);
        }
        return article;
    }

    /**
     * 查询用户草稿列表并返回跨模块工作区行快照。
     *
     * @param operatorUserId 操作者用户 ID
     * @param accountId      平台账号 ID，为空时不过滤账号
     * @param limit          返回数量限制
     * @return 文章工作区行快照
     */
    public List<ArticleWorkspaceRowDTO> listDraftWorkspaceRows(Long operatorUserId, Long accountId, Integer limit) {
        return articleRows(listDraftArticles(operatorUserId, accountId, limit));
    }

    /**
     * 查询用户发布记录并返回跨模块工作区行快照。
     *
     * @param operatorUserId 操作者用户 ID
     * @param accountId      平台账号 ID，为空时不过滤账号
     * @return 文章工作区行快照
     */
    public List<ArticleWorkspaceRowDTO> listPublishedWorkspaceRows(Long operatorUserId, Long accountId) {
        return articleRows(listPublishedArticles(operatorUserId, accountId));
    }

    /**
     * 查询工作空间作品列表并返回跨模块工作区行快照。
     *
     * @param workspaceId 工作空间 ID
     * @param accountId   平台账号 ID，为空时不过滤账号
     * @param limit       返回数量限制
     * @param offset      起始偏移
     * @return 文章工作区行快照
     */
    public List<ArticleWorkspaceRowDTO> listWorkspaceResultRows(Long workspaceId, Long accountId, Integer limit, Integer offset) {
        if (workspaceId == null) {
            return List.of();
        }
        LambdaQueryWrapper<TbArticle> query = workspaceResultArticleQuery(workspaceId, accountId)
                .orderByDesc(TbArticle::getUpdateTime)
                .last("limit " + Math.max(1, limit == null ? 10 : limit) + " offset " + Math.max(0, offset == null ? 0 : offset));
        return articleRows(articleMapper.selectList(query));
    }

    /**
     * 查询指定时间窗口内更新的工作空间作品行快照。
     *
     * @param workspaceId 工作空间 ID
     * @param start       更新时间开始
     * @param end         更新时间结束
     * @param limit       返回数量限制
     * @return 文章工作区行快照
     */
    public List<ArticleWorkspaceRowDTO> listWorkspaceResultRowsUpdatedBetween(Long workspaceId, LocalDateTime start, LocalDateTime end, Integer limit) {
        if (workspaceId == null) {
            return List.of();
        }
        LambdaQueryWrapper<TbArticle> query = workspaceResultArticleQuery(workspaceId, null)
                .orderByDesc(TbArticle::getUpdateTime)
                .last("limit " + Math.max(1, limit == null ? 10 : limit));
        if (start != null) {
            query.ge(TbArticle::getUpdateTime, start);
        }
        if (end != null) {
            query.le(TbArticle::getUpdateTime, end);
        }
        return articleRows(articleMapper.selectList(query));
    }

    /**
     * 统计工作空间作品数量。
     *
     * @param workspaceId 工作空间 ID
     * @param accountId   平台账号 ID，为空时不过滤账号
     * @return 作品数量
     */
    public long countWorkspaceResults(Long workspaceId, Long accountId) {
        if (workspaceId == null) {
            return 0L;
        }
        Long count = articleMapper.selectCount(workspaceResultArticleQuery(workspaceId, accountId));
        return count == null ? 0L : count;
    }

    /**
     * 汇总工作空间最近内容创作偏好，供灵感拓展等跨模块能力读取历史偏好快照。
     *
     * @param workspaceId 工作空间 ID
     * @param accountId   平台账号 ID，为空时不过滤账号
     * @param limit       采样数量限制
     * @return 内容创作偏好快照
     */
    public ContentCreationPreferenceSnapshotDTO contentCreationPreferenceSnapshot(Long workspaceId, Long accountId, Integer limit) {
        int sampleLimit = Math.max(1, limit == null ? 20 : Math.min(limit, 50));
        List<ArticleWorkspaceRowDTO> rows = listWorkspaceResultRows(workspaceId, accountId, sampleLimit, 0);
        return ContentCreationPreferenceSnapshotDTO.builder()
                .workspaceId(workspaceId)
                .accountId(accountId)
                .sampleCount(rows.size())
                .sourceTypePreferences(preferenceCounts(rows, ArticleWorkspaceRowDTO::getSourceType))
                .themePreferences(preferenceCounts(rows, ArticleWorkspaceRowDTO::getThemeName))
                .qualityLabelPreferences(preferenceCounts(rows, ArticleWorkspaceRowDTO::getQualityLabel))
                .recentContents(rows.stream().limit(10).map(this::recentContentPreference).toList())
                .build();
    }

    /**
     * 查询工作空间草稿列表并返回跨模块工作区行快照。
     *
     * @param workspaceId 工作空间 ID
     * @param accountId   平台账号 ID，为空时不过滤账号
     * @param limit       返回数量限制
     * @return 文章工作区行快照
     */
    public List<ArticleWorkspaceRowDTO> listWorkspaceDraftRows(Long workspaceId, Long accountId, Integer limit) {
        if (workspaceId == null) {
            return List.of();
        }
        LambdaQueryWrapper<TbArticle> query = new LambdaQueryWrapper<TbArticle>()
                .eq(TbArticle::getWorkspaceId, workspaceId)
                .ne(TbArticle::getStatus, STATUS_PUBLISHED)
                .orderByDesc(TbArticle::getUpdateTime)
                .last("limit " + Math.max(1, limit == null ? 10 : limit));
        if (accountId != null) {
            query.eq(TbArticle::getAccountId, accountId);
        }
        return articleRows(articleMapper.selectList(query));
    }

    /**
     * 查询工作空间发布记录并返回跨模块工作区行快照。
     *
     * @param workspaceId 工作空间 ID
     * @param accountId   平台账号 ID，为空时不过滤账号
     * @param limit       返回数量限制
     * @return 文章工作区行快照
     */
    public List<ArticleWorkspaceRowDTO> listWorkspacePublishedRows(Long workspaceId, Long accountId, Integer limit) {
        if (workspaceId == null) {
            return List.of();
        }
        LambdaQueryWrapper<TbArticle> query = new LambdaQueryWrapper<TbArticle>()
                .eq(TbArticle::getWorkspaceId, workspaceId)
                .eq(TbArticle::getStatus, STATUS_PUBLISHED)
                .orderByDesc(TbArticle::getUpdateTime)
                .last("limit " + Math.max(1, limit == null ? 10 : limit));
        if (accountId != null) {
            query.eq(TbArticle::getAccountId, accountId);
        }
        return articleRows(articleMapper.selectList(query));
    }

    /**
     * 统计工作空间当前打开的草稿数量。
     *
     * @param workspaceId 工作空间 ID
     * @return 草稿数量
     */
    public long countWorkspaceOpenDrafts(Long workspaceId) {
        if (workspaceId == null) {
            return 0L;
        }
        Long count = articleMapper.selectCount(new LambdaQueryWrapper<TbArticle>()
                .eq(TbArticle::getWorkspaceId, workspaceId)
                .ne(TbArticle::getStatus, STATUS_PUBLISHED));
        return count == null ? 0L : count;
    }

    /**
     * 查询运营上下文快照使用的最近内容摘要。
     *
     * @param workspaceId        工作空间 ID
     * @param platformAccountId 平台账号 ID，为空时只查询未绑定账号的内容
     * @param limit             返回数量限制
     * @return 内容摘要列表
     */
    public List<OperatingBriefContentSummaryDTO> listOperatingBriefRecentContent(Long workspaceId, Long platformAccountId, Integer limit) {
        if (workspaceId == null) {
            return List.of();
        }
        LambdaQueryWrapper<TbContentItem> wrapper = new LambdaQueryWrapper<TbContentItem>()
                .eq(TbContentItem::getWorkspaceId, workspaceId)
                .isNull(TbContentItem::getRevisionSchemaVersion)
                .orderByDesc(TbContentItem::getUpdateTime)
                .orderByDesc(TbContentItem::getId)
                .last("limit " + Math.max(1, limit == null ? 5 : limit));
        if (platformAccountId == null) {
            wrapper.isNull(TbContentItem::getPlatformAccountId);
        } else {
            wrapper.eq(TbContentItem::getPlatformAccountId, platformAccountId);
        }
        return contentItemMapper.selectList(wrapper).stream()
                .map(this::toOperatingBriefContentSummary)
                .toList();
    }

    /**
     * 查询用户草稿文章 ID。
     *
     * @param operatorUserId 操作者用户 ID
     * @param accountId      平台账号 ID，为空时不过滤账号
     * @return 草稿文章 ID 列表
     */
    public List<Long> listDraftArticleIds(Long operatorUserId, Long accountId) {
        return listDraftArticles(operatorUserId, accountId, null).stream()
                .map(TbArticle::getId)
                .filter(Objects::nonNull)
                .toList();
    }

    /**
     * 查询用户发布记录文章 ID。
     *
     * @param operatorUserId 操作者用户 ID
     * @param accountId      平台账号 ID，为空时不过滤账号
     * @return 已发布文章 ID 列表
     */
    public List<Long> listPublishedArticleIds(Long operatorUserId, Long accountId) {
        return listPublishedArticles(operatorUserId, accountId).stream()
                .map(TbArticle::getId)
                .filter(Objects::nonNull)
                .toList();
    }

    /**
     * 查询文章工作区引用快照。
     *
     * @param articleId 文章 ID
     * @return 文章引用快照，文章不存在时返回 null
     */
    public ArticleWorkspaceArticleRefDTO findArticleWorkspaceRef(Long articleId) {
        TbArticle article = articleId == null ? null : articleMapper.selectById(articleId);
        if (article == null || article.getId() == null) {
            return null;
        }
        return new ArticleWorkspaceArticleRefDTO(
                article.getId(),
                article.getUserId(),
                article.getAccountId(),
                blank(article.getStatus())
        );
    }

    /**
     * 构造文章工作区列表行快照。
     *
     * @param articleIds 文章 ID 列表
     * @return 文章工作区列表行快照
     */
    public List<ArticleWorkspaceRowDTO> articleWorkspaceRowsByIds(List<Long> articleIds) {
        if (articleIds == null || articleIds.isEmpty()) {
            return List.of();
        }
        List<ArticleWorkspaceRowDTO> rows = new ArrayList<>();
        for (Long articleId : articleIds.stream().filter(Objects::nonNull).distinct().toList()) {
            TbArticle article = articleMapper.selectById(articleId);
            if (article != null) {
                rows.add(toArticleWorkspaceRow(article));
            }
        }
        return rows;
    }

    /**
     * 构造文章工作区列表行快照。
     *
     * @param article 文章媒体上下文
     * @return 文章工作区列表行快照
     */
    public ArticleWorkspaceRowDTO articleWorkspaceRow(ArticleMediaContextDTO article) {
        if (article == null || article.articleId() == null) {
            return null;
        }
        return articleWorkspaceRowsByIds(List.of(article.articleId())).stream().findFirst().orElse(null);
    }

    /**
     * 查询任务中心展示用的文章快照。
     *
     * @param workspaceId Job 所属空间
     * @param userId 当前操作者
     * @param articleId 文章 ID
     * @return 任务中心文章快照，文章不存在或不属于当前空间和操作者时返回 null
     */
    public JobTaskArticleSnapshotDTO findJobTaskArticleSnapshot(Long workspaceId, Long userId, Long articleId) {
        if (workspaceId == null || userId == null || articleId == null) return null;
        TbArticle article = articleMapper.selectOne(new LambdaQueryWrapper<TbArticle>()
                .eq(TbArticle::getWorkspaceId, workspaceId).eq(TbArticle::getUserId, userId)
                .eq(TbArticle::getId, articleId));
        if (article == null) {
            return null;
        }
        JsonNode quality = objectValue(article.getQualityJson());
        JsonNode humanizer = objectValue(quality.get("humanizer"));
        return new JobTaskArticleSnapshotDTO(
                article.getId(),
                article.getUserId(),
                blank(article.getTitle()),
                blank(article.getMarkdownContent()),
                publicText(article.getWorkspaceId(), article.getHtmlContent()),
                publicText(article.getWorkspaceId(), article.getSourcePayloadJson()),
                blank(article.getQualityJson()),
                toArticleWorkspaceRow(article),
                textList(humanizer.get("labels"))
        );
    }

    /**
     * 统计用户当前打开的草稿数量。
     *
     * @param operatorUserId 操作者用户 ID
     * @return 草稿数量
     */
    public long countOpenDrafts(Long operatorUserId) {
        if (operatorUserId == null) {
            return 0;
        }
        return articleMapper.selectCount(new LambdaQueryWrapper<TbArticle>()
                .eq(TbArticle::getUserId, operatorUserId)
                .ne(TbArticle::getStatus, STATUS_PUBLISHED));
    }

    /**
     * 删除单篇草稿文章并清理内容侧子数据。
     *
     * @param operatorUserId 操作者用户 ID
     * @param articleId      文章 ID
     * @return 删除结果
     */
    public ArticleWorkspaceDeleteResultDTO deleteDraftWorkspaceArticle(Long operatorUserId, Long articleId) {
        TbArticle article = articleId == null ? null : articleMapper.selectById(articleId);
        if (article == null || !Objects.equals(article.getUserId(), operatorUserId)) {
            return new ArticleWorkspaceDeleteResultDTO(false, "草稿不存在，或你没有权限删除它。", 0);
        }
        if (STATUS_PUBLISHED.equals(article.getStatus())) {
            return new ArticleWorkspaceDeleteResultDTO(false, "已发布记录不能在这里删除。", 0);
        }
        deleteArticleVersions(List.of(article.getId()));
        int deletedRows = articleMapper.delete(new LambdaQueryWrapper<TbArticle>()
                .eq(TbArticle::getId, article.getId())
                .eq(TbArticle::getUserId, operatorUserId)
                .ne(TbArticle::getStatus, STATUS_PUBLISHED));
        if (deletedRows == 1) {
            return new ArticleWorkspaceDeleteResultDTO(true, "草稿已删除。", 1);
        }
        return new ArticleWorkspaceDeleteResultDTO(false, "草稿删除失败，请稍后再试。", 0);
    }

    /**
     * 批量删除草稿文章并清理内容侧子数据。
     *
     * @param operatorUserId 操作者用户 ID
     * @param articleIds     文章 ID 列表
     * @return 删除结果
     */
    public ArticleWorkspaceDeleteResultDTO deleteDraftWorkspaceArticles(Long operatorUserId, List<Long> articleIds) {
        List<TbArticle> drafts = listOwnedArticles(operatorUserId, articleIds).stream()
                .filter(article -> !STATUS_PUBLISHED.equals(article.getStatus()))
                .toList();
        List<Long> draftIds = drafts.stream().map(TbArticle::getId).filter(Objects::nonNull).toList();
        if (draftIds.isEmpty()) {
            return new ArticleWorkspaceDeleteResultDTO(true, "当前草稿箱没有可删除的草稿。", 0);
        }
        deleteArticleVersions(draftIds);
        int deletedCount = articleMapper.delete(new LambdaQueryWrapper<TbArticle>()
                .eq(TbArticle::getUserId, operatorUserId)
                .ne(TbArticle::getStatus, STATUS_PUBLISHED)
                .in(TbArticle::getId, draftIds));
        return new ArticleWorkspaceDeleteResultDTO(true, "已删除 " + deletedCount + " 篇草稿。", deletedCount);
    }

    /**
     * 删除单篇已发布文章记录并清理内容侧子数据。
     *
     * @param operatorUserId 操作者用户 ID
     * @param articleId      文章 ID
     * @param accountId      当前账号 ID，为空时不过滤账号
     * @return 删除结果
     */
    public ArticleWorkspaceDeleteResultDTO deletePublishedWorkspaceRecord(Long operatorUserId, Long articleId, Long accountId) {
        TbArticle article = articleId == null ? null : articleMapper.selectById(articleId);
        if (article == null || !Objects.equals(article.getUserId(), operatorUserId)) {
            return new ArticleWorkspaceDeleteResultDTO(false, "发布记录不存在，或你没有权限删除它。", 0);
        }
        if (accountId != null && !Objects.equals(article.getAccountId(), accountId)) {
            return new ArticleWorkspaceDeleteResultDTO(false, "发布记录不属于当前账号。", 0);
        }
        if (!STATUS_PUBLISHED.equals(article.getStatus())) {
            return new ArticleWorkspaceDeleteResultDTO(false, "只能在这里删除已发布记录。", 0);
        }
        deleteArticleVersions(List.of(article.getId()));
        int deletedRows = articleMapper.delete(new LambdaQueryWrapper<TbArticle>()
                .eq(TbArticle::getId, article.getId())
                .eq(TbArticle::getUserId, operatorUserId)
                .eq(TbArticle::getStatus, STATUS_PUBLISHED));
        if (deletedRows == 1) {
            return new ArticleWorkspaceDeleteResultDTO(true, "发布记录已删除。", 1);
        }
        return new ArticleWorkspaceDeleteResultDTO(false, "发布记录删除失败，请稍后再试。", 0);
    }

    /**
     * 批量删除已发布文章记录并清理内容侧子数据。
     *
     * @param operatorUserId 操作者用户 ID
     * @param articleIds     文章 ID 列表
     * @return 删除结果
     */
    public ArticleWorkspaceDeleteResultDTO deletePublishedWorkspaceRecords(Long operatorUserId, List<Long> articleIds) {
        List<TbArticle> records = listOwnedArticles(operatorUserId, articleIds).stream()
                .filter(article -> STATUS_PUBLISHED.equals(article.getStatus()))
                .toList();
        List<Long> recordIds = records.stream().map(TbArticle::getId).filter(Objects::nonNull).toList();
        if (recordIds.isEmpty()) {
            return new ArticleWorkspaceDeleteResultDTO(true, "当前没有可删除的微信公众号发布记录。", 0);
        }
        deleteArticleVersions(recordIds);
        int deletedCount = articleMapper.delete(new LambdaQueryWrapper<TbArticle>()
                .eq(TbArticle::getUserId, operatorUserId)
                .eq(TbArticle::getStatus, STATUS_PUBLISHED)
                .in(TbArticle::getId, recordIds));
        return new ArticleWorkspaceDeleteResultDTO(true, "已删除 " + deletedCount + " 条微信公众号发布记录。", deletedCount);
    }

    /**
     * 查询文章发布执行快照。
     *
     * @param articleId 文章 ID
     * @return 文章发布执行快照，文章不存在时返回 null
     */
    public ArticlePublishSnapshotDTO findArticlePublishSnapshot(Long articleId) {
        if (articleId == null || articleId <= 0) {
            return null;
        }
        return toArticlePublishSnapshot(articleMapper.selectById(articleId));
    }

    /**
     * 保存文章发布标题和摘要，并返回发布执行快照。
     *
     * @param articleId 文章 ID
     * @param title     发布标题
     * @param summary   发布摘要
     * @return 更新后的文章发布执行快照；文章不存在或标题为空时返回当前快照
     */
    public ArticlePublishSnapshotDTO saveArticlePublishTitle(Long articleId, String title, String summary) {
        TbArticle article = articleId == null ? null : articleMapper.selectById(articleId);
        if (article == null) {
            return null;
        }
        String safeTitle = blank(title).strip();
        if (safeTitle.isBlank()) {
            return toArticlePublishSnapshot(article);
        }
        article.setTitle(safeTitle);
        article.setSummary(blank(summary));
        article.setUpdateTime(LocalDateTime.now());
        articleMapper.updateById(article);
        return toArticlePublishSnapshot(article);
    }

    /**
     * 查询当前操作者拥有的文章发布确认快照。
     *
     * @param operatorUserId  操作者用户 ID
     * @param articleId       文章 ID
     * @param previewDocument 发布预览 HTML
     * @return 发布确认快照，文章不存在或不属于操作者时返回 null
     */
    public ArticlePublishConfirmationSnapshotDTO findOwnedArticlePublishConfirmationSnapshot(Long operatorUserId, Long articleId, String previewDocument) {
        if (operatorUserId == null || articleId == null || articleId <= 0) {
            return null;
        }
        TbArticle article = articleMapper.selectById(articleId);
        if (article == null || !Objects.equals(article.getUserId(), operatorUserId)) {
            return null;
        }
        return toArticlePublishConfirmationSnapshot(article, previewDocument);
    }

    /**
     * 为后台任务查询当前操作者拥有的文章发布确认快照。
     *
     * @param operatorUserId 操作者用户 ID
     * @param articleId      文章 ID
     * @return 发布确认快照，文章不存在或不属于操作者时返回 null
     */
    public ArticlePublishConfirmationSnapshotDTO findOwnedArticlePublishConfirmationSnapshot(Long operatorUserId, Long articleId) {
        return findOwnedArticlePublishConfirmationSnapshot(operatorUserId, articleId, "");
    }

    /**
     * 清空文章封面路径。
     *
     * @param operatorUserId 操作者用户 ID
     * @param articleId      文章 ID
     * @return 更新后的发布确认快照
     */
    public ArticlePublishConfirmationSnapshotDTO clearArticleCover(Long operatorUserId, Long articleId) {
        TbArticle article = requireOwnedArticle(operatorUserId, articleId);
        article.setCoverImagePath("");
        article.setUpdateTime(LocalDateTime.now());
        articleMapper.updateById(article);
        return toArticlePublishConfirmationSnapshot(article, "");
    }

    /**
     * 合并并回写文章来源负载。
     *
     * @param operatorUserId    操作者用户 ID
     * @param articleId         文章 ID
     * @param sourcePayloadJson 本次更新的来源负载 JSON
     * @return 更新后的发布确认快照
     */
    public ArticlePublishConfirmationSnapshotDTO mergeArticleSourcePayload(Long operatorUserId, Long articleId, String sourcePayloadJson) {
        TbArticle article = requireOwnedArticle(operatorUserId, articleId);
        ObjectNode mergedPayload = objectValue(article.getSourcePayloadJson());
        mergedPayload.setAll(objectValue(sourcePayloadJson));
        article.setSourcePayloadJson(toJsonString(mergedPayload, "{}"));
        article.setUpdateTime(LocalDateTime.now());
        articleMapper.updateById(article);
        return toArticlePublishConfirmationSnapshot(article, "");
    }

    /**
     * 合并并回写文章摘要和来源负载。
     *
     * @param operatorUserId    操作者用户 ID
     * @param articleId         文章 ID
     * @param summary           发布摘要
     * @param sourcePayloadJson 本次更新的来源负载 JSON
     * @return 更新后的发布确认快照
     */
    public ArticlePublishConfirmationSnapshotDTO updateArticleSummaryAndMergeSourcePayload(Long operatorUserId, Long articleId, String summary, String sourcePayloadJson) {
        TbArticle article = requireOwnedArticle(operatorUserId, articleId);
        ObjectNode mergedPayload = objectValue(article.getSourcePayloadJson());
        mergedPayload.setAll(objectValue(sourcePayloadJson));
        article.setSummary(blank(summary));
        article.setSourcePayloadJson(toJsonString(mergedPayload, "{}"));
        article.setUpdateTime(LocalDateTime.now());
        articleMapper.updateById(article);
        return toArticlePublishConfirmationSnapshot(article, "");
    }

    /**
     * 将文章标记为可发布状态并回写发布内容摘要。
     *
     * @param articleId      文章 ID
     * @param htmlContent    HTML 正文
     * @param summary        发布摘要
     * @param coverImagePath 封面对象存储 Key
     * @return 更新后的文章发布执行快照
     */
    public ArticlePublishSnapshotDTO markArticleReadyToPublish(Long articleId, String htmlContent, String summary, String coverImagePath) {
        TbArticle article = articleId == null ? null : articleMapper.selectById(articleId);
        if (article == null) {
            throw new BusinessException(Code.ARTICLE_NOT_FOUND);
        }
        article.setHtmlContent(storageText(article.getWorkspaceId(), htmlContent));
        article.setSummary(blank(summary));
        article.setCoverImagePath(normalizeCoverStorageKey(article.getWorkspaceId(), coverImagePath));
        article.setStatus(STATUS_READY_TO_PUBLISH);
        article.setUpdateTime(LocalDateTime.now());
        articleMapper.updateById(article);
        return toArticlePublishSnapshot(article);
    }

    /**
     * 保存旧微信草稿提交结果；published 为历史存储状态，不表示公开发布。
     *
     * @param articleId         文章 ID
     * @param publishedMediaId  外部媒体 ID
     * @return 更新后的文章发布执行快照
     */
    public ArticlePublishSnapshotDTO markArticlePublished(Long articleId, String publishedMediaId) {
        TbArticle article = articleId == null ? null : articleMapper.selectById(articleId);
        if (article == null) {
            throw new BusinessException(Code.ARTICLE_NOT_FOUND);
        }
        article.setStatus(STATUS_PUBLISHED);
        article.setPublishedMediaId(blank(publishedMediaId));
        article.setUpdateTime(LocalDateTime.now());
        articleMapper.updateById(article);
        return toArticlePublishSnapshot(article);
    }

    /**
     * 回写文章封面路径。
     *
     * @param articleId      文章 ID
     * @param coverImagePath 封面对象存储 Key
     */
    public void updateArticleCover(Long articleId, String coverImagePath) {
        TbArticle article = articleId == null ? null : articleMapper.selectById(articleId);
        if (article == null) {
            throw new BusinessException(Code.ARTICLE_NOT_FOUND);
        }
        article.setCoverImagePath(normalizeCoverStorageKey(article.getWorkspaceId(), coverImagePath));
        article.setUpdateTime(LocalDateTime.now());
        articleMapper.updateById(article);
    }

    private String normalizeCoverStorageKey(Long workspaceId, String value) {
        String reference = blank(value);
        if (reference.isBlank()) {
            return "";
        }
        return objectStorageService.storageKey(workspaceId, reference);
    }

    private String storageText(Long workspaceId, String value) {
        String source = value == null ? "" : value;
        if (workspaceId == null || workspaceId <= 0L || source.isBlank() || objectStorageService == null) {
            return source;
        }
        String normalized = objectStorageService.normalizeStorageReferences(workspaceId, source);
        return normalized == null ? source : normalized;
    }

    private String publicText(Long workspaceId, String value) {
        String source = value == null ? "" : value;
        if (workspaceId == null || workspaceId <= 0L || source.isBlank() || objectStorageService == null) {
            return source;
        }
        String resolved = objectStorageService.resolvePublicReferences(workspaceId, source);
        return resolved == null ? source : resolved;
    }

    private String storageJson(Long workspaceId, String value, String defaultValue) {
        return storageText(workspaceId, normalizeJson(value, defaultValue));
    }

    /**
     * 回写文章 HTML 正文、Markdown 正文和摘要。
     *
     * @param articleId       文章 ID
     * @param htmlContent     HTML 正文
     * @param markdownContent Markdown 正文
     * @param summary         文章摘要
     */
    public void updateArticleHtml(Long articleId, String htmlContent, String markdownContent, String summary) {
        TbArticle article = articleId == null ? null : articleMapper.selectById(articleId);
        if (article == null) {
            throw new BusinessException(Code.ARTICLE_NOT_FOUND);
        }
        article.setHtmlContent(storageText(article.getWorkspaceId(), htmlContent));
        article.setMarkdownContent(blank(markdownContent));
        article.setSummary(blank(summary));
        article.setUpdateTime(LocalDateTime.now());
        articleMapper.updateById(article);
    }

    /**
     * 将编辑器内核文章同步为内容资产。
     *
     * @param user    当前用户
     * @param account 平台账号快照
     * @param article 编辑器内核文章
     * @return 内容资产
     */
    @Transactional(rollbackFor = Exception.class)
    public TbContentItem ensureArticleContentItem(UserRefDTO user, PlatformAccountShellDTO account, TbArticle article) {
        if (user == null || user.userId() == null || article == null || article.getId() == null) {
            return null;
        }
        WorkspaceRequestContext context = contextFrom(user, account, "content.article");
        return syncArticleContentItem(user, context, article, false);
    }

    /**
     * 将文章发布快照同步为内容资产。
     *
     * @param user    当前用户引用
     * @param account 平台账号快照
     * @param article 文章发布快照
     * @return 内容资产
     */
    @Transactional(rollbackFor = Exception.class)
    public TbContentItem ensureArticleContentItem(UserRefDTO user, PlatformAccountShellDTO account, ArticlePublishSnapshotDTO article) {
        if (user == null || user.userId() == null || article == null || article.articleId() == null) {
            return null;
        }
        WorkspaceRequestContext context = contextFrom(user, account, "content.article");
        return syncArticleContentItem(user, context, articleEntity(article), false);
    }

    /**
     * 将文章发布快照同步为内容资产并返回内容资产 ID。
     *
     * @param user    当前用户引用
     * @param account 平台账号快照
     * @param article 文章发布快照
     * @return 内容资产 ID；同步失败时返回 null
     */
    @Transactional(rollbackFor = Exception.class)
    public Long ensureArticleContentItemId(UserRefDTO user, PlatformAccountShellDTO account, ArticlePublishSnapshotDTO article) {
        TbContentItem contentItem = ensureArticleContentItem(user, account, article);
        return contentItem == null ? null : contentItem.getId();
    }

    /**
     * 将编辑器内核文章保存为内容资产版本。
     *
     * @param user    当前用户
     * @param account 平台账号快照
     * @param article 编辑器内核文章
     * @return 内容资产
     */
    @Transactional(rollbackFor = Exception.class)
    public TbContentItem saveArticleContentVersion(UserRefDTO user, PlatformAccountShellDTO account, TbArticle article) {
        if (user == null || user.userId() == null || article == null || article.getId() == null) {
            return null;
        }
        WorkspaceRequestContext context = contextFrom(user, account, "content.article.version");
        return syncArticleContentItem(user, context, article, true);
    }

    private TbContentItem syncArticleContentItem(UserRefDTO user, WorkspaceRequestContext context, TbArticle article, boolean appendBodyVersion) {
        TbContentItem item = findArticleContentItemBySourceArticle(context.getWorkspaceId(), article.getId());
        String beforeStatus = item == null ? null : item.getStatus();
        if (item == null) {
            item = new TbContentItem();
            item.setWorkspaceId(context.getWorkspaceId());
            item.setCreateUserId(user.userId());
        }
        item.setPlatformAccountId(context.getActivePlatformAccountId());
        item.setContentType(CONTENT_TYPE_ARTICLE);
        item.setTitle(blankDefault(article.getTitle(), "未命名文章"));
        item.setSummary(blank(article.getSummary()));
        item.setStatus(blankDefault(article.getStatus(), STATUS_DRAFT));
        item.setSourceType(blankDefault(article.getSourceType(), "article"));
        item.setSourceJson(storageJson(context.getWorkspaceId(), article.getSourcePayloadJson(), "{}"));
        item.setLastJobId(article.getLastTaskId());
        item.setMetaJson(articleMetaJson(article));
        item.setUpdateUserId(user.userId());
        saveItem(item);

        saveArticleBody(context, item, article, appendBodyVersion);
        upsertArticleVariant(context, item, article);
        recordAudit(context, item, beforeStatus, item.getStatus());
        return item;
    }

    /**
     * 保存公众号贴图规划为内容资产。
     *
     * @param user           当前用户
     * @param account        平台账号快照
     * @param requestPayload 规划请求
     * @param plan           规划结果
     * @return 内容资产
     */
    @Transactional(rollbackFor = Exception.class)
    TbContentItem saveStickerPostPlan(UserRefDTO user, PlatformAccountShellDTO account, JsonNode requestPayload, JsonNode plan) {
        if (user == null || user.userId() == null || plan == null || !plan.isObject()) {
            return null;
        }
        WorkspaceRequestContext context = contextFrom(user, account, "content.sticker.plan");
        TbContentItem item = upsertStickerItem(context, null, planTitle(plan), planSummary(plan), STATUS_DRAFT, requestPayload, plan);
        ensureStickerSourceArticleRelation(context, user, account, requestPayload, null, item, "plan");
        upsertStickerBody(context, item, planTitle(plan), planSummary(plan), blank(plan.get("caption")), tagsJson(plan.get("tags")), plan, requestPayload, STATUS_ACTIVE);
        upsertStickerVariant(context, item, planTitle(plan), "plan", plan, STATUS_DRAFT, "");
        recordStickerImages(context, item.getId(), plan.get("images"), "plannedImage", "");
        return item;
    }

    /**
     * 保存公众号贴图发布 payload 为内容资产。
     *
     * @param user           当前用户
     * @param account        平台账号快照
     * @param snapshot 发布事实写入快照
     * @return 内容资产
     */
    @Transactional(rollbackFor = Exception.class)
    public StickerPostPublishPayloadResult saveStickerPostPublishPayload(UserRefDTO user, PlatformAccountShellDTO account, StickerPostPublishPayloadSnapshot snapshot) {
        ObjectNode requestPayload = objectValue(snapshot == null ? null : snapshot.requestPayload());
        ObjectNode publishResult = objectValue(snapshot == null ? null : snapshot.publishResult());
        TbContentItem contentItem = saveStickerPostPublishPayload(user, account, requestPayload, publishResult);
        return new StickerPostPublishPayloadResult(contentItemId(contentItem), requestPayload);
    }

    /**
     * 保存公众号贴图发布 payload 为内容资产。
     *
     * @param user     当前用户引用
     * @param account  平台账号快照
     * @param snapshot 发布事实写入快照
     * @return 内容资产写入结果
     */
    @Transactional(rollbackFor = Exception.class)
    private TbContentItem saveStickerPostPublishPayload(UserRefDTO user, PlatformAccountShellDTO account, JsonNode requestPayload, JsonNode publishResult) {
        if (user == null || user.userId() == null || requestPayload == null) {
            return null;
        }
        // 远端结果属于已执行 Job 的事实回写；创作权限在远端调用前的首次保存中核对。
        boolean beforeDispatch = isEmptyObject(publishResult);
        WorkspaceRequestContext context = contextFrom(user, account, "content.sticker.publish",
                beforeDispatch ? WorkspacePermissionEnum.CONTENT_WRITE : null);
        Long contentItemId = longValue(firstNotBlank(requestPayload.get("contentItemId"), requestPayload.get("content_item_id")));
        ObjectNode plan = objectValue(requestPayload.get("plan"));
        String title = blankDefault(requestPayload.get("title"), planTitle(plan));
        String caption = blankDefault(firstNotBlank(requestPayload.get("content"), requestPayload.get("caption")), planSummary(plan));
        String status = isEmptyObject(publishResult) ? STATUS_DRAFT : "wechatDraftCreated";
        TbContentItem item = upsertStickerItem(context, contentItemId, title, caption, status, requestPayload, plan);
        ensureStickerSourceArticleRelation(context, user, account, requestPayload, publishResult, item, "publish");
        upsertStickerBody(context, item, title, caption, caption, tagsJson(firstNotBlank(requestPayload.get("tags"), plan.get("tags"))), plan, requestPayload, STATUS_ACTIVE);
        String externalRefId = publishResult == null ? "" : blank(publishResult.get("media_id"));
        upsertStickerVariant(context, item, title, "wechatImageDraft", isEmptyObject(publishResult) ? requestPayload : publishResult, status, externalRefId);
        recordStickerImages(context, item.getId(), requestPayload.get("images"), "stickerPostImage", "");
        return item;
    }

    /**
     * 记录贴图图片媒体资产和真实存储位置。
     *
     * @param user          当前用户
     * @param account       平台账号快照
     * @param contentItemId 内容资产 ID，可为空
     * @param sourceType    来源类型
     * @param fileName      文件名
     * @param contentType   内容类型
     * @param sizeBytes     字节大小
     * @param prompt        生成提示词
     * @param storageKind   存储类型
     * @param storageKey    存储 Key
     * @param checksum      校验和
     * @param width         图片宽度
     * @param height        图片高度
     * @return 媒体资产
     */
    @Transactional(rollbackFor = Exception.class)
    public MediaAssetRefDTO recordStickerImageAsset(
            UserRefDTO user,
            PlatformAccountShellDTO account,
            Long contentItemId,
            String sourceType,
            String fileName,
            String contentType,
            Long sizeBytes,
            String prompt,
            String storageKind,
            String storageKey,
            String checksum,
            Integer width,
            Integer height
    ) {
        if (user == null || user.userId() == null || blank(storageKey).isBlank()) {
            return null;
        }
        WorkspaceRequestContext context = contextFrom(user, account, "content.sticker.media");
        Long safeContentItemId = contentItemId == null || findContentItem(context.getWorkspaceId(), contentItemId) == null ? null : contentItemId;
        return mediaAssetService.upsertMediaAssetRef(context, safeContentItemId, "image", sourceType, fileName, contentType, sizeBytes, prompt, storageKind, storageKey, checksum, width, height);
    }

    private void saveArticleBody(WorkspaceRequestContext context, TbContentItem item, TbArticle article, boolean appendVersion) {
        TbContentBody latestBody = findPrimaryBody(context.getWorkspaceId(), item.getId());
        TbContentBody body = appendVersion ? null : latestBody;
        if (body == null) {
            body = new TbContentBody();
            body.setWorkspaceId(context.getWorkspaceId());
            body.setContentItemId(item.getId());
            body.setBodyType(BODY_TYPE_PRIMARY);
            body.setVersionNo(nextBodyVersion(latestBody));
            body.setCreateUserId(context.getOperatorUserId());
        }
        body.setContentFormat(blank(article.getHtmlContent()).isBlank() ? "markdown" : "html");
        body.setTitle(blankDefault(article.getTitle(), "未命名文章"));
        body.setSummary(blank(article.getSummary()));
        body.setMarkdownContent(blank(article.getMarkdownContent()));
        body.setHtmlContent(storageText(context.getWorkspaceId(), article.getHtmlContent()));
        body.setCaption("");
        body.setTagsJson("[]");
        body.setPlanJson("{}");
        body.setPayloadJson(storageJson(context.getWorkspaceId(), article.getSourcePayloadJson(), "{}"));
        body.setStatus(STATUS_ACTIVE);
        body.setMetaJson("{}");
        body.setUpdateUserId(context.getOperatorUserId());
        saveBody(body);
    }

    private void upsertArticleVariant(WorkspaceRequestContext context, TbContentItem item, TbArticle article) {
        ObjectNode bodyJson = objectNode();
        bodyJson.put("title", blankDefault(article.getTitle(), "未命名文章"));
        bodyJson.put("summary", blank(article.getSummary()));
        bodyJson.put("markdownContent", blank(article.getMarkdownContent()));
        bodyJson.put("htmlContent", storageText(context.getWorkspaceId(), article.getHtmlContent()));
        bodyJson.put("themeName", blank(article.getThemeName()));
        bodyJson.put("contentFormat", blank(article.getHtmlContent()).isBlank() ? "markdown" : "html");
        TbPlatformContentVariant variant = findVariant(context.getWorkspaceId(), item.getId(), context.getActivePlatformAccountId(), PLATFORM_WECHAT_OFFICIAL_ACCOUNT, "wechatArticle");
        if (variant == null) {
            variant = new TbPlatformContentVariant();
            variant.setWorkspaceId(context.getWorkspaceId());
            variant.setContentItemId(item.getId());
            variant.setPlatformAccountId(context.getActivePlatformAccountId());
            variant.setPlatformKey(PLATFORM_WECHAT_OFFICIAL_ACCOUNT);
            variant.setVariantType("wechatArticle");
            variant.setCreateUserId(context.getOperatorUserId());
        }
        variant.setTitle(blankDefault(article.getTitle(), "未命名文章"));
        variant.setBodyFormat(blank(article.getHtmlContent()).isBlank() ? "markdown" : "html");
        variant.setBodyJson(storageText(context.getWorkspaceId(), toJsonString(bodyJson, "{}")));
        variant.setStatus(blankDefault(article.getStatus(), STATUS_DRAFT));
        variant.setExternalRefId(blank(article.getPublishedMediaId()));
        variant.setMetaJson("{}");
        variant.setUpdateUserId(context.getOperatorUserId());
        saveVariant(variant);
    }

    private ContentItemVO toContentItemVO(TbContentItem item) {
        return ContentItemVO.builder()
                .contentItemId(item.getId())
                .workspaceId(item.getWorkspaceId())
                .platformAccountId(item.getPlatformAccountId())
                .contentType(item.getContentType())
                .title(item.getTitle())
                .summary(item.getSummary())
                .status(item.getStatus())
                .sourceType(item.getSourceType())
                .sourceJson(publicText(item.getWorkspaceId(), item.getSourceJson()))
                .lastJobId(item.getLastJobId())
                .metaJson(publicText(item.getWorkspaceId(), item.getMetaJson()))
                .createTime(item.getCreateTime())
                .updateTime(item.getUpdateTime())
                .build();
    }

    private OperatingBriefContentSummaryDTO toOperatingBriefContentSummary(TbContentItem item) {
        return new OperatingBriefContentSummaryDTO(
                item.getId(),
                blank(item.getContentType()),
                blank(item.getTitle()),
                blank(item.getSummary()),
                blank(item.getStatus())
        );
    }

    private ContentBodyVO toContentBodyVO(TbContentBody body) {
        if (body == null) {
            return null;
        }
        return ContentBodyVO.builder()
                .contentBodyId(body.getId())
                .contentItemId(body.getContentItemId())
                .bodyType(body.getBodyType())
                .contentFormat(body.getContentFormat())
                .title(body.getTitle())
                .summary(body.getSummary())
                .markdownContent(body.getMarkdownContent())
                .htmlContent(publicText(body.getWorkspaceId(), body.getHtmlContent()))
                .caption(body.getCaption())
                .tagsJson(body.getTagsJson())
                .planJson(publicText(body.getWorkspaceId(), body.getPlanJson()))
                .payloadJson(publicText(body.getWorkspaceId(), body.getPayloadJson()))
                .versionNo(body.getVersionNo())
                .status(body.getStatus())
                .updateTime(body.getUpdateTime())
                .build();
    }

    private PlatformContentVariantVO toPlatformContentVariantVO(TbPlatformContentVariant variant) {
        return PlatformContentVariantVO.builder()
                .variantId(variant.getId())
                .contentItemId(variant.getContentItemId())
                .platformAccountId(variant.getPlatformAccountId())
                .platformKey(variant.getPlatformKey())
                .variantType(variant.getVariantType())
                .title(variant.getTitle())
                .bodyFormat(variant.getBodyFormat())
                .bodyJson(publicText(variant.getWorkspaceId(), variant.getBodyJson()))
                .status(variant.getStatus())
                .externalRefId(variant.getExternalRefId())
                .build();
    }

    private ArticleMediaContextDTO toArticleMediaContext(TbArticle article) {
        if (article == null || article.getId() == null) {
            return null;
        }
        return new ArticleMediaContextDTO(
                article.getId(),
                article.getWorkspaceId(),
                article.getUserId(),
                article.getAccountId(),
                blank(article.getTitle()),
                blank(article.getStatus()),
                blank(article.getSourceType()),
                publicText(article.getWorkspaceId(), article.getSourcePayloadJson()),
                blank(article.getThemeName()),
                blank(article.getStyleName()),
                blank(article.getMarkdownContent()),
                publicText(article.getWorkspaceId(), article.getHtmlContent()),
                blank(article.getSummary()),
                blank(article.getQualityJson()),
                blank(article.getCoverImagePath()),
                blank(article.getPublishedMediaId()),
                article.getLastTaskId()
        );
    }

    private ArticlePublishSnapshotDTO toArticlePublishSnapshot(TbArticle article) {
        if (article == null || article.getId() == null) {
            return null;
        }
        return new ArticlePublishSnapshotDTO(
                article.getId(),
                article.getWorkspaceId(),
                article.getUserId(),
                article.getAccountId(),
                blank(article.getTitle()),
                blank(article.getStatus()),
                blank(article.getSourceType()),
                publicText(article.getWorkspaceId(), article.getSourcePayloadJson()),
                blank(article.getThemeName()),
                blank(article.getMarkdownContent()),
                publicText(article.getWorkspaceId(), article.getHtmlContent()),
                blank(article.getSummary()),
                blank(article.getCoverImagePath()),
                blank(article.getPublishedMediaId())
        );
    }

    private ArticlePublishConfirmationSnapshotDTO toArticlePublishConfirmationSnapshot(TbArticle article, String previewDocument) {
        if (article == null || article.getId() == null) {
            return null;
        }
        Long contentItemId = article.getWorkspaceId() == null ? null : contentItemId(findArticleContentItemBySourceArticle(article.getWorkspaceId(), article.getId()));
        return new ArticlePublishConfirmationSnapshotDTO(
                article.getId(),
                article.getWorkspaceId(),
                article.getUserId(),
                article.getAccountId(),
                blank(article.getTitle()),
                blank(article.getStatus()),
                blank(article.getSourceType()),
                publicText(article.getWorkspaceId(), article.getSourcePayloadJson()),
                blank(article.getThemeName()),
                blank(article.getMarkdownContent()),
                publicText(article.getWorkspaceId(), article.getHtmlContent()),
                blank(article.getSummary()),
                blank(article.getQualityJson()),
                blank(article.getCoverImagePath()),
                blank(article.getPublishedMediaId()),
                article.getLastTaskId(),
                article.getUpdateTime(),
                blank(previewDocument),
                contentItemId
        );
    }

    private TbArticle articleEntity(ArticlePublishSnapshotDTO article) {
        TbArticle entity = new TbArticle();
        entity.setId(article.articleId());
        entity.setWorkspaceId(article.workspaceId());
        entity.setUserId(article.userId());
        entity.setAccountId(article.accountId());
        entity.setTitle(blank(article.title()));
        entity.setStatus(blank(article.status()));
        entity.setSourceType(blank(article.sourceType()));
        entity.setSourcePayloadJson(storageText(article.workspaceId(), article.sourcePayloadJson()));
        entity.setThemeName(blank(article.themeName()));
        entity.setMarkdownContent(blank(article.markdownContent()));
        entity.setHtmlContent(storageText(article.workspaceId(), article.htmlContent()));
        entity.setSummary(blank(article.summary()));
        entity.setCoverImagePath(blank(article.coverImagePath()));
        entity.setPublishedMediaId(blank(article.publishedMediaId()));
        return entity;
    }

    private MediaAssetVO toMediaAssetVO(MediaAssetRefDTO asset) {
        return MediaAssetVO.builder()
                .mediaAssetId(asset.mediaAssetId())
                .contentItemId(asset.contentItemId())
                .platformAccountId(asset.platformAccountId())
                .assetType(asset.assetType())
                .sourceType(asset.sourceType())
                .storageKind(asset.storageKind())
                .storageKey(asset.storageKey())
                .publicUrl(asset.publicUrl())
                .fileName(asset.fileName())
                .contentType(asset.contentType())
                .sizeBytes(asset.sizeBytes())
                .width(asset.width())
                .height(asset.height())
                .status(asset.status())
                .metaJson(asset.metaJson())
                .build();
    }

    private ContentRelationVO toContentRelationVO(TbContentRelation relation) {
        return ContentRelationVO.builder()
                .relationId(relation.getId())
                .workspaceId(relation.getWorkspaceId())
                .sourceContentItemId(relation.getSourceContentItemId())
                .targetContentItemId(relation.getTargetContentItemId())
                .relationType(relation.getRelationType())
                .relationJson(publicText(relation.getWorkspaceId(), relation.getRelationJson()))
                .status(relation.getStatus())
                .metaJson(relation.getMetaJson())
                .createTime(relation.getCreateTime())
                .updateTime(relation.getUpdateTime())
                .build();
    }

    private TbContentItem upsertStickerItem(WorkspaceRequestContext context, Long contentItemId, String title, String summary, String status, JsonNode requestPayload, JsonNode plan) {
        TbContentItem item = contentItemId == null ? null : findContentItem(context.getWorkspaceId(), contentItemId);
        if (item != null) {
            requireLegacyItem(item);
        }
        String beforeStatus = item == null ? null : item.getStatus();
        if (item == null) {
            item = new TbContentItem();
            item.setWorkspaceId(context.getWorkspaceId());
            item.setCreateUserId(context.getOperatorUserId());
        }
        item.setPlatformAccountId(context.getActivePlatformAccountId());
        item.setContentType(CONTENT_TYPE_STICKER_POST);
        item.setTitle(blankDefault(title, "未命名贴图"));
        item.setSummary(blank(summary));
        item.setStatus(blankDefault(status, STATUS_DRAFT));
        item.setSourceType(blankDefault(sourceType(requestPayload), "stickerPost"));
        item.setSourceJson(storageText(context.getWorkspaceId(), toJsonString(requestPayload, "{}")));
        item.setLastJobId(0L);
        item.setMetaJson(stickerMetaJson(plan));
        item.setUpdateUserId(context.getOperatorUserId());
        saveItem(item);
        recordAudit(context, item, beforeStatus, item.getStatus());
        return item;
    }

    private void upsertStickerBody(WorkspaceRequestContext context, TbContentItem item, String title, String summary, String caption, String tagsJson, JsonNode plan, JsonNode payload, String status) {
        TbContentBody body = findPrimaryBody(context.getWorkspaceId(), item.getId());
        if (body == null) {
            body = new TbContentBody();
            body.setWorkspaceId(context.getWorkspaceId());
            body.setContentItemId(item.getId());
            body.setBodyType(BODY_TYPE_PRIMARY);
            body.setVersionNo(1);
            body.setCreateUserId(context.getOperatorUserId());
        } else {
            body.setVersionNo(body.getVersionNo() == null ? 1 : body.getVersionNo() + 1);
        }
        body.setContentFormat("stickerPostJson");
        body.setTitle(blankDefault(title, "未命名贴图"));
        body.setSummary(blank(summary));
        body.setMarkdownContent("");
        body.setHtmlContent("");
        body.setCaption(blank(caption));
        body.setTagsJson(normalizeJson(tagsJson, "[]"));
        body.setPlanJson(storageText(context.getWorkspaceId(), toJsonString(plan, "{}")));
        body.setPayloadJson(storageText(context.getWorkspaceId(), toJsonString(payload, "{}")));
        body.setStatus(blankDefault(status, STATUS_ACTIVE));
        body.setMetaJson("{}");
        body.setUpdateUserId(context.getOperatorUserId());
        saveBody(body);
    }

    private void upsertStickerVariant(WorkspaceRequestContext context, TbContentItem item, String title, String variantType, JsonNode bodyJson, String status, String externalRefId) {
        TbPlatformContentVariant variant = findVariant(context.getWorkspaceId(), item.getId(), context.getActivePlatformAccountId(), PLATFORM_WECHAT_OFFICIAL_ACCOUNT, variantType);
        if (variant == null) {
            variant = new TbPlatformContentVariant();
            variant.setWorkspaceId(context.getWorkspaceId());
            variant.setContentItemId(item.getId());
            variant.setPlatformAccountId(context.getActivePlatformAccountId());
            variant.setPlatformKey(PLATFORM_WECHAT_OFFICIAL_ACCOUNT);
            variant.setVariantType(variantType);
            variant.setCreateUserId(context.getOperatorUserId());
        }
        variant.setTitle(blankDefault(title, "未命名贴图"));
        variant.setBodyFormat("json");
        variant.setBodyJson(storageText(context.getWorkspaceId(), toJsonString(bodyJson, "{}")));
        variant.setStatus(blankDefault(status, STATUS_DRAFT));
        variant.setExternalRefId(blank(externalRefId));
        variant.setMetaJson("{}");
        variant.setUpdateUserId(context.getOperatorUserId());
        saveVariant(variant);
    }

    private void recordStickerImages(WorkspaceRequestContext context, Long contentItemId, Object images, String sourceType, String prompt) {
        for (JsonNode item : arrayValue(images)) {
            JsonNode image = objectValue(item);
            String url = isEmptyObject(image) ? blank(item) : blank(firstNotBlank(image.get("url"), image.get("src"), image.get("imageUrl"), image.get("image_url")));
            if (url.isBlank()) {
                continue;
            }
            String fileName = isEmptyObject(image) ? fileNameFromUrl(url) : blankDefault(firstNotBlank(image.get("name"), image.get("fileName"), image.get("file_name")), fileNameFromUrl(url));
            String imagePrompt = blankDefault(firstNotBlank(prompt, image.get("prompt")), "");
            String storageKind = "external";
            String storageKey = url;
            if (objectStorageService.isObjectStorageReference(url)) {
                storageKind = ObjectStorageService.STORAGE_KIND;
                storageKey = objectStorageService.storageKey(context.getWorkspaceId(), url);
            }
            mediaAssetService.upsertMediaAssetRef(context, contentItemId, "image", sourceType, fileName, "", 0L, imagePrompt, storageKind, storageKey, "", 0, 0);
        }
    }

    private TbContentRelation ensureStickerSourceArticleRelation(
            WorkspaceRequestContext context,
            UserRefDTO user,
            PlatformAccountShellDTO account,
            JsonNode requestPayload,
            JsonNode publishResult,
            TbContentItem stickerItem,
            String stage
    ) {
        TbContentItem sourceItem = resolveStickerSourceArticleItem(context, user, account, requestPayload,
                !"publish".equals(stage) || isEmptyObject(publishResult));
        TbContentRelation relation = null;
        if (sourceItem == null || stickerItem == null || stickerItem.getId() == null) {
            if (stickerItem == null || stickerItem.getId() == null) {
                return null;
            }
            relation = findIncomingContentRelation(context.getWorkspaceId(), stickerItem.getId(), RELATION_ARTICLE_STICKER_COMPANION);
            if (relation == null) {
                return null;
            }
            sourceItem = findContentItem(context.getWorkspaceId(), relation.getSourceContentItemId());
            if (sourceItem == null) {
                return null;
            }
        }
        if (relation == null) {
            relation = findContentRelation(
                    context.getWorkspaceId(),
                    sourceItem.getId(),
                    stickerItem.getId(),
                    RELATION_ARTICLE_STICKER_COMPANION
            );
        }
        if (relation == null) {
            relation = new TbContentRelation();
            relation.setWorkspaceId(context.getWorkspaceId());
            relation.setSourceContentItemId(sourceItem.getId());
            relation.setTargetContentItemId(stickerItem.getId());
            relation.setRelationType(RELATION_ARTICLE_STICKER_COMPANION);
            relation.setCreateUserId(context.getOperatorUserId());
        }
        relation.setRelationJson(storageText(
                context.getWorkspaceId(),
                stickerRelationJson(sourceItem, stickerItem, requestPayload, publishResult, stage)
        ));
        relation.setStatus(STATUS_ACTIVE);
        relation.setMetaJson("{}");
        relation.setUpdateUserId(context.getOperatorUserId());
        if (relation.getId() == null) {
            contentRelationMapper.insert(relation);
        } else {
            contentRelationMapper.updateById(relation);
        }
        if (requestPayload instanceof ObjectNode mutableRequestPayload) {
            mutableRequestPayload.put("sourceContentItemId", sourceItem.getId());
            mutableRequestPayload.put("contentRelationId", relation.getId());
            Long articleId = articleIdOfContentItem(sourceItem);
            if (articleId != null) {
                mutableRequestPayload.put("articleId", articleId);
            }
        }
        return relation;
    }

    private TbContentItem resolveStickerSourceArticleItem(WorkspaceRequestContext context, UserRefDTO user,
                                                          PlatformAccountShellDTO account, JsonNode requestPayload,
                                                          boolean requireSourceRead) {
        if (requestPayload == null) {
            return null;
        }
        Long sourceContentItemId = longValue(firstNotBlank(requestPayload.get("sourceContentItemId"), requestPayload.get("source_content_item_id")));
        if (sourceContentItemId != null) {
            return requireStickerSourceArticleItem(context, sourceContentItemId, requireSourceRead);
        }
        Long articleId = longValue(firstNotBlank(
                requestPayload.get("articleId"),
                requestPayload.get("article_id")
        ));
        if (articleId == null) {
            return null;
        }
        if (requireSourceRead) {
            requireContentRead(context.getWorkspaceId(), context.getOperatorUserId());
        }
        TbArticle article = findOwnedArticle(user, account, articleId);
        if (article == null) {
            throw new BusinessException(Code.ARTICLE_NOT_FOUND);
        }
        return ensureArticleContentItem(user, account, article);
    }

    /**
     * 在旧贴图规划调用模型前核对派生关系的原文章，最终保存时仍须再次核对。
     * @param user 当前操作者
     * @param account 当前贴图账号
     * @param sourceContentItemId 原文章内容资产 ID，可空
     */
    public void validateStickerSourceArticle(UserRefDTO user, PlatformAccountShellDTO account, Long sourceContentItemId) {
        if (sourceContentItemId == null) return;
        requireStickerSourceArticleItem(contextFrom(user, account, "content.sticker.source", WorkspacePermissionEnum.CONTENT_READ), sourceContentItemId, false);
    }

    private TbContentItem requireStickerSourceArticleItem(WorkspaceRequestContext context, Long sourceContentItemId,
                                                          boolean requireSourceRead) {
        if (requireSourceRead) {
            requireContentRead(context.getWorkspaceId(), context.getOperatorUserId());
        }
        TbContentItem sourceItem = requireContentItem(context.getWorkspaceId(), sourceContentItemId);
        if (!CONTENT_TYPE_ARTICLE.equals(sourceItem.getContentType())) {
            throw new BusinessException(Code.STICKER_PARAM_INVALID);
        }
        return sourceItem;
    }

    private TbArticle findOwnedArticle(UserRefDTO user, PlatformAccountShellDTO account, Long articleId) {
        if (user == null || user.userId() == null || articleId == null) {
            return null;
        }
        LambdaQueryWrapper<TbArticle> wrapper = new LambdaQueryWrapper<TbArticle>()
                .eq(TbArticle::getId, articleId)
                .eq(TbArticle::getUserId, user.userId());
        return articleMapper.selectOne(wrapper.last("limit 1"));
    }

    private TbContentRelation findContentRelation(Long workspaceId, Long sourceContentItemId, Long targetContentItemId, String relationType) {
        if (workspaceId == null || sourceContentItemId == null || targetContentItemId == null || blank(relationType).isBlank()) {
            return null;
        }
        return contentRelationMapper.selectOne(new LambdaQueryWrapper<TbContentRelation>()
                .eq(TbContentRelation::getWorkspaceId, workspaceId)
                .eq(TbContentRelation::getSourceContentItemId, sourceContentItemId)
                .eq(TbContentRelation::getTargetContentItemId, targetContentItemId)
                .eq(TbContentRelation::getRelationType, relationType)
                .last("limit 1"));
    }

    private TbContentRelation findIncomingContentRelation(Long workspaceId, Long targetContentItemId, String relationType) {
        if (workspaceId == null || targetContentItemId == null || blank(relationType).isBlank()) {
            return null;
        }
        return contentRelationMapper.selectOne(new LambdaQueryWrapper<TbContentRelation>()
                .eq(TbContentRelation::getWorkspaceId, workspaceId)
                .eq(TbContentRelation::getTargetContentItemId, targetContentItemId)
                .eq(TbContentRelation::getRelationType, relationType)
                .orderByDesc(TbContentRelation::getUpdateTime)
                .orderByDesc(TbContentRelation::getId)
                .last("limit 1"));
    }

    private String stickerRelationJson(TbContentItem sourceItem, TbContentItem stickerItem, JsonNode requestPayload, JsonNode publishResult, String stage) {
        ObjectNode relation = objectNode();
        relation.put("source", "stickerPostPayload");
        relation.put("stage", blankDefault(stage, "unknown"));
        relation.put("sourceContentItemId", sourceItem.getId());
        relation.put("targetContentItemId", stickerItem.getId());
        relation.put("relationType", RELATION_ARTICLE_STICKER_COMPANION);
        Long articleId = articleIdOfContentItem(sourceItem);
        if (articleId != null) {
            relation.put("articleId", articleId);
        }
        ObjectNode requestRefs = objectNode();
        copyPayloadValue(requestPayload, requestRefs, "articleId", "article_id");
        copyPayloadValue(requestPayload, requestRefs, "sourceContentItemId", "source_content_item_id");
        copyPayloadValue(requestPayload, requestRefs, "commandId", "command_id");
        relation.set("requestRefs", requestRefs);
        ObjectNode publishRefs = objectNode();
        copyPayloadValue(publishResult, publishRefs, "media_id", "mediaId");
        copyPayloadValue(publishResult, publishRefs, "publishPackageId");
        relation.set("publishRefs", publishRefs);
        return toJsonString(relation, "{}");
    }

    private void copyPayloadValue(JsonNode source, ObjectNode target, String... keys) {
        if (source == null || target == null) {
            return;
        }
        for (String key : keys) {
            JsonNode value = source.get(key);
            if (!blank(value).isBlank()) {
                target.set(key, value);
                return;
            }
        }
    }

    private WorkspaceRequestContext contextFrom(UserRefDTO user, PlatformAccountShellDTO account, String requestSource) {
        return contextFrom(user, account, requestSource, WorkspacePermissionEnum.CONTENT_WRITE);
    }

    private WorkspaceRequestContext contextFrom(UserRefDTO user, PlatformAccountShellDTO account, String requestSource,
                                                WorkspacePermissionEnum permission) {
        if (user == null || user.userId() == null) {
            throw new BusinessException(Code.WORKSPACE_FORBIDDEN);
        }
        Long workspaceId = account == null ? null : account.getWorkspaceId();
        if (account == null) {
            var workspace = workspaceApplicationService.findDefaultWorkspaceShell(user.userId());
            workspaceId = workspace == null ? null : workspace.id();
        }
        if (permission == null) {
            workspaceApplicationService.requireWorkspaceMember(workspaceId, user.userId());
        } else {
            workspaceApplicationService.requirePermission(workspaceId, user.userId(), permission);
        }
        return WorkspaceRequestContext.builder()
                .workspaceId(workspaceId)
                .operatorUserId(user.userId())
                .activePlatformAccountId(account == null ? null : account.getId())
                .requestSource(requestSource)
                .traceId(UUID.randomUUID().toString())
                .build();
    }

    private void saveItem(TbContentItem item) {
        requireLegacyItem(item);
        if (item.getId() == null) {
            contentItemMapper.insert(item);
        } else if (contentItemMapper.update(item, Wrappers.<TbContentItem>lambdaUpdate()
                .eq(TbContentItem::getWorkspaceId, item.getWorkspaceId()).eq(TbContentItem::getId, item.getId())
                .isNull(TbContentItem::getRevisionSchemaVersion)) != 1) {
            throw new BusinessException(Code.CONTENT_REVISION_CONFLICT);
        }
    }

    private void saveBody(TbContentBody body) {
        requireLegacyItem(requireContentItem(body.getWorkspaceId(), body.getContentItemId()));
        if (body.getSchemaVersion() != null) {
            throw new BusinessException(Code.CONTENT_REVISION_IMMUTABLE);
        }
        if (body.getId() == null) {
            contentBodyMapper.insert(body);
        } else if (contentBodyMapper.update(body, Wrappers.<TbContentBody>lambdaUpdate()
                .eq(TbContentBody::getWorkspaceId, body.getWorkspaceId()).eq(TbContentBody::getContentItemId, body.getContentItemId())
                .eq(TbContentBody::getId, body.getId()).isNull(TbContentBody::getSchemaVersion)) != 1) {
            throw new BusinessException(Code.CONTENT_REVISION_CONFLICT);
        }
    }

    private void saveVariant(TbPlatformContentVariant variant) {
        if (variant.getId() == null) {
            platformContentVariantMapper.insert(variant);
        } else {
            platformContentVariantMapper.updateById(variant);
        }
    }

    private TbContentItem requireContentItem(Long workspaceId, Long contentItemId) {
        TbContentItem item = findContentItem(workspaceId, contentItemId);
        if (item == null) {
            throw new BusinessException(Code.CONTENT_ITEM_NOT_FOUND);
        }
        return item;
    }

    /** 旧编辑器和投影只处理历史格式；不能读作最近正文或反向写入中立版本。 */
    private void requireLegacyItem(TbContentItem item) {
        if (item.getRevisionSchemaVersion() != null) {
            throw new BusinessException(Code.CONTENT_REVISION_IMMUTABLE, "请通过作品版本接口读取或编辑该作品");
        }
    }

    private Long contentItemId(TbContentItem item) {
        return item == null ? null : item.getId();
    }

    private TbArticle requireOwnedArticle(Long operatorUserId, Long articleId) {
        if (operatorUserId == null || articleId == null || articleId <= 0) {
            throw new BusinessException(Code.ARTICLE_NOT_FOUND);
        }
        TbArticle article = articleMapper.selectById(articleId);
        if (article == null || !Objects.equals(article.getUserId(), operatorUserId)) {
            throw new BusinessException(Code.ARTICLE_NOT_FOUND);
        }
        return article;
    }

    /**
     * 校验内容资产属于指定工作空间。
     *
     * @param workspaceId    工作空间 ID
     * @param contentItemId  内容资产 ID
     */
    public void requireContentItemOwnedByWorkspace(Long workspaceId, Long contentItemId) {
        requireContentItem(workspaceId, contentItemId);
    }

    /**
     * 解析旧发送链的分发身份；新格式作品只能走统一发布计划。
     *
     * @param workspaceId 内容所属空间
     * @param contentItemId 旧内容资产 ID
     * @return 原作品的稳定分发身份；不写入或修改作品
     */
    public Long requireLegacyDistributionIdentity(Long workspaceId, Long contentItemId) {
        TbContentItem item = requireContentItem(workspaceId, contentItemId);
        requireLegacyItem(item);
        if (item.getDistributionIdentity() != null
                && !Objects.equals(item.getDistributionIdentity(), item.getId())) {
            throw new BusinessException(Code.CONTENT_REVISION_IMMUTABLE,
                    "继承分发身份的作品请使用统一发布计划");
        }
        return item.getId();
    }

    /**
     * 查询贴图内容关联的源文章内容资产 ID。
     *
     * @param workspaceId          工作空间 ID
     * @param stickerContentItemId 贴图内容资产 ID
     * @return 源文章内容资产 ID；不存在关联时返回 null
     */
    public Long findArticleStickerCompanionSourceContentItemId(Long workspaceId, Long stickerContentItemId) {
        TbContentRelation relation = findIncomingContentRelation(workspaceId, stickerContentItemId, RELATION_ARTICLE_STICKER_COMPANION);
        return relation == null ? null : relation.getSourceContentItemId();
    }

    private TbContentItem findContentItem(Long workspaceId, Long contentItemId) {
        if (workspaceId == null || contentItemId == null) {
            return null;
        }
        return contentItemMapper.selectOne(new LambdaQueryWrapper<TbContentItem>()
                .eq(TbContentItem::getWorkspaceId, workspaceId)
                .eq(TbContentItem::getId, contentItemId)
                .last("limit 1"));
    }

    private List<TbArticle> listDraftArticles(Long operatorUserId, Long accountId, Integer limit) {
        if (operatorUserId == null) {
            return List.of();
        }
        LambdaQueryWrapper<TbArticle> query = new LambdaQueryWrapper<TbArticle>()
                .eq(TbArticle::getUserId, operatorUserId)
                .ne(TbArticle::getStatus, STATUS_PUBLISHED)
                .orderByDesc(TbArticle::getUpdateTime);
        if (accountId != null) {
            query.eq(TbArticle::getAccountId, accountId);
        }
        if (limit != null) {
            query.last("limit " + Math.max(1, limit));
        }
        return articleMapper.selectList(query);
    }

    private List<TbArticle> listPublishedArticles(Long operatorUserId, Long accountId) {
        if (operatorUserId == null) {
            return List.of();
        }
        LambdaQueryWrapper<TbArticle> query = new LambdaQueryWrapper<TbArticle>()
                .eq(TbArticle::getUserId, operatorUserId)
                .eq(TbArticle::getStatus, STATUS_PUBLISHED)
                .orderByDesc(TbArticle::getUpdateTime);
        if (accountId != null) {
            query.eq(TbArticle::getAccountId, accountId);
        }
        return articleMapper.selectList(query);
    }

    private LambdaQueryWrapper<TbArticle> workspaceResultArticleQuery(Long workspaceId, Long accountId) {
        LambdaQueryWrapper<TbArticle> query = new LambdaQueryWrapper<TbArticle>()
                .eq(TbArticle::getWorkspaceId, workspaceId)
                .ne(TbArticle::getStatus, STATUS_GENERATING)
                .ne(TbArticle::getStatus, STATUS_CANCELED)
                .and(item -> item.in(TbArticle::getStatus, DASHBOARD_RESULT_STATUSES)
                        .or().apply("trim(coalesce(f_markdown_content, '')) != ''")
                        .or().apply("trim(coalesce(f_html_content, '')) != ''"));
        if (accountId != null) {
            query.eq(TbArticle::getAccountId, accountId);
        }
        return query;
    }

    private List<TbArticle> listOwnedArticles(Long operatorUserId, List<Long> articleIds) {
        List<Long> normalizedArticleIds = articleIds == null
                ? List.of()
                : articleIds.stream().filter(Objects::nonNull).distinct().toList();
        if (operatorUserId == null || normalizedArticleIds.isEmpty()) {
            return List.of();
        }
        return articleMapper.selectList(new LambdaQueryWrapper<TbArticle>()
                .eq(TbArticle::getUserId, operatorUserId)
                .in(TbArticle::getId, normalizedArticleIds));
    }

    private List<ArticleWorkspaceRowDTO> articleRows(List<TbArticle> articles) {
        if (articles == null || articles.isEmpty()) {
            return List.of();
        }
        List<ArticleWorkspaceRowDTO> result = new ArrayList<>();
        for (TbArticle article : articles) {
            result.add(toArticleWorkspaceRow(article));
        }
        return result;
    }

    private ArticleWorkspaceRowDTO toArticleWorkspaceRow(TbArticle article) {
        JsonNode quality = objectValue(article.getQualityJson());
        JsonNode humanizer = objectValue(quality.get("humanizer"));
        return ArticleWorkspaceRowDTO.builder()
                .id(article.getId())
                .accountId(article.getAccountId())
                .title(blankDefault(article.getTitle(), "未命名文章"))
                .status(blank(article.getStatus()))
                .statusLabel(localizeArticleStatus(article.getStatus()))
                .updatedAt(formatDateTime(article.getUpdateTime()))
                .summary(blank(article.getSummary()))
                .sourceType(blank(article.getSourceType()))
                .sourceTypeLabel(localizeSourceType(article.getSourceType()))
                .themeName(blank(article.getThemeName()))
                .lastTaskId(article.getLastTaskId())
                .publishedMediaId(blank(article.getPublishedMediaId()))
                .qualityLabel(blank(quality.get("label")))
                .compositeScore(integerValue(quality.get("composite_score")))
                .qualityHumanizerSummary(blank(humanizer.get("summary")))
                .qualityHumanizerLabels(textList(humanizer.get("labels")))
                .build();
    }

    private List<ContentCreationPreferenceSnapshotDTO.PreferenceCount> preferenceCounts(
            List<ArticleWorkspaceRowDTO> rows,
            java.util.function.Function<ArticleWorkspaceRowDTO, String> valueReader
    ) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (ArticleWorkspaceRowDTO row : rows == null ? List.<ArticleWorkspaceRowDTO>of() : rows) {
            String value = blank(valueReader.apply(row));
            if (!value.isBlank()) {
                counts.put(value, counts.getOrDefault(value, 0) + 1);
            }
        }
        return counts.entrySet().stream()
                .sorted(Map.Entry.<String, Integer>comparingByValue().reversed())
                .limit(8)
                .map(entry -> ContentCreationPreferenceSnapshotDTO.PreferenceCount.builder()
                        .value(entry.getKey())
                        .count(entry.getValue())
                        .build())
                .toList();
    }

    private ContentCreationPreferenceSnapshotDTO.RecentContent recentContentPreference(ArticleWorkspaceRowDTO row) {
        return ContentCreationPreferenceSnapshotDTO.RecentContent.builder()
                .articleId(row.getId())
                .title(blank(row.getTitle()))
                .summary(blank(row.getSummary()))
                .sourceType(blank(row.getSourceType()))
                .themeName(blank(row.getThemeName()))
                .qualityLabel(blank(row.getQualityLabel()))
                .build();
    }

    private void deleteArticleVersions(List<Long> articleIds) {
        if (articleIds == null || articleIds.isEmpty()) {
            return;
        }
        articleVersionMapper.delete(new LambdaQueryWrapper<TbArticleVersion>()
                .in(TbArticleVersion::getArticleId, articleIds));
    }

    private String formatDateTime(LocalDateTime value) {
        return value == null ? "" : DATE_TIME_FORMATTER.format(value);
    }

    private String localizeArticleStatus(String status) {
        return switch (blank(status)) {
            case "draft" -> "草稿";
            case "generating" -> "生成中";
            case "ready" -> "待确认";
            case "ready_to_publish" -> "待发送到草稿箱";
            case "published" -> "历史发送（待核对）";
            case "failed" -> "失败";
            case "canceled" -> "已取消";
            default -> blank(status);
        };
    }

    private String localizeSourceType(String sourceType) {
        return switch (blank(sourceType)) {
            case "hotspot" -> "热点写作";
            case "title" -> "标题生成";
            case "link" -> "链接改写";
            case "file" -> "文件生成";
            case "draft" -> "手动草稿";
            default -> blank(sourceType);
        };
    }

    private Integer integerValue(Object value) {
        String text = blank(value);
        if (text.isBlank()) {
            return null;
        }
        try {
            return Integer.parseInt(text);
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private List<String> textList(JsonNode node) {
        if (node == null || !node.isArray()) {
            return List.of();
        }
        List<String> result = new ArrayList<>();
        for (JsonNode item : node) {
            String value = blank(item);
            if (!value.isBlank()) {
                result.add(value);
            }
        }
        return result;
    }

    private TbContentItem findArticleContentItemBySourceArticle(Long workspaceId, Long articleId) {
        if (workspaceId == null || articleId == null) {
            return null;
        }
        List<TbContentItem> items = contentItemMapper.selectList(new LambdaQueryWrapper<TbContentItem>()
                .eq(TbContentItem::getWorkspaceId, workspaceId)
                .eq(TbContentItem::getContentType, CONTENT_TYPE_ARTICLE)
                .isNull(TbContentItem::getRevisionSchemaVersion)
                .orderByDesc(TbContentItem::getUpdateTime)
                .orderByDesc(TbContentItem::getId));
        for (TbContentItem item : items == null ? List.<TbContentItem>of() : items) {
            if (articleId.equals(articleIdOfContentItem(item))) {
                return item;
            }
        }
        return null;
    }

    private TbContentBody findPrimaryBody(Long workspaceId, Long contentItemId) {
        return contentBodyMapper.selectOne(new LambdaQueryWrapper<TbContentBody>()
                .eq(TbContentBody::getWorkspaceId, workspaceId)
                .eq(TbContentBody::getContentItemId, contentItemId)
                .eq(TbContentBody::getBodyType, BODY_TYPE_PRIMARY)
                .orderByDesc(TbContentBody::getVersionNo)
                .orderByDesc(TbContentBody::getUpdateTime)
                .orderByDesc(TbContentBody::getId)
                .last("limit 1"));
    }

    private int nextBodyVersion(TbContentBody latestBody) {
        if (latestBody == null || latestBody.getVersionNo() == null || latestBody.getVersionNo() < 1) {
            return 1;
        }
        return latestBody.getVersionNo() + 1;
    }

    private TbPlatformContentVariant findVariant(Long workspaceId, Long contentItemId, Long platformAccountId, String platformKey, String variantType) {
        LambdaQueryWrapper<TbPlatformContentVariant> wrapper = new LambdaQueryWrapper<TbPlatformContentVariant>()
                .eq(TbPlatformContentVariant::getWorkspaceId, workspaceId)
                .eq(TbPlatformContentVariant::getContentItemId, contentItemId)
                .eq(TbPlatformContentVariant::getPlatformKey, platformKey)
                .eq(TbPlatformContentVariant::getVariantType, variantType);
        if (platformAccountId == null) {
            wrapper.isNull(TbPlatformContentVariant::getPlatformAccountId);
        } else {
            wrapper.eq(TbPlatformContentVariant::getPlatformAccountId, platformAccountId);
        }
        return platformContentVariantMapper.selectOne(wrapper.last("limit 1"));
    }

    private TbContentBody primaryBody(List<TbContentBody> bodies) {
        for (TbContentBody body : bodies) {
            if (BODY_TYPE_PRIMARY.equals(body.getBodyType())) {
                return body;
            }
        }
        return bodies.isEmpty() ? null : bodies.get(0);
    }

    private void requireContentRead(Long workspaceId, Long operatorUserId) {
        workspaceApplicationService.requirePermission(workspaceId, operatorUserId, WorkspacePermissionEnum.CONTENT_READ);
    }

    private int limit(Integer value) {
        if (value == null || value <= 0) {
            return 50;
        }
        return Math.min(value, 200);
    }

    private String articleMetaJson(TbArticle article) {
        ObjectNode meta = objectNode();
        meta.put("articleId", article.getId());
        meta.put("themeName", blank(article.getThemeName()));
        meta.put("styleName", blank(article.getStyleName()));
        meta.put("coverImagePath", blank(article.getCoverImagePath()));
        meta.put("publishedMediaId", blank(article.getPublishedMediaId()));
        meta.put("qualityJson", normalizeJson(article.getQualityJson(), "{}"));
        return toJsonString(meta, "{}");
    }

    private String stickerMetaJson(JsonNode plan) {
        ObjectNode meta = objectNode();
        meta.put("contentType", CONTENT_TYPE_STICKER_POST);
        meta.put("imageCount", arrayValue(plan == null ? null : plan.get("images")).size());
        return toJsonString(meta, "{}");
    }

    private String planTitle(JsonNode plan) {
        return blankDefault(plan == null ? null : plan.get("title"), "未命名贴图");
    }

    private String planSummary(JsonNode plan) {
        if (plan == null) {
            return "";
        }
        return blankDefault(firstNotBlank(
                plan.get("caption"),
                plan.get("readerTakeaway"),
                plan.get("reader_takeaway"),
                plan.get("communicationGoal"),
                plan.get("communication_goal")
        ), "");
    }

    private String tagsJson(Object value) {
        return toJsonString(arrayValue(value), "[]");
    }

    private ArrayNode arrayValue(Object value) {
        if (value instanceof ArrayNode array) {
            return array;
        }
        if (value instanceof JsonNode node && node.isArray()) {
            return node.deepCopy();
        }
        if (value instanceof Iterable<?> iterable) {
            ArrayNode array = arrayNode();
            for (Object item : iterable) {
                array.add(OBJECT_MAPPER.valueToTree(item));
            }
            return array;
        }
        String text = blank(value);
        if (text.isBlank()) {
            return arrayNode();
        }
        try {
            JsonNode parsed = OBJECT_MAPPER.readTree(text);
            if (parsed != null && parsed.isArray()) {
                return parsed.deepCopy();
            }
        } catch (Exception ignored) {
            // Fall through to the single-value array behavior.
        }
        ArrayNode array = arrayNode();
        array.add(text);
        return array;
    }

    private ObjectNode objectValue(Object value) {
        if (value instanceof ObjectNode object) {
            return object;
        }
        if (value instanceof JsonNode node && node.isObject()) {
            return node.deepCopy();
        }
        if (value == null) {
            return objectNode();
        }
        try {
            JsonNode parsed = OBJECT_MAPPER.readTree(String.valueOf(value));
            if (parsed != null && parsed.isObject()) {
                return parsed.deepCopy();
            }
        } catch (Exception ignored) {
        }
        return objectNode();
    }

    private String sourceType(JsonNode payload) {
        return payload == null ? "" : blank(firstNotBlank(payload.get("sourceType"), payload.get("source_type")));
    }

    private Object firstNotBlank(Object... values) {
        for (Object value : values) {
            if (!blank(value).isBlank()) {
                return value;
            }
        }
        return "";
    }

    private Long longValue(Object value) {
        try {
            String text = blank(value);
            return text.isBlank() ? null : Long.parseLong(text);
        } catch (Exception ignored) {
            return null;
        }
    }

    private String normalizeJson(String value, String defaultValue) {
        String text = blankDefault(value, defaultValue);
        try {
            OBJECT_MAPPER.readTree(text);
            return text;
        } catch (Exception ignored) {
            return defaultValue;
        }
    }

    private String toJsonString(JsonNode value, String defaultValue) {
        try {
            if (value == null || value.isNull()) {
                return defaultValue;
            }
            return OBJECT_MAPPER.writeValueAsString(value);
        } catch (Exception ignored) {
            return defaultValue;
        }
    }

    private boolean isEmptyObject(JsonNode value) {
        return value == null || !value.isObject() || value.isEmpty();
    }

    private ObjectNode objectNode() {
        return JsonNodeFactory.instance.objectNode();
    }

    private ArrayNode arrayNode() {
        return JsonNodeFactory.instance.arrayNode();
    }

    private String fileNameFromUrl(String url) {
        String text = blank(url);
        int slash = text.lastIndexOf('/');
        return slash >= 0 ? text.substring(slash + 1) : text;
    }

    private void recordAudit(WorkspaceRequestContext context, TbContentItem item, String beforeStatus, String afterStatus) {
        ObjectNode summary = JsonNodeFactory.instance.objectNode();
        summary.put("contentItemId", item.getId());
        summary.put("contentType", item.getContentType());
        Long articleId = articleIdOfContentItem(item);
        if (articleId != null) {
            summary.put("articleId", articleId);
        }
        auditLogApplicationService.recordWorkspaceAction(
                context,
                "contentItem",
                item.getId(),
                beforeStatus == null ? "content.create" : "content.update",
                beforeStatus,
                afterStatus,
                summary
        );
    }

    private String blankDefault(Object value, String defaultValue) {
        String text = blank(value);
        return text.isBlank() ? defaultValue : text;
    }

    private Long articleIdOfContentItem(TbContentItem item) {
        if (item == null) {
            return null;
        }
        JsonNode meta = objectValue(item.getMetaJson());
        Long articleId = longValue(meta.get("articleId"));
        if (articleId != null) {
            return articleId;
        }
        JsonNode source = objectValue(item.getSourceJson());
        return longValue(source.get("articleId"));
    }

    private String blank(Object value) {
        if (value instanceof JsonNode node) {
            if (node.isNull() || node.isMissingNode()) {
                return "";
            }
            if (node.isTextual() || node.isNumber() || node.isBoolean()) {
                return node.asText("").trim();
            }
            return toJsonString(node, "").trim();
        }
        return value == null ? "" : String.valueOf(value).trim();
    }
}
