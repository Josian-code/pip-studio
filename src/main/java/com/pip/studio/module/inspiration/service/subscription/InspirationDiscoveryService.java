package com.pip.studio.module.inspiration.service.subscription;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.inspiration.entity.TbInspirationPlatform;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationPlatformMapper;
import com.pip.studio.module.inspiration.model.dto.InspirationDiscoveryChannelRow;
import com.pip.studio.module.inspiration.model.dto.InspirationDiscoveryPlatformRow;
import com.pip.studio.module.inspiration.model.form.InspirationDiscoveryForm;
import com.pip.studio.module.inspiration.model.vo.InspirationDiscoveryCategoryVO;
import com.pip.studio.module.inspiration.model.vo.InspirationDiscoveryChannelPageVO;
import com.pip.studio.module.inspiration.model.vo.InspirationDiscoveryPlatformPageVO;
import com.pip.studio.module.inspiration.model.vo.InspirationDiscoveryPlatformVO;
import com.pip.studio.module.inspiration.model.vo.InspirationDiscoveryVO;
import com.pip.studio.module.material.service.ObjectStorageService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Set;

/**
 * RSS 系统目录发现服务，按订阅类型、平台和渠道三层查询。
 */
@Service
@RequiredArgsConstructor
public class InspirationDiscoveryService {

    /**
     * RSS 发现页默认页大小。
     */
    private static final int DEFAULT_PAGE_SIZE = 30;
    /**
     * RSS 发现页最大页大小。
     */
    private static final int MAX_PAGE_SIZE = 50;
    private static final Set<String> INSPIRATION_TYPES = Set.of(
            "article",
            "social",
            "image",
            "audio",
            "video"
    );
    private final TbInspirationChannelMapper channelMapper;
    private final TbInspirationPlatformMapper platformMapper;
    private final WorkspaceService workspaceService;
    private final ObjectStorageService objectStorageService;

    public List<InspirationDiscoveryCategoryVO> categories(WorkspaceRequestContext context) {
        requireContext(context);
        return channelMapper.listDiscoveryCategories().stream()
                .map(row -> {
                    String typeKey = normalizeStoredSubscriptionType(row.getTypeKey());
                    return InspirationDiscoveryCategoryVO.builder()
                            .key(typeKey)
                            .label(clean(row.getTypeLabel()).isBlank() ? typeKey : clean(row.getTypeLabel()))
                            .platformCount(value(row.getPlatformCount()))
                            .build();
                })
                .toList();
    }

    public InspirationDiscoveryPlatformPageVO platforms(
            WorkspaceRequestContext context,
            InspirationDiscoveryForm form
    ) {
        return platformPage(context, form, false);
    }

    /**
     * 跨分类、跨灵感类型搜索全部可订阅 RSS 平台。
     *
     * @param context 工作区请求上下文
     * @param form 搜索和分页参数
     * @return RSS 平台搜索结果
     */
    public InspirationDiscoveryPlatformPageVO searchPlatforms(
            WorkspaceRequestContext context,
            InspirationDiscoveryForm form
    ) {
        return platformPage(context, form, true);
    }

    private InspirationDiscoveryPlatformPageVO platformPage(
            WorkspaceRequestContext context,
            InspirationDiscoveryForm form,
            boolean globalSearch
    ) {
        requireContext(context);
        Page page = page(form);
        String keyword = clean(form == null ? "" : form.getKeyword());
        String typeKey = globalSearch
                ? ""
                : normalizeSubscriptionType(form == null ? "" : form.getSubscriptionTypeKey());
        String inspirationType = globalSearch
                ? ""
                : normalizeInspirationType(form == null ? "" : form.getInspirationType());
        String sort = normalizeSort(form == null ? "" : form.getSort());
        long total = value(channelMapper.countDiscoveryPlatforms(keyword, typeKey, inspirationType));
        List<InspirationDiscoveryPlatformVO> items = channelMapper.listDiscoveryPlatforms(
                        keyword,
                        typeKey,
                        inspirationType,
                        sort,
                        page.pageSize(),
                        page.offset()
                ).stream()
                .map(this::toPlatformVO)
                .toList();
        return InspirationDiscoveryPlatformPageVO.builder()
                .items(items)
                .pageNo(page.pageNo())
                .pageSize(page.pageSize())
                .total(total)
                .hasMore((long) page.offset() + items.size() < total)
                .build();
    }

    public InspirationDiscoveryChannelPageVO channels(
            WorkspaceRequestContext context,
            InspirationDiscoveryForm form
    ) {
        WorkspaceRequestContext safeContext = requireContext(context);
        Long platformId = form == null ? null : form.getPlatformId();
        if (platformId == null || platformId <= 0) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        TbInspirationPlatform platform = platformMapper.selectById(platformId);
        if (platform == null || !Boolean.TRUE.equals(platform.getCatalogVisible())) {
            throw new BusinessException(Code.RESOURCE_NOT_FOUND);
        }
        Page page = page(form);
        String keyword = clean(form.getKeyword());
        String inspirationType = normalizeInspirationType(form.getInspirationType());
        String sort = normalizeSort(form.getSort());
        String typeKey = normalizeSubscriptionType(form.getSubscriptionTypeKey());
        long total = value(channelMapper.countDiscoveryChannels(platformId, keyword, typeKey, inspirationType));
        List<InspirationDiscoveryVO> items = channelMapper.listDiscoveryChannels(
                        safeContext.getWorkspaceId(),
                        safeContext.getOperatorUserId(),
                        platformId,
                        keyword,
                        typeKey,
                        inspirationType,
                        sort,
                        page.pageSize(),
                        page.offset()
                ).stream()
                .map(this::toChannelVO)
                .toList();
        return InspirationDiscoveryChannelPageVO.builder()
                .platformId(platformId)
                .platformKey(clean(platform.getPlatformKey()))
                .platformName(clean(platform.getPlatformName()))
                .items(items)
                .pageNo(page.pageNo())
                .pageSize(page.pageSize())
                .total(total)
                .hasMore((long) page.offset() + items.size() < total)
                .build();
    }

    /**
     * 按真实 Workspace 订阅数分页查询跨平台热门 RSS 渠道。
     */
    public InspirationDiscoveryChannelPageVO popularChannels(
            WorkspaceRequestContext context,
            InspirationDiscoveryForm form
    ) {
        WorkspaceRequestContext safeContext = requireContext(context);
        Page page = page(form);
        String keyword = clean(form == null ? "" : form.getKeyword());
        String inspirationType = keyword.isBlank()
                ? normalizeInspirationType(form == null ? "" : form.getInspirationType())
                : "";
        long total = value(channelMapper.countDiscoveryChannels(null, keyword, "", inspirationType));
        List<InspirationDiscoveryVO> items = channelMapper.listDiscoveryChannels(
                        safeContext.getWorkspaceId(),
                        safeContext.getOperatorUserId(),
                        null,
                        keyword,
                        "",
                        inspirationType,
                        "hot",
                        page.pageSize(),
                        page.offset()
                ).stream()
                .map(this::toChannelVO)
                .toList();
        return InspirationDiscoveryChannelPageVO.builder()
                .platformId(null)
                .platformKey("")
                .platformName("")
                .items(items)
                .pageNo(page.pageNo())
                .pageSize(page.pageSize())
                .total(total)
                .hasMore((long) page.offset() + items.size() < total)
                .build();
    }

    private InspirationDiscoveryPlatformVO toPlatformVO(InspirationDiscoveryPlatformRow row) {
        return InspirationDiscoveryPlatformVO.builder()
                .platformId(row.getPlatformId())
                .platformKey(clean(row.getPlatformKey()))
                .platformName(clean(row.getPlatformName()))
                .platformType(clean(row.getPlatformType()))
                .subscriptionTypeKeys(JsonPayloads.parseTextArray(
                        JsonPayloads.blankDefault(row.getSubscriptionTypeKeys(), "[]")
                ))
                .homeUrl(clean(row.getHomeUrl()))
                .logoSourceUrl(mediaUrl(row.getLogoSourceUrl(), row.getLogoStorageKey()))
                .logoStorageKey(clean(row.getLogoStorageKey()))
                .channelCount(value(row.getChannelCount()))
                .subscriberCount(value(row.getSubscriberCount()))
                .build();
    }

    private InspirationDiscoveryVO toChannelVO(InspirationDiscoveryChannelRow row) {
        InspirationSubscriptionAvailabilityPolicy.Availability availability =
                InspirationSubscriptionAvailabilityPolicy.evaluate(
                        row.getEntryType(),
                        row.getSubscriptionEnabled(),
                        row.getFollowable(),
                        row.getLifecycleStatus(),
                        row.getConfigStatus(),
                        row.getComplianceStatus(),
                        row.getManualRequired()
                );
        return InspirationDiscoveryVO.builder()
                .channelId(row.getChannelId())
                .platformId(row.getPlatformId())
                .channelKey(clean(row.getChannelKey()))
                .channelName(clean(row.getChannelName()))
                .channelDescription(clean(row.getChannelDescription()))
                .iconSourceUrl(mediaUrl(row.getIconSourceUrl(), row.getIconStorageKey()))
                .iconStorageKey(clean(row.getIconStorageKey()))
                .entryType(clean(row.getEntryType()))
                .followable(Boolean.TRUE.equals(row.getFollowable()))
                .subscriptionAvailable(availability.available())
                .hasSnapshot(Boolean.TRUE.equals(row.getHasSnapshot()))
                .subscriptionStatus(availability.status())
                .templateSchemaJson(JsonPayloads.blankDefault(row.getTemplateSchemaJson(), "{}"))
                .templateVersion(clean(row.getTemplateVersion()))
                .templateRoute(clean(row.getTemplateRoute()))
                .templateProviderType(clean(row.getTemplateProviderType()))
                .templateDescription(clean(row.getTemplateDescription()))
                .templateExample(clean(row.getTemplateExample()))
                .templateMaintainersJson(JsonPayloads.blankDefault(row.getTemplateMaintainersJson(), "[]"))
                .templateRuntimeRequirementsJson(
                        JsonPayloads.blankDefault(row.getTemplateRuntimeRequirementsJson(), "{}")
                )
                .homeUrl(clean(row.getHomeUrl()))
                .platformKey(clean(row.getPlatformKey()))
                .platformName(clean(row.getPlatformName()))
                .logoSourceUrl(mediaUrl(row.getLogoSourceUrl(), row.getLogoStorageKey()))
                .logoStorageKey(clean(row.getLogoStorageKey()))
                .recommendedType(normalizeRecommendedType(row.getRecommendedType()))
                .recommendationReason(recommendationReason(row.getRecommendedType()))
                .subscriberCount(value(row.getSubscriberCount()))
                .followed(Boolean.TRUE.equals(row.getFollowed()))
                .build();
    }

    private Page page(InspirationDiscoveryForm form) {
        int pageNo = Math.max(1, form == null || form.getPageNo() == null ? 1 : form.getPageNo());
        int pageSize = Math.max(1, Math.min(
                form == null || form.getPageSize() == null ? DEFAULT_PAGE_SIZE : form.getPageSize(),
                MAX_PAGE_SIZE
        ));
        long offset = (long) (pageNo - 1) * pageSize;
        if (offset > Integer.MAX_VALUE) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        return new Page(pageNo, pageSize, (int) offset);
    }

    private String normalizeSubscriptionType(String value) {
        String type = normalizeStoredSubscriptionType(value);
        if (type.isBlank()) {
            return "";
        }
        return type;
    }

    private String normalizeStoredSubscriptionType(String value) {
        return clean(value).toLowerCase();
    }

    private String normalizeInspirationType(String value) {
        String type = clean(value).toLowerCase();
        if (type.isBlank()) {
            return "";
        }
        if (!INSPIRATION_TYPES.contains(type)) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        return type;
    }

    private String normalizeRecommendedType(String value) {
        String type = clean(value).toLowerCase();
        return INSPIRATION_TYPES.contains(type) ? type : "article";
    }

    private String recommendationReason(String value) {
        return switch (normalizeRecommendedType(value)) {
            case "social" -> "频道内容以社交动态为主";
            case "image" -> "频道内容以图片作品为主";
            case "audio" -> "频道内容以音乐或播客为主";
            case "video" -> "频道内容以视频节目为主";
            default -> "频道内容以文章和资讯为主";
        };
    }

    private String normalizeSort(String value) {
        return "catalog".equals(clean(value).toLowerCase()) ? "catalog" : "hot";
    }

    private String mediaUrl(String sourceUrl, String storageKey) {
        String key = clean(storageKey);
        return key.isBlank() ? clean(sourceUrl) : objectStorageService.resolvePublicUrl(key);
    }

    private WorkspaceRequestContext requireContext(WorkspaceRequestContext context) {
        if (context == null
                || context.getWorkspaceId() == null
                || context.getOperatorUserId() == null
                || !workspaceService.isActiveMember(context.getWorkspaceId(), context.getOperatorUserId())) {
            throw new BusinessException(Code.ACCESS_DENIED);
        }
        return context;
    }

    private long value(Long value) {
        return value == null ? 0L : value;
    }

    private String clean(String value) {
        return value == null ? "" : value.trim();
    }

    private record Page(int pageNo, int pageSize, int offset) {
    }
}
