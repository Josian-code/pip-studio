package com.pip.studio.module.inspiration.service.application;

import com.pip.studio.module.inspiration.model.form.InspirationActivationBatchForm;
import com.pip.studio.module.inspiration.model.form.InspirationActivationCancelForm;
import com.pip.studio.module.inspiration.model.form.InspirationCustomSubscriptionForm;
import com.pip.studio.module.inspiration.model.form.InspirationFollowCancelForm;
import com.pip.studio.module.inspiration.model.form.InspirationFollowCreateForm;
import com.pip.studio.module.inspiration.model.form.InspirationFollowReadAllForm;
import com.pip.studio.module.inspiration.model.form.InspirationFollowReadForm;
import com.pip.studio.module.inspiration.model.form.InspirationFollowUpdateForm;
import com.pip.studio.module.inspiration.model.form.InspirationHtmlSubscriptionForm;
import com.pip.studio.module.inspiration.model.form.InspirationOpmlImportForm;
import com.pip.studio.module.inspiration.model.form.InspirationTemplateSubscriptionForm;
import com.pip.studio.module.inspiration.model.vo.InspirationActivationBatchVO;
import com.pip.studio.module.inspiration.model.vo.InspirationActivationProgressVO;
import com.pip.studio.module.inspiration.model.vo.InspirationContentFetchVO;
import com.pip.studio.module.inspiration.model.vo.InspirationFollowVO;
import com.pip.studio.module.inspiration.model.vo.InspirationOpmlImportVO;
import com.pip.studio.module.inspiration.service.subscription.InspirationChannelCatalogService;
import com.pip.studio.module.inspiration.service.subscription.InspirationHtmlSubscriptionService;
import com.pip.studio.module.inspiration.service.subscription.InspirationOpmlService;
import com.pip.studio.module.inspiration.service.subscription.InspirationTemplateSubscriptionService;
import com.pip.studio.module.inspiration.service.content.OriginalContentFetchService;
import com.pip.studio.module.inspiration.service.subscription.InspirationActivationPlanService;
import com.pip.studio.module.inspiration.service.subscription.InspirationFollowService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

/** 订阅、关注和订阅扩展的写入用例入口。 */
@Service
@RequiredArgsConstructor
public class SubscriptionActionFacade {

    private final InspirationFollowService followService;
    private final InspirationActivationPlanService activationPlanService;
    private final InspirationChannelCatalogService channelCatalogService;
    private final InspirationHtmlSubscriptionService htmlSubscriptionService;
    private final InspirationOpmlService opmlService;
    private final InspirationTemplateSubscriptionService templateSubscriptionService;
    private final OriginalContentFetchService originalContentFetchService;

    public InspirationFollowVO createFollow(WorkspaceRequestContext context, InspirationFollowCreateForm form) {
        return followService.create(context, form);
    }

    public InspirationActivationBatchVO createActivation(
            WorkspaceRequestContext context,
            InspirationActivationBatchForm form
    ) {
        return activationPlanService.create(context, form);
    }

    public InspirationActivationProgressVO cancelActivation(
            WorkspaceRequestContext context,
            InspirationActivationCancelForm form
    ) {
        return activationPlanService.cancel(context, form);
    }

    public InspirationFollowVO updateFollow(WorkspaceRequestContext context, InspirationFollowUpdateForm form) {
        return followService.update(context, form);
    }

    public InspirationFollowVO cancelFollow(WorkspaceRequestContext context, InspirationFollowCancelForm form) {
        return followService.cancel(context, form);
    }

    public InspirationFollowVO readFollow(WorkspaceRequestContext context, InspirationFollowReadForm form) {
        return followService.read(context, form);
    }

    public List<InspirationFollowVO> readAllFollows(
            WorkspaceRequestContext context,
            InspirationFollowReadAllForm form
    ) {
        return followService.readAll(context, form);
    }

    public InspirationContentFetchVO fetchContent(WorkspaceRequestContext context, Long itemId) {
        return originalContentFetchService.submit(context, itemId);
    }

    public InspirationFollowVO createCustomSubscription(
            WorkspaceRequestContext context,
            InspirationCustomSubscriptionForm form
    ) {
        return channelCatalogService.createCustomSubscription(context, form);
    }

    public InspirationFollowVO createHtmlSubscription(
            WorkspaceRequestContext context,
            InspirationHtmlSubscriptionForm form
    ) {
        return htmlSubscriptionService.create(context, form);
    }

    public InspirationOpmlImportVO importOpml(
            WorkspaceRequestContext context,
            InspirationOpmlImportForm form
    ) {
        return opmlService.submitImport(context, form);
    }

    public InspirationFollowVO createTemplateSubscription(
            WorkspaceRequestContext context,
            InspirationTemplateSubscriptionForm form
    ) {
        return templateSubscriptionService.createSubscription(context, form);
    }
}
