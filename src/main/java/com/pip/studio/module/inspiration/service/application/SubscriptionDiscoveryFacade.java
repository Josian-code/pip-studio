package com.pip.studio.module.inspiration.service.application;

import com.pip.studio.module.inspiration.model.form.InspirationCustomSubscriptionForm;
import com.pip.studio.module.inspiration.model.form.InspirationDiscoveryForm;
import com.pip.studio.module.inspiration.model.form.InspirationHtmlSubscriptionForm;
import com.pip.studio.module.inspiration.model.form.InspirationSourceRecognitionForm;
import com.pip.studio.module.inspiration.model.vo.InspirationCustomSubscriptionValidationVO;
import com.pip.studio.module.inspiration.model.vo.InspirationDiscoveryCategoryVO;
import com.pip.studio.module.inspiration.model.vo.InspirationDiscoveryChannelPageVO;
import com.pip.studio.module.inspiration.model.vo.InspirationDiscoveryPlatformPageVO;
import com.pip.studio.module.inspiration.model.vo.InspirationHtmlSubscriptionPreviewVO;
import com.pip.studio.module.inspiration.model.vo.InspirationOpmlPreviewVO;
import com.pip.studio.module.inspiration.model.vo.InspirationSourceRecognitionVO;
import com.pip.studio.module.inspiration.model.vo.InspirationSubscriptionItemVO;
import com.pip.studio.module.inspiration.service.subscription.InspirationChannelCatalogService;
import com.pip.studio.module.inspiration.service.subscription.InspirationHtmlSubscriptionService;
import com.pip.studio.module.inspiration.service.subscription.InspirationOpmlService;
import com.pip.studio.module.inspiration.service.subscription.InspirationDiscoveryPreviewService;
import com.pip.studio.module.inspiration.service.subscription.InspirationDiscoveryService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

/** 订阅发现目录、预览和来源识别用例入口。 */
@Service
@RequiredArgsConstructor
public class SubscriptionDiscoveryFacade {

    private final InspirationDiscoveryService discoveryService;
    private final InspirationDiscoveryPreviewService discoveryPreviewService;
    private final InspirationChannelCatalogService channelCatalogService;
    private final InspirationHtmlSubscriptionService htmlSubscriptionService;
    private final InspirationOpmlService opmlService;

    public List<InspirationDiscoveryCategoryVO> categories(WorkspaceRequestContext context) {
        return discoveryService.categories(context);
    }

    public InspirationDiscoveryPlatformPageVO platforms(
            WorkspaceRequestContext context,
            InspirationDiscoveryForm form
    ) {
        return discoveryService.platforms(context, form);
    }

    public InspirationDiscoveryChannelPageVO popularChannels(
            WorkspaceRequestContext context,
            InspirationDiscoveryForm form
    ) {
        return discoveryService.popularChannels(context, form);
    }

    public InspirationDiscoveryPlatformPageVO searchPlatforms(
            WorkspaceRequestContext context,
            InspirationDiscoveryForm form
    ) {
        return discoveryService.searchPlatforms(context, form);
    }

    public InspirationDiscoveryChannelPageVO channels(
            WorkspaceRequestContext context,
            InspirationDiscoveryForm form
    ) {
        return discoveryService.channels(context, form);
    }

    public List<InspirationSubscriptionItemVO> previewChannel(
            WorkspaceRequestContext context,
            Long channelId,
            Integer limit
    ) {
        return discoveryPreviewService.preview(context, channelId, limit);
    }

    public InspirationCustomSubscriptionValidationVO validateCustomSubscription(
            WorkspaceRequestContext context,
            InspirationCustomSubscriptionForm form
    ) {
        return channelCatalogService.validateCustomSubscription(context, form);
    }

    public InspirationSourceRecognitionVO recognizeSource(
            WorkspaceRequestContext context,
            InspirationSourceRecognitionForm form
    ) {
        return channelCatalogService.recognizeSource(context, form);
    }

    public InspirationHtmlSubscriptionPreviewVO previewHtmlSubscription(
            WorkspaceRequestContext context,
            InspirationHtmlSubscriptionForm form
    ) {
        return htmlSubscriptionService.preview(context, form);
    }

    public InspirationOpmlPreviewVO previewOpml(WorkspaceRequestContext context, MultipartFile file) {
        return opmlService.preview(context, file);
    }
}
