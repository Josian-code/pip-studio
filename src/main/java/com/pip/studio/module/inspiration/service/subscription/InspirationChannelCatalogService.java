package com.pip.studio.module.inspiration.service.subscription;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.inspiration.model.dto.HotspotFetchChannelDTO;
import com.pip.studio.module.inspiration.model.dto.HotspotFetchedItem;
import com.pip.studio.module.inspiration.model.dto.HotspotFetchResult;
import com.pip.studio.module.inspiration.model.form.InspirationCustomSubscriptionForm;
import com.pip.studio.module.inspiration.model.form.InspirationSourceRecognitionForm;
import com.pip.studio.module.inspiration.model.vo.InspirationCustomSubscriptionValidationVO;
import com.pip.studio.module.inspiration.model.vo.InspirationFollowVO;
import com.pip.studio.module.inspiration.model.vo.InspirationSourceRecognitionVO;
import com.pip.studio.module.inspiration.model.vo.InspirationSourceSampleVO;
import com.pip.studio.module.inspiration.service.hotspot.HotspotIdentityService;
import com.pip.studio.module.inspiration.service.hotspot.HotspotSourceFetchService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.util.List;
import java.util.Set;

/**
 * 灵感渠道目录服务，负责自定义 RSS 校验、去重和创建。
 */
@Service
@RequiredArgsConstructor
public class InspirationChannelCatalogService {

    // 用户自定义订阅允许选择的灵感分类。
    private static final Set<String> TYPES = Set.of("article", "social", "image", "audio", "video");
    // 校验自定义订阅时最多返回的样例条数。
    private static final int VALIDATION_SAMPLE_LIMIT = 5;

    private final HotspotSourceFetchService sourceFetchService;
    private final HotspotIdentityService identityService;
    private final InspirationCustomSubscriptionPersistenceService persistenceService;
    private final WorkspaceService workspaceService;

    /**
     * 校验公开 RSS/Atom URL。
     */
    public InspirationCustomSubscriptionValidationVO validateCustomSubscription(
            WorkspaceRequestContext context,
            InspirationCustomSubscriptionForm form
    ) {
        requireContext(context);
        CustomFeed feed = normalizeForm(form);
        HotspotFetchResult result = sourceFetchService.fetchResult(fetchChannel(feed),
                VALIDATION_SAMPLE_LIMIT
        );
        int sampleCount = result == null || result.items() == null ? 0 : result.items().size();
        if (sampleCount <= 0) {
            throw new BusinessException(Code.HOTSPOT_SOURCE_EMPTY_RESULT);
        }
        ValidatedFeed validatedFeed = validatedFeed(feed, result);
        return InspirationCustomSubscriptionValidationVO.builder()
                .valid(true)
                .normalizedUrl(validatedFeed.normalizedUrl())
                .suggestedName(feed.name())
                .sampleCount(sampleCount)
                .message("RSS/Atom 校验通过")
                .build();
    }

    /**
     * 识别用户输入的 Feed 或普通网站地址。普通网站未声明 Feed 时返回网页转 RSS 建议。
     */
    public InspirationSourceRecognitionVO recognizeSource(
            WorkspaceRequestContext context,
            InspirationSourceRecognitionForm form
    ) {
        requireContext(context);
        InspirationCustomSubscriptionForm request = new InspirationCustomSubscriptionForm();
        request.setUrl(form == null ? "" : form.getUrl());
        request.setName(form == null ? "" : form.getName());
        request.setInspirationType(form == null ? "article" : form.getInspirationType());
        CustomFeed feed = normalizeForm(request);
        try {
            HotspotFetchResult result = sourceFetchService.fetchResult(
                    fetchChannel(feed),
                    VALIDATION_SAMPLE_LIMIT
            );
            int sampleCount = result == null || result.items() == null ? 0 : result.items().size();
            if (sampleCount <= 0) {
                throw new BusinessException(Code.HOTSPOT_SOURCE_EMPTY_RESULT);
            }
            ValidatedFeed validatedFeed = validatedFeed(feed, result);
            boolean htmlDiscovered = JsonPayloads.parseJson(result.diagnosticJson())
                    .path("htmlDiscovered")
                    .asBoolean(false);
            return InspirationSourceRecognitionVO.builder()
                    .status(htmlDiscovered ? "feed_discovered" : "feed_ready")
                    .normalizedUrl(validatedFeed.normalizedUrl())
                    .suggestedName(feed.name())
                    .sampleCount(sampleCount)
                    .htmlDiscovered(htmlDiscovered)
                    .message(htmlDiscovered ? "已从网站发现可订阅 Feed" : "订阅源识别成功")
                    .samples(samples(result.items()))
                    .build();
        } catch (BusinessException ex) {
            if (Integer.valueOf(Code.HOTSPOT_SOURCE_EMPTY_RESULT.getCode()).equals(ex.getCodeInt())
                    && isMissingFeedMessage(ex.getMessage())) {
                return InspirationSourceRecognitionVO.builder()
                        .status("html_convertible")
                        .normalizedUrl(feed.normalizedUrl())
                        .suggestedName(feed.name())
                        .sampleCount(0)
                        .htmlDiscovered(false)
                        .message("页面没有声明 Feed，可以使用 HTML 转 RSS")
                        .samples(List.of())
                        .build();
            }
            throw ex;
        }
    }

    /**
     * 创建或复用全局共享的公开无认证 RSS，并为当前 Workspace 自动创建关注关系。
     */
    public InspirationFollowVO createCustomSubscription(
            WorkspaceRequestContext context,
            InspirationCustomSubscriptionForm form
    ) {
        WorkspaceRequestContext safeContext = requireContext(context);
        CustomFeed feed = normalizeForm(form);
        HotspotFetchResult validation = sourceFetchService.fetchResult(fetchChannel(feed),
                VALIDATION_SAMPLE_LIMIT
        );
        if (validation == null || validation.items() == null || validation.items().isEmpty()) {
            throw new BusinessException(Code.HOTSPOT_SOURCE_EMPTY_RESULT);
        }
        ValidatedFeed validatedFeed = validatedFeed(feed, validation);
        return persistenceService.createOrReuse(
                safeContext,
                validatedFeed.normalizedUrl(),
                feed.name(),
                feed.inspirationType(),
                validatedFeed.homeUrl()
        );
    }

    private ValidatedFeed validatedFeed(CustomFeed feed, HotspotFetchResult result) {
        String resolvedFeedUrl = JsonPayloads.textField(
                JsonPayloads.parseJson(result == null ? "" : result.diagnosticJson()),
                "resolvedFeedUrl"
        );
        String normalizedUrl = identityService.canonicalUrl(
                resolvedFeedUrl.isBlank() ? feed.normalizedUrl() : resolvedFeedUrl
        );
        URI uri;
        try {
            uri = URI.create(normalizedUrl);
        } catch (Exception ex) {
            throw new BusinessException(Code.HOTSPOT_SOURCE_REQUEST_FAILED);
        }
        String scheme = clean(uri.getScheme()).toLowerCase();
        if (!Set.of("http", "https").contains(scheme) || clean(uri.getHost()).isBlank()) {
            throw new BusinessException(Code.HOTSPOT_SOURCE_REQUEST_FAILED);
        }
        return new ValidatedFeed(normalizedUrl, scheme + "://" + uri.getAuthority());
    }

    private HotspotFetchChannelDTO fetchChannel(CustomFeed feed) {
        ObjectNode config = JsonPayloads.objectNode();
        config.put("feedUrl", feed.normalizedUrl());
        config.put("sourceName", feed.name());
        return new HotspotFetchChannelDTO(
                "custom-rss-validation",
                feed.name(),
                "rss",
                feed.homeUrl(),
                JsonPayloads.toJsonString(config),
                "",
                "",
                "rss",
                "",
                "",
                "",
                feed.inspirationType(),
                VALIDATION_SAMPLE_LIMIT,
                ""
        );
    }

    private CustomFeed normalizeForm(InspirationCustomSubscriptionForm form) {
        String url = clean(form == null ? "" : form.getUrl());
        URI uri;
        try {
            uri = URI.create(url);
        } catch (Exception ex) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        String scheme = clean(uri.getScheme()).toLowerCase();
        if (!Set.of("http", "https").contains(scheme) || clean(uri.getHost()).isBlank()) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        String normalizedUrl = identityService.canonicalUrl(url);
        String type = clean(form == null ? "" : form.getInspirationType()).toLowerCase();
        if (!TYPES.contains(type)) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        String name = clean(form == null ? "" : form.getName());
        if (name.isBlank()) {
            name = uri.getHost();
        }
        if (name.length() > 255) {
            name = name.substring(0, 255);
        }
        String homeUrl = scheme + "://" + uri.getAuthority();
        return new CustomFeed(normalizedUrl, name, type, homeUrl);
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

    private List<InspirationSourceSampleVO> samples(List<HotspotFetchedItem> items) {
        if (items == null || items.isEmpty()) {
            return List.of();
        }
        return items.stream()
                .filter(item -> item != null && !clean(item.title()).isBlank())
                .limit(VALIDATION_SAMPLE_LIMIT)
                .map(item -> InspirationSourceSampleVO.builder()
                        .title(clean(item.title()))
                        .url(clean(item.url()))
                        .publishedAt(clean(item.publishedAt()))
                        .build())
                .toList();
    }

    private boolean isMissingFeedMessage(String message) {
        String text = clean(message);
        return text.contains("未发现 RSS")
                || text.contains("仍返回 HTML")
                || text.contains("没有发现 RSS");
    }

    private String clean(String value) {
        return value == null ? "" : value.trim();
    }

    private record CustomFeed(
            String normalizedUrl,
            String name,
            String inspirationType,
            String homeUrl
    ) {
    }

    private record ValidatedFeed(String normalizedUrl, String homeUrl) {
    }
}
