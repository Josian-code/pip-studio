package com.pip.studio.module.inspiration.service.subscription;

import com.pip.studio.module.inspiration.service.ops.RssHubHtmlTransform;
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
import com.pip.studio.module.inspiration.service.ops.HotspotSubscriptionProviderProperties;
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
    private static final int VALIDATION_SAMPLE_LIMIT = InspirationSubscriptionQueryService.DEFAULT_LIMIT;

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
        if (sampleCount <= 0 && !parsedFeed(result)) {
            throw new BusinessException(Code.HOTSPOT_SOURCE_EMPTY_RESULT);
        }
        ValidatedFeed validatedFeed = validatedFeed(feed, result);
        return InspirationCustomSubscriptionValidationVO.builder()
                .valid(true)
                .normalizedUrl(validatedFeed.normalizedUrl())
                .suggestedName(feedName(feed, result))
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
        return recognizeSource(form, context);
    }

    /** 来源识别的共享内核；调用方分别执行 Workspace 或管理员权限校验。 */
    public InspirationSourceRecognitionVO recognizeSource(InspirationSourceRecognitionForm form) {
        return recognizeSource(form, null);
    }

    private InspirationSourceRecognitionVO recognizeSource(InspirationSourceRecognitionForm form, WorkspaceRequestContext context) {
        InspirationCustomSubscriptionForm request = new InspirationCustomSubscriptionForm();
        request.setUrl(form == null ? "" : form.getUrl());
        request.setName(form == null ? "" : form.getName());
        request.setInspirationType(form == null ? "article" : form.getInspirationType());
        CustomFeed feed = normalizeForm(request);
        try {
            HotspotFetchResult result = sourceFetchService.previewResult(context,
                    fetchChannel(feed),
                    VALIDATION_SAMPLE_LIMIT
            );
            int sampleCount = result == null || result.items() == null ? 0 : result.items().size();
            if (sampleCount <= 0 && !parsedFeed(result)) {
                throw new BusinessException(Code.HOTSPOT_SOURCE_EMPTY_RESULT);
            }
            ValidatedFeed validatedFeed = validatedFeed(feed, result);
            boolean htmlDiscovered = JsonPayloads.parseJson(result.diagnosticJson())
                    .path("htmlDiscovered")
                    .asBoolean(false);
            return InspirationSourceRecognitionVO.builder()
                    .status(htmlDiscovered ? "feed_discovered" : "feed_ready")
                    .normalizedUrl(validatedFeed.normalizedUrl())
                    .suggestedName(feedName(feed, result))
                    .description(metadata(result, "description"))
                    .homeUrl(validatedFeed.homeUrl())
                    .iconUrl(metadata(result, "iconUrl"))
                    .recommendedType(recommendedType(result.items()))
                    .feedCandidates(java.util.stream.StreamSupport.stream(
                            JsonPayloads.parseJson(result.diagnosticJson()).path("feedCandidates").spliterator(), false)
                            .map(com.fasterxml.jackson.databind.JsonNode::asText).toList())
                    .sampleCount(sampleCount)
                    .htmlDiscovered(htmlDiscovered)
                    .message(htmlDiscovered ? "已从网站发现可订阅 Feed" : "订阅源识别成功")
                    .samples(InspirationSourceSampleVO.from(result.items(), VALIDATION_SAMPLE_LIMIT))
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
     * 优先复用 System RSS，否则在当前 Workspace 创建或复用，并建立当前用户关注关系。
     */
    public InspirationFollowVO createCustomSubscription(
            WorkspaceRequestContext context,
            InspirationCustomSubscriptionForm form
    ) {
        WorkspaceRequestContext safeContext = requireContext(context);
        if (form == null) throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        if (form.getCustomTitle() == null && !clean(form.getName()).isBlank()) form.setCustomTitle(form.getName());
        form.validateSettings();
        CustomFeed feed = normalizeForm(form);
        HotspotFetchResult validation = sourceFetchService.previewResult(safeContext, fetchChannel(feed),
                VALIDATION_SAMPLE_LIMIT
        );
        if (validation == null || (validation.items().isEmpty() && !parsedFeed(validation))) {
            throw new BusinessException(Code.HOTSPOT_SOURCE_EMPTY_RESULT);
        }
        ValidatedFeed validatedFeed = validatedFeed(feed, validation);
        return persistenceService.createOrReuse(
                safeContext,
                validatedFeed.normalizedUrl(),
                feedName(feed, validation),
                feed.inspirationType(),
                validatedFeed.homeUrl(),
                form,
                JsonPayloads.parseJson(validation.diagnosticJson()).path("feedMetadata")
        );
    }

    private ValidatedFeed validatedFeed(CustomFeed feed, HotspotFetchResult result) {
        String resolvedFeedUrl = JsonPayloads.textField(
                JsonPayloads.parseJson(result == null ? "" : result.diagnosticJson()),
                "resolvedFeedUrl"
        );
        String normalizedUrl = identityService.canonicalSourceUrl(
                feed.normalizedUrl().startsWith("rsshub://") || resolvedFeedUrl.isBlank() ? feed.normalizedUrl() : resolvedFeedUrl
        );
        URI uri;
        try {
            uri = URI.create(normalizedUrl);
        } catch (Exception ex) {
            throw new BusinessException(Code.HOTSPOT_SOURCE_REQUEST_FAILED);
        }
        String scheme = clean(uri.getScheme()).toLowerCase();
        if (!Set.of("http", "https", "rsshub").contains(scheme) || clean(uri.getHost()).isBlank()) {
            throw new BusinessException(Code.HOTSPOT_SOURCE_REQUEST_FAILED);
        }
        String homeUrl = metadata(result, "homeUrl");
        if (homeUrl.isBlank()) homeUrl = "rsshub".equals(scheme) ? "" : scheme + "://" + uri.getAuthority();
        return new ValidatedFeed(normalizedUrl, homeUrl);
    }

    private HotspotFetchChannelDTO fetchChannel(CustomFeed feed) {
        ObjectNode config = HotspotSubscriptionProviderProperties.sourceConfig(feed.normalizedUrl(), feed.name());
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
        String url = identityService.canonicalSourceUrl(form == null ? "" : form.getUrl());
        URI uri;
        try {
            uri = URI.create(url);
        } catch (Exception ex) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        String scheme = clean(uri.getScheme()).toLowerCase();
        if (!Set.of("http", "https", "rsshub").contains(scheme) || clean(uri.getHost()).isBlank()) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        if (url.startsWith(RssHubHtmlTransform.PREFIX)) {
            persistenceService.requireTransformEnabled(url);
        }
        String normalizedUrl = url;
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
        String homeUrl = "rsshub".equals(scheme) ? "" : scheme + "://" + uri.getAuthority();
        return new CustomFeed(normalizedUrl, name, type, homeUrl);
    }

    private boolean parsedFeed(HotspotFetchResult result) {
        return result != null && JsonPayloads.parseJson(result.diagnosticJson()).path("feedParsed").asBoolean(false);
    }

    private String metadata(HotspotFetchResult result, String field) {
        return JsonPayloads.parseJson(result == null ? "" : result.diagnosticJson())
                .path("feedMetadata").path(field).asText("");
    }

    private String feedName(CustomFeed feed, HotspotFetchResult result) {
        String title = metadata(result, "title");
        if (title.isBlank() && feed.normalizedUrl().startsWith(RssHubHtmlTransform.PREFIX)) {
            var config = HotspotSubscriptionProviderProperties.sourceConfig(feed.normalizedUrl(), feed.name());
            title = RssHubHtmlTransform.htmlConfig(config.path("route").asText(), "")
                    .path("sourceName").asText("");
            if (title.isBlank()) title = JsonPayloads.parseJson(result.diagnosticJson()).path("pageTitle").asText("");
        }
        return title.isBlank() ? feed.name() : title.substring(0, Math.min(255, title.length()));
    }

    public static String recommendedType(List<HotspotFetchedItem> items) {
        if (items == null || items.isEmpty()) return "article";
        for (String type : List.of("audio", "video")) {
            if (items.stream().filter(item -> item.media().stream().anyMatch(media -> type.equals(media.type())))
                    .count() * 2 >= items.size()) return type;
        }
        return "article";
    }

    private WorkspaceRequestContext requireContext(WorkspaceRequestContext context) {
        if (context == null
                || context.getWorkspaceId() == null
                || context.getOperatorUserId() == null
                || !workspaceService.isActiveMember(context.getWorkspaceId(), context.getOperatorUserId())) {
            throw new BusinessException(Code.ACCESS_DENIED);
        }
        persistenceService.requireSourceCreation(false);
        return context;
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
