package com.pip.studio.module.inspiration.controller;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.result.BaseResult;
import com.pip.studio.common.result.BaseResultFactory;
import com.pip.studio.module.inspiration.model.form.InspirationCustomSubscriptionForm;
import com.pip.studio.module.inspiration.model.form.InspirationDiscoveryForm;
import com.pip.studio.module.inspiration.model.form.InspirationHtmlSubscriptionForm;
import com.pip.studio.module.inspiration.model.form.InspirationOpmlImportForm;
import com.pip.studio.module.inspiration.model.form.InspirationSourceRecognitionForm;
import com.pip.studio.module.inspiration.model.form.InspirationActivationBatchForm;
import com.pip.studio.module.inspiration.model.form.InspirationActivationCancelForm;
import com.pip.studio.module.inspiration.model.form.InspirationFollowCancelForm;
import com.pip.studio.module.inspiration.model.form.InspirationFollowCreateForm;
import com.pip.studio.module.inspiration.model.form.InspirationFollowReadAllForm;
import com.pip.studio.module.inspiration.model.form.InspirationFollowReadForm;
import com.pip.studio.module.inspiration.model.form.InspirationFollowUpdateForm;
import com.pip.studio.module.inspiration.model.form.InspirationImageMediaListForm;
import com.pip.studio.module.inspiration.model.form.InspirationSubscriptionListForm;
import com.pip.studio.module.inspiration.model.form.InspirationTemplateSubscriptionForm;
import com.pip.studio.module.inspiration.model.vo.InspirationCustomSubscriptionValidationVO;
import com.pip.studio.module.inspiration.model.vo.InspirationActivationBatchVO;
import com.pip.studio.module.inspiration.model.vo.InspirationActivationProgressVO;
import com.pip.studio.module.inspiration.model.vo.InspirationCollectRecordItemVO;
import com.pip.studio.module.inspiration.model.vo.InspirationContentFetchVO;
import com.pip.studio.module.inspiration.model.vo.InspirationContentStatusVO;
import com.pip.studio.module.inspiration.model.vo.InspirationDiscoveryCategoryVO;
import com.pip.studio.module.inspiration.model.vo.InspirationDiscoveryChannelPageVO;
import com.pip.studio.module.inspiration.model.vo.InspirationDiscoveryPlatformPageVO;
import com.pip.studio.module.inspiration.model.vo.InspirationFollowVO;
import com.pip.studio.module.inspiration.model.vo.InspirationHtmlSubscriptionPreviewVO;
import com.pip.studio.module.inspiration.model.vo.InspirationImageMediaPageVO;
import com.pip.studio.module.inspiration.model.vo.InspirationMediaVO;
import com.pip.studio.module.inspiration.model.vo.InspirationOpmlImportVO;
import com.pip.studio.module.inspiration.model.vo.InspirationOpmlPreviewVO;
import com.pip.studio.module.inspiration.model.vo.InspirationSourceRecognitionVO;
import com.pip.studio.module.inspiration.model.vo.InspirationSubscriptionDetailVO;
import com.pip.studio.module.inspiration.model.vo.InspirationSubscriptionItemVO;
import com.pip.studio.module.inspiration.model.vo.InspirationSubscriptionPageVO;
import com.pip.studio.module.inspiration.service.channel.InspirationChannelCatalogService;
import com.pip.studio.module.inspiration.service.channel.InspirationHtmlSubscriptionService;
import com.pip.studio.module.inspiration.service.channel.InspirationOpmlService;
import com.pip.studio.module.inspiration.service.channel.InspirationTemplateSubscriptionService;
import com.pip.studio.module.inspiration.service.content.OriginalContentFetchService;
import com.pip.studio.module.inspiration.service.follow.InspirationFollowService;
import com.pip.studio.module.inspiration.service.follow.InspirationActivationPlanService;
import com.pip.studio.module.inspiration.service.query.InspirationCollectRecordQueryService;
import com.pip.studio.module.inspiration.service.query.InspirationDiscoveryPreviewService;
import com.pip.studio.module.inspiration.service.query.InspirationDiscoveryService;
import com.pip.studio.module.inspiration.service.query.InspirationSubscriptionQueryService;
import com.pip.studio.module.user.service.UserService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceContextService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

/**
 * 灵感关注与热点订阅接口。
 */
@Tag(name = "灵感关注与订阅", description = "热榜关注、RSS 订阅、发现和已读接口")
@RestController
@RequestMapping("/inspiration")
@RequiredArgsConstructor
public class InspirationSubscriptionController {

    private final UserService userService;
    private final WorkspaceContextService workspaceContextService;
    private final InspirationFollowService followService;
    private final InspirationActivationPlanService activationPlanService;
    private final InspirationSubscriptionQueryService subscriptionQueryService;
    private final InspirationCollectRecordQueryService collectRecordQueryService;
    private final InspirationDiscoveryService discoveryService;
    private final InspirationDiscoveryPreviewService discoveryPreviewService;
    private final InspirationChannelCatalogService channelCatalogService;
    private final InspirationHtmlSubscriptionService htmlSubscriptionService;
    private final InspirationOpmlService opmlService;
    private final InspirationTemplateSubscriptionService templateSubscriptionService;
    private final OriginalContentFetchService originalContentFetchService;

    @Operation(summary = "查询当前用户灵感关注")
    @GetMapping("/follow/list")
    public BaseResult<List<InspirationFollowVO>> followList(
            @RequestParam(required = false) String followScene,
            @RequestParam(required = false) String inspirationType,
            HttpSession session
    ) {
        return BaseResultFactory.creatSuccessResult(
                followService.list(context(session, "inspiration.follow.list"), followScene, inspirationType)
        );
    }

    @Operation(summary = "创建或重新激活灵感关注")
    @PostMapping("/follow/create")
    public BaseResult<InspirationFollowVO> followCreate(
            @RequestBody(required = false) InspirationFollowCreateForm form,
            HttpSession session
    ) {
        return BaseResultFactory.creatSuccessResult(
                followService.create(context(session, "inspiration.follow.create"), form)
        );
    }

    @Operation(summary = "分批创建首次订阅激活计划")
    @PostMapping("/follow/activation/batch")
    public BaseResult<InspirationActivationBatchVO> activationBatch(
            @RequestBody(required = false) InspirationActivationBatchForm form,
            HttpSession session
    ) {
        return BaseResultFactory.creatSuccessResult(
                activationPlanService.create(
                        context(session, "inspiration.follow.activation.batch"),
                        form
                )
        );
    }

    @Operation(summary = "查询首次订阅激活计划进度")
    @GetMapping("/follow/activation/progress")
    public BaseResult<InspirationActivationProgressVO> activationProgress(
            @RequestParam String activationPlanId,
            HttpSession session
    ) {
        return BaseResultFactory.creatSuccessResult(
                activationPlanService.progress(
                        context(session, "inspiration.follow.activation.progress"),
                        activationPlanId
                )
        );
    }

    @Operation(summary = "取消首次订阅激活计划未完成部分")
    @PostMapping("/follow/activation/cancel")
    public BaseResult<InspirationActivationProgressVO> activationCancel(
            @RequestBody(required = false) InspirationActivationCancelForm form,
            HttpSession session
    ) {
        return BaseResultFactory.creatSuccessResult(
                activationPlanService.cancel(
                        context(session, "inspiration.follow.activation.cancel"),
                        form
                )
        );
    }

    @Operation(summary = "更新灵感关注置顶和排序")
    @PostMapping("/follow/update")
    public BaseResult<InspirationFollowVO> followUpdate(
            @RequestBody(required = false) InspirationFollowUpdateForm form,
            HttpSession session
    ) {
        return BaseResultFactory.creatSuccessResult(
                followService.update(context(session, "inspiration.follow.update"), form)
        );
    }

    @Operation(summary = "取消灵感关注")
    @PostMapping("/follow/cancel")
    public BaseResult<InspirationFollowVO> followCancel(
            @RequestBody(required = false) InspirationFollowCancelForm form,
            HttpSession session
    ) {
        return BaseResultFactory.creatSuccessResult(
                followService.cancel(context(session, "inspiration.follow.cancel"), form)
        );
    }

    @Operation(summary = "推进订阅频道已读游标")
    @PostMapping("/follow/read")
    public BaseResult<InspirationFollowVO> followRead(
            @RequestBody(required = false) InspirationFollowReadForm form,
            HttpSession session
    ) {
        return BaseResultFactory.creatSuccessResult(
                followService.read(context(session, "inspiration.follow.read"), form)
        );
    }

    @Operation(summary = "标记单个或全部订阅频道已读")
    @PostMapping("/follow/read-all")
    public BaseResult<List<InspirationFollowVO>> followReadAll(
            @RequestBody(required = false) InspirationFollowReadAllForm form,
            HttpSession session
    ) {
        return BaseResultFactory.creatSuccessResult(
                followService.readAll(context(session, "inspiration.follow.read-all"), form)
        );
    }

    @Operation(summary = "查询订阅混合时间流")
    @GetMapping("/subscription/list")
    public BaseResult<InspirationSubscriptionPageVO> subscriptionList(
            @ModelAttribute InspirationSubscriptionListForm form,
            HttpSession session
    ) {
        return BaseResultFactory.creatSuccessResult(
                subscriptionQueryService.list(context(session, "inspiration.subscription.list"), form)
        );
    }

    @Operation(summary = "查询单个订阅频道时间流")
    @GetMapping("/subscription/channel")
    public BaseResult<InspirationSubscriptionPageVO> subscriptionChannel(
            @ModelAttribute InspirationSubscriptionListForm form,
            HttpSession session
    ) {
        if (form == null || form.getChannelId() == null) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        return BaseResultFactory.creatSuccessResult(
                subscriptionQueryService.listChannel(
                        context(session, "inspiration.subscription.channel"),
                        form
                )
        );
    }

    @Operation(summary = "查询图片订阅媒体单元时间流")
    @GetMapping("/subscription/image/list")
    public BaseResult<InspirationImageMediaPageVO> subscriptionImageList(
            @ModelAttribute InspirationImageMediaListForm form,
            HttpSession session
    ) {
        return BaseResultFactory.creatSuccessResult(
                subscriptionQueryService.listImageMedia(
                        context(session, "inspiration.subscription.image.list"),
                        form
                )
        );
    }

    @Operation(summary = "按条目 ID 查询订阅阅读详情")
    @GetMapping("/subscription/item/detail")
    public BaseResult<InspirationSubscriptionDetailVO> subscriptionItemDetail(
            @RequestParam Long itemId,
            HttpSession session
    ) {
        return BaseResultFactory.creatSuccessResult(
                subscriptionQueryService.detail(
                        context(session, "inspiration.subscription.item.detail"),
                        itemId
                )
        );
    }

    @Operation(summary = "提交订阅条目原文补齐任务")
    @PostMapping("/subscription/item/content/fetch")
    public BaseResult<InspirationContentFetchVO> subscriptionItemContentFetch(
            @RequestParam Long itemId,
            HttpSession session
    ) {
        return BaseResultFactory.creatSuccessResult(
                originalContentFetchService.submit(
                        context(session, "inspiration.subscription.item.content.fetch"),
                        itemId
                )
        );
    }

    @Operation(summary = "查询订阅条目原文补齐状态")
    @GetMapping("/subscription/item/content/status")
    public BaseResult<InspirationContentStatusVO> subscriptionItemContentStatus(
            @RequestParam Long itemId,
            HttpSession session
    ) {
        return BaseResultFactory.creatSuccessResult(
                originalContentFetchService.status(
                        context(session, "inspiration.subscription.item.content.status"),
                        itemId
                )
        );
    }

    @Operation(summary = "解析订阅媒体运行时播放能力")
    @GetMapping("/subscription/item/media/playback")
    public BaseResult<InspirationMediaVO> subscriptionItemMediaPlayback(
            @RequestParam Long itemId,
            @RequestParam String mediaKey,
            HttpSession session
    ) {
        return BaseResultFactory.creatSuccessResult(
                subscriptionQueryService.playback(
                        context(session, "inspiration.subscription.item.media.playback"),
                        itemId,
                        mediaKey
                )
        );
    }

    @Operation(summary = "查询一次采集记录真实命中的条目")
    @GetMapping("/collect-record/item/list")
    public BaseResult<List<InspirationCollectRecordItemVO>> collectRecordItems(
            @RequestParam Long collectRecordId,
            HttpSession session
    ) {
        return BaseResultFactory.creatSuccessResult(
                collectRecordQueryService.listItems(
                        context(session, "inspiration.collect-record.item.list"),
                        collectRecordId
                )
        );
    }

    @Operation(summary = "查询 RSS 发现订阅类型")
    @GetMapping("/subscription/discovery/category")
    public BaseResult<List<InspirationDiscoveryCategoryVO>> subscriptionDiscoveryCategories(
            HttpSession session
    ) {
        return BaseResultFactory.creatSuccessResult(
                discoveryService.categories(context(session, "inspiration.subscription.discovery.category"))
        );
    }

    @Operation(summary = "分页查询 RSS 发现平台")
    @GetMapping("/subscription/discovery/platform")
    public BaseResult<InspirationDiscoveryPlatformPageVO> subscriptionDiscoveryPlatforms(
            @ModelAttribute InspirationDiscoveryForm form,
            HttpSession session
    ) {
        return BaseResultFactory.creatSuccessResult(
                discoveryService.platforms(context(session, "inspiration.subscription.discovery.platform"), form)
        );
    }

    @Operation(summary = "分页查询热门 RSS 渠道")
    @GetMapping("/subscription/discovery/popular")
    public BaseResult<InspirationDiscoveryChannelPageVO> subscriptionDiscoveryPopular(
            @ModelAttribute InspirationDiscoveryForm form,
            HttpSession session
    ) {
        return BaseResultFactory.creatSuccessResult(
                discoveryService.popularChannels(
                        context(session, "inspiration.subscription.discovery.popular"),
                        form
                )
        );
    }

    @Operation(summary = "搜索 RSS 发现平台")
    @GetMapping("/subscription/discovery/search")
    public BaseResult<InspirationDiscoveryPlatformPageVO> subscriptionDiscoverySearch(
            @ModelAttribute InspirationDiscoveryForm form,
            HttpSession session
    ) {
        return BaseResultFactory.creatSuccessResult(
                discoveryService.searchPlatforms(
                        context(session, "inspiration.subscription.discovery.search"),
                        form
                )
        );
    }

    @Operation(summary = "分页查询平台下的 RSS 渠道")
    @GetMapping("/subscription/discovery/channel")
    public BaseResult<InspirationDiscoveryChannelPageVO> subscriptionDiscoveryChannels(
            @ModelAttribute InspirationDiscoveryForm form,
            HttpSession session
    ) {
        return BaseResultFactory.creatSuccessResult(
                discoveryService.channels(context(session, "inspiration.subscription.discovery.channel"), form)
        );
    }

    @Operation(summary = "预览 RSS 发现频道最近内容")
    @GetMapping("/subscription/discovery/channel/preview")
    public BaseResult<List<InspirationSubscriptionItemVO>> subscriptionDiscoveryChannelPreview(
            @RequestParam Long channelId,
            @RequestParam(required = false, defaultValue = "6") Integer limit,
            HttpSession session
    ) {
        return BaseResultFactory.creatSuccessResult(
                discoveryPreviewService.preview(
                        context(session, "inspiration.subscription.discovery.channel.preview"),
                        channelId,
                        limit
                )
        );
    }

    @Operation(summary = "校验自定义 RSS/Atom")
    @PostMapping("/subscription/custom/validate")
    public BaseResult<InspirationCustomSubscriptionValidationVO> customSubscriptionValidate(
            @RequestBody(required = false) InspirationCustomSubscriptionForm form,
            HttpSession session
    ) {
        return BaseResultFactory.creatSuccessResult(
                channelCatalogService.validateCustomSubscription(
                        context(session, "inspiration.subscription.custom.validate"),
                        form
                )
        );
    }

    @Operation(summary = "识别 RSS、网站或可转换网页")
    @PostMapping("/subscription/source/recognize")
    public BaseResult<InspirationSourceRecognitionVO> subscriptionSourceRecognize(
            @RequestBody(required = false) InspirationSourceRecognitionForm form,
            HttpSession session
    ) {
        return BaseResultFactory.creatSuccessResult(
                channelCatalogService.recognizeSource(
                        context(session, "inspiration.subscription.source.recognize"),
                        form
                )
        );
    }

    @Operation(summary = "创建并关注自定义 RSS/Atom")
    @PostMapping("/subscription/custom/create")
    public BaseResult<InspirationFollowVO> customSubscriptionCreate(
            @RequestBody(required = false) InspirationCustomSubscriptionForm form,
            HttpSession session
    ) {
        return BaseResultFactory.creatSuccessResult(
                channelCatalogService.createCustomSubscription(
                        context(session, "inspiration.subscription.custom.create"),
                        form
                )
        );
    }

    @Operation(summary = "预览网页转 RSS")
    @PostMapping("/subscription/html/preview")
    public BaseResult<InspirationHtmlSubscriptionPreviewVO> htmlSubscriptionPreview(
            @RequestBody(required = false) InspirationHtmlSubscriptionForm form,
            HttpSession session
    ) {
        return BaseResultFactory.creatSuccessResult(
                htmlSubscriptionService.preview(
                        context(session, "inspiration.subscription.html.preview"),
                        form
                )
        );
    }

    @Operation(summary = "创建并关注网页转 RSS 频道")
    @PostMapping("/subscription/html/create")
    public BaseResult<InspirationFollowVO> htmlSubscriptionCreate(
            @RequestBody(required = false) InspirationHtmlSubscriptionForm form,
            HttpSession session
    ) {
        return BaseResultFactory.creatSuccessResult(
                htmlSubscriptionService.create(
                        context(session, "inspiration.subscription.html.create"),
                        form
                )
        );
    }

    @Operation(summary = "预览 OPML 订阅")
    @PostMapping(
            value = "/subscription/opml/preview",
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE
    )
    public BaseResult<InspirationOpmlPreviewVO> opmlPreview(
            @RequestParam("file") MultipartFile file,
            HttpSession session
    ) {
        return BaseResultFactory.creatSuccessResult(
                opmlService.preview(
                        context(session, "inspiration.subscription.opml.preview"),
                        file
                )
        );
    }

    @Operation(summary = "提交 OPML 异步导入")
    @PostMapping("/subscription/opml/import")
    public BaseResult<InspirationOpmlImportVO> opmlImport(
            @RequestBody(required = false) InspirationOpmlImportForm form,
            HttpSession session
    ) {
        return BaseResultFactory.creatSuccessResult(
                opmlService.submitImport(
                        context(session, "inspiration.subscription.opml.import"),
                        form
                )
        );
    }

    @Operation(summary = "实例化参数模板并创建 RSS 订阅")
    @PostMapping("/subscription/template/create")
    public BaseResult<InspirationFollowVO> templateSubscriptionCreate(
            @RequestBody(required = false) InspirationTemplateSubscriptionForm form,
            HttpSession session
    ) {
        return BaseResultFactory.creatSuccessResult(
                templateSubscriptionService.createSubscription(
                        context(session, "inspiration.subscription.template.create"),
                        form
                )
        );
    }

    private WorkspaceRequestContext context(HttpSession session, String requestSource) {
        userService.currentUserIdentity(session);
        return workspaceContextService.resolveCurrent(requestSource);
    }
}
