package com.pip.studio.module.inspiration.controller;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.result.BaseResult;
import com.pip.studio.common.result.BaseResultFactory;
import com.pip.studio.module.external.hotspot.model.dto.MediaStreamDTO;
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
import com.pip.studio.module.inspiration.model.vo.InspirationCreationSubscriptionPageVO;
import com.pip.studio.module.inspiration.model.vo.CreationInspirationSuggestionVO;
import com.pip.studio.module.inspiration.model.vo.CreationHotspotSuggestionVO;
import com.pip.studio.module.inspiration.model.vo.CreationAccountSuggestionVO;
import com.pip.studio.module.content.model.form.CreativeBriefPreviewForm;
import com.pip.studio.module.inspiration.service.application.CreationInspirationRecommendationService;
import com.pip.studio.module.inspiration.service.application.CreationAccountRecommendationService;
import com.pip.studio.module.inspiration.service.application.SubscriptionActionFacade;
import com.pip.studio.module.inspiration.service.application.SubscriptionDiscoveryFacade;
import com.pip.studio.module.inspiration.service.application.SubscriptionQueryFacade;
import com.pip.studio.module.user.service.UserService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceContextService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import io.undertow.servlet.spec.HttpServletRequestImpl;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.util.WebUtils;
import org.xnio.IoUtils;

import java.io.EOFException;
import java.io.OutputStream;
import java.util.List;
import java.io.IOException;

/**
 * 灵感关注与热点订阅接口。
 */
@Tag(name = "灵感关注与订阅", description = "热榜关注、RSS 订阅、发现和已读接口")
@RestController
@RequestMapping("/inspiration")
@RequiredArgsConstructor
@Slf4j
public class InspirationSubscriptionController {

    private record MediaTransfer(long bytes, long firstByteMillis, boolean clientDisconnected) {}

    private final UserService userService;
    private final WorkspaceContextService workspaceContextService;
    private final SubscriptionQueryFacade subscriptionQueryFacade;
    private final CreationInspirationRecommendationService creationRecommendationService;
    private final CreationAccountRecommendationService accountRecommendationService;
    private final SubscriptionActionFacade subscriptionActionFacade;
    private final SubscriptionDiscoveryFacade subscriptionDiscoveryFacade;

    /** 已登录成员读取新增来源的公开配置。 */
    @Operation(summary = "读取当前 RSS 新增选项")
    @GetMapping("/subscription/options")
    public BaseResult<com.pip.studio.module.inspiration.model.vo.InspirationSubscriptionOptionsVO> options(HttpSession session) {
        context(session, "inspiration.subscription.options");
        return BaseResultFactory.creatSuccessResult(subscriptionDiscoveryFacade.options());
    }

    @Operation(summary = "查询当前用户灵感关注")
    @GetMapping("/follow/list")
    public BaseResult<List<InspirationFollowVO>> followList(
            @RequestParam(required = false) String followScene,
            @RequestParam(required = false) String inspirationType,
            HttpSession session
    ) {
        return BaseResultFactory.creatSuccessResult(
                subscriptionQueryFacade.listFollows(context(session, "inspiration.follow.list"), followScene, inspirationType)
        );
    }

    @Operation(summary = "创建或重新激活灵感关注")
    @PostMapping("/follow/create")
    public BaseResult<InspirationFollowVO> followCreate(
            @RequestBody(required = false) InspirationFollowCreateForm form,
            HttpSession session
    ) {
        return BaseResultFactory.creatSuccessResult(
                subscriptionActionFacade.createFollow(context(session, "inspiration.follow.create"), form)
        );
    }

    @Operation(summary = "分批创建首次订阅激活计划")
    @PostMapping("/follow/activation/batch")
    public BaseResult<InspirationActivationBatchVO> activationBatch(
            @RequestBody(required = false) InspirationActivationBatchForm form,
            HttpSession session
    ) {
        return BaseResultFactory.creatSuccessResult(
                subscriptionActionFacade.createActivation(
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
                subscriptionQueryFacade.activationProgress(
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
                subscriptionActionFacade.cancelActivation(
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
                subscriptionActionFacade.updateFollow(context(session, "inspiration.follow.update"), form)
        );
    }

    @Operation(summary = "取消灵感关注")
    @PostMapping("/follow/cancel")
    public BaseResult<InspirationFollowVO> followCancel(
            @RequestBody(required = false) InspirationFollowCancelForm form,
            HttpSession session
    ) {
        return BaseResultFactory.creatSuccessResult(
                subscriptionActionFacade.cancelFollow(context(session, "inspiration.follow.cancel"), form)
        );
    }

    @Operation(summary = "推进订阅频道已读游标")
    @PostMapping("/follow/read")
    public BaseResult<InspirationFollowVO> followRead(
            @RequestBody(required = false) InspirationFollowReadForm form,
            HttpSession session
    ) {
        return BaseResultFactory.creatSuccessResult(
                subscriptionActionFacade.readFollow(context(session, "inspiration.follow.read"), form)
        );
    }

    @Operation(summary = "标记单个或全部订阅频道已读")
    @PostMapping("/follow/read-all")
    public BaseResult<List<InspirationFollowVO>> followReadAll(
            @RequestBody(required = false) InspirationFollowReadAllForm form,
            HttpSession session
    ) {
        return BaseResultFactory.creatSuccessResult(
                subscriptionActionFacade.readAllFollows(context(session, "inspiration.follow.read-all"), form)
        );
    }

    @Operation(summary = "查询订阅混合时间流")
    @GetMapping("/subscription/list")
    public BaseResult<InspirationSubscriptionPageVO> subscriptionList(
            @ModelAttribute InspirationSubscriptionListForm form,
            HttpSession session
    ) {
        return BaseResultFactory.creatSuccessResult(
                subscriptionQueryFacade.listSubscriptions(context(session, "inspiration.subscription.list"), form)
        );
    }

    /** 创作选择器显式限定空间，仅查询本人已有订阅，不采集、不发散、不生成。 */
    @Operation(summary = "分页选择创作订阅灵感")
    @GetMapping("/creation/subscription/page")
    public BaseResult<InspirationCreationSubscriptionPageVO> creationSubscriptions(
            @RequestParam("workspaceId") Long workspaceId,
            @ModelAttribute InspirationSubscriptionListForm form,
            HttpSession session,
            HttpServletResponse response
    ) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, CacheControl.noStore().getHeaderValue());
        if (workspaceId == null || workspaceId <= 0) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        userService.currentUserIdentity(session);
        var page = subscriptionQueryFacade.listSubscriptions(
                workspaceContextService.resolveCurrent(workspaceId, "inspiration.creation.subscription.page"), form);
        return BaseResultFactory.creatSuccessResult(InspirationCreationSubscriptionPageVO.from(page));
    }

    /** 已选账号到本人订阅灵感的有界只读建议；结果不选择账号或保存来源。 */
    @Operation(summary = "推荐账号方向相关的订阅灵感")
    @PostMapping("/creation/subscription/recommendations")
    public BaseResult<List<CreationInspirationSuggestionVO>> creationRecommendations(
            @Valid @RequestBody CreativeBriefPreviewForm form,
            HttpSession session,
            HttpServletResponse response
    ) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, CacheControl.noStore().getHeaderValue());
        userService.currentUserIdentity(session);
        return BaseResultFactory.creatSuccessResult(creationRecommendationService
                .recommend(workspaceContextService.resolveCurrent(form.workspaceId(), "inspiration.creation.recommend"), form)
                .stream().map(CreationInspirationSuggestionVO::from).toList());
    }

    /** 已选账号到公开热点的建议；不限制来源形式，也不产生收费发散任务。 */
    @Operation(summary = "推荐账号方向相关的热点")
    @PostMapping("/creation/hotspot/recommendations")
    public BaseResult<List<CreationHotspotSuggestionVO>> creationHotspotRecommendations(
            @Valid @RequestBody CreativeBriefPreviewForm form,
            HttpSession session,
            HttpServletResponse response
    ) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, CacheControl.noStore().getHeaderValue());
        userService.currentUserIdentity(session);
        return BaseResultFactory.creatSuccessResult(creationRecommendationService
                .recommendHotspots(workspaceContextService.resolveCurrent(
                        form.workspaceId(), "inspiration.creation.hotspot.recommend"), form)
                .stream().map(CreationHotspotSuggestionVO::from).toList());
    }

    /** 一个来源到真实账号的建议；可跳过、可换账号，不改变已保存的 Brief。 */
    @Operation(summary = "推荐灵感适用账号")
    @GetMapping("/creation/account/recommendations")
    public BaseResult<List<CreationAccountSuggestionVO>> accountRecommendations(
            @RequestParam("workspaceId") Long workspaceId,
            @RequestParam(name = "channelItemId", required = false) Long channelItemId,
            @RequestParam(name = "hotspotItemId", required = false) Long hotspotItemId,
            HttpSession session,
            HttpServletResponse response
    ) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, CacheControl.noStore().getHeaderValue());
        if (workspaceId == null || workspaceId <= 0) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        userService.currentUserIdentity(session);
        return BaseResultFactory.creatSuccessResult(accountRecommendationService.recommend(
                workspaceContextService.resolveCurrent(workspaceId, "inspiration.creation.account.recommend"),
                channelItemId, hotspotItemId).stream().map(CreationAccountSuggestionVO::from).toList());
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
                subscriptionQueryFacade.listSubscriptionChannel(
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
                subscriptionQueryFacade.listImageMedia(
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
                subscriptionQueryFacade.subscriptionDetail(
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
                subscriptionActionFacade.fetchContent(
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
                subscriptionQueryFacade.contentStatus(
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
            HttpSession session,
            HttpServletResponse response
    ) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, CacheControl.noStore().getHeaderValue());
        return BaseResultFactory.creatSuccessResult(
                subscriptionQueryFacade.mediaPlayback(
                        context(session, "inspiration.subscription.item.media.playback"),
                        itemId,
                        mediaKey
                )
        );
    }

    @Operation(summary = "凭短期媒体授权按需播放视频，不保存文件")
    @GetMapping("/subscription/item/media/stream")
    public void subscriptionItemMediaStream(
            @RequestParam String ticket,
            @RequestHeader(value = HttpHeaders.RANGE, required = false) String range,
            HttpServletRequest request,
            HttpServletResponse response
    ) {
        long requestStarted = System.nanoTime();
        String rangeLabel = logRange(range);
        response.setHeader(HttpHeaders.CACHE_CONTROL, "private, no-store");
        response.setHeader("X-Accel-Buffering", "no");
        response.setHeader("X-Content-Type-Options", "nosniff");
        boolean head = "HEAD".equals(request.getMethod());
        var originalHeaders = new HttpHeaders();
        response.getHeaderNames().forEach(name -> originalHeaders.addAll(name, List.copyOf(response.getHeaders(name))));
        for (int attempt = 1; attempt <= 2; attempt++) {
            boolean abortResponse = false;
            long openStarted = System.nanoTime();
            try (var stream = subscriptionQueryFacade.openMediaStream(ticket, range, head)) {
                long openMillis = elapsedMillis(openStarted);
                response.setStatus(stream.status());
                stream.headers().forEach(response::setHeader);
                if ("true".equals(request.getParameter("download")) && stream.status() < 300) {
                    response.setHeader(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"video.mp4\"");
                }
                if (stream.status() == HttpServletResponse.SC_REQUESTED_RANGE_NOT_SATISFIABLE) {
                    response.setContentLength(0);
                } else if (!head) {
                    try {
                        MediaTransfer transfer = writeMediaBody(stream, response);
                        long totalMillis = elapsedMillis(requestStarted);
                        String outcome = transfer.clientDisconnected() ? "client_disconnected" : "complete";
                        if (totalMillis >= 1000 || transfer.clientDisconnected()) {
                            log.info("视频流传输 range={} cacheHit={} status={} openMs={} firstByteMs={} totalMs={} bytes={} outcome={}",
                                    rangeLabel, stream.cacheHit(), stream.status(), openMillis, transfer.firstByteMillis(),
                                    totalMillis, transfer.bytes(), outcome);
                        } else {
                            log.debug("视频流传输 range={} cacheHit={} status={} openMs={} firstByteMs={} totalMs={} bytes={} outcome={}",
                                    rangeLabel, stream.cacheHit(), stream.status(), openMillis, transfer.firstByteMillis(),
                                    totalMillis, transfer.bytes(), outcome);
                        }
                    } catch (IOException upstream) {
                        if (response.isCommitted()) {
                            log.warn("视频流在响应提交后中断 range={} cacheHit={} status={} openMs={} totalMs={} error={}",
                                    rangeLabel, stream.cacheHit(), stream.status(), openMillis, elapsedMillis(requestStarted),
                                    upstream.getClass().getSimpleName());
                            abortResponse = true;
                            return;
                        }
                        response.reset();
                        originalHeaders.forEach((name, values) -> values.forEach(value -> response.addHeader(name, value)));
                        if (attempt == 1 && !Thread.currentThread().isInterrupted()) {
                            log.debug("视频流读取中断，重试一次 range={} error={}", rangeLabel, upstream.getClass().getSimpleName());
                            continue;
                        }
                        log.warn("视频来源读取失败 range={} totalMs={} error={}", rangeLabel,
                                elapsedMillis(requestStarted), upstream.getClass().getSimpleName());
                        response.setStatus(HttpServletResponse.SC_BAD_GATEWAY);
                        response.setContentLength(0);
                    }
                }
            } catch (BusinessException exception) {
                int code = exception.getCodeInt();
                int status = code == Code.PARAM_VERIFY_FAILED.getCode() ? HttpServletResponse.SC_BAD_REQUEST
                        : code == Code.ACCESS_DENIED.getCode() || code == Code.WORKSPACE_FORBIDDEN.getCode()
                                ? HttpServletResponse.SC_FORBIDDEN
                        : code == Code.RESOURCE_NOT_FOUND.getCode() ? HttpServletResponse.SC_NOT_FOUND
                        : HttpServletResponse.SC_BAD_GATEWAY;
                response.setStatus(status);
                log.warn("视频流打开失败 range={} totalMs={} status={}", rangeLabel, elapsedMillis(requestStarted), status);
            } catch (IOException closeFailure) {
                log.debug("关闭视频来源流时连接已中断 ({})", closeFailure.getClass().getSimpleName());
            } finally {
                if (abortResponse) {
                    // Servlet 没有中止已提交响应的 API。正常结束会把无长度的残缺视频标记为完整。
                    var nativeRequest = WebUtils.getNativeRequest(request, HttpServletRequestImpl.class);
                    if (nativeRequest != null) IoUtils.safeClose(nativeRequest.getExchange().getConnection());
                }
            }
            return;
        }
    }

    /** 浏览器停止读取时立即返回并关闭来源。只有来源读取失败才允许重试。 */
    private MediaTransfer writeMediaBody(MediaStreamDTO stream, HttpServletResponse response) throws IOException {
        long bodyStarted = System.nanoTime();
        OutputStream output;
        try {
            output = response.getOutputStream();
        } catch (IOException disconnected) {
            log.debug("视频响应已不可写 ({})", disconnected.getClass().getSimpleName());
            return new MediaTransfer(0, -1, true);
        }
        String length = stream.headers().get(HttpHeaders.CONTENT_LENGTH);
        long expected;
        try {
            expected = length == null ? -1 : Long.parseLong(length);
        } catch (NumberFormatException invalidLength) {
            throw new IOException("Invalid media Content-Length", invalidLength);
        }
        long copied = 0;
        long firstByteMillis = -1;
        boolean headersFlushed = false;
        byte[] buffer = new byte[64 * 1024];
        for (int count; (count = stream.body().read(buffer)) != -1;) {
            if (firstByteMillis < 0) firstByteMillis = elapsedMillis(bodyStarted);
            copied += count;
            if (expected >= 0 && copied > expected) throw new IOException("Media exceeds Content-Length");
            try {
                output.write(buffer, 0, count);
                if (!headersFlushed) {
                    response.flushBuffer();
                    headersFlushed = true;
                }
            } catch (IOException disconnected) {
                log.debug("播放器已停止读取视频 ({})", disconnected.getClass().getSimpleName());
                return new MediaTransfer(copied, firstByteMillis, true);
            }
        }
        if (expected >= 0 && copied < expected) {
            throw new EOFException("Received " + copied + " of " + expected + " media bytes");
        }
        return new MediaTransfer(copied, firstByteMillis, false);
    }

    private static long elapsedMillis(long started) {
        return java.util.concurrent.TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started);
    }

    private static String logRange(String range) {
        if (range == null || range.isBlank()) return "-";
        return range.length() <= 100 && range.matches("bytes=(?:[0-9]+-[0-9]*|-[0-9]+)") ? range : "invalid";
    }

    @Operation(summary = "查询一次采集记录真实命中的条目")
    @GetMapping("/collect-record/item/list")
    public BaseResult<List<InspirationCollectRecordItemVO>> collectRecordItems(
            @RequestParam Long collectRecordId,
            HttpSession session
    ) {
        return BaseResultFactory.creatSuccessResult(
                subscriptionQueryFacade.listCollectRecordItems(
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
                subscriptionDiscoveryFacade.categories(context(session, "inspiration.subscription.discovery.category"))
        );
    }

    @Operation(summary = "分页查询 RSS 发现平台")
    @GetMapping("/subscription/discovery/platform")
    public BaseResult<InspirationDiscoveryPlatformPageVO> subscriptionDiscoveryPlatforms(
            @ModelAttribute InspirationDiscoveryForm form,
            HttpSession session
    ) {
        return BaseResultFactory.creatSuccessResult(
                subscriptionDiscoveryFacade.platforms(context(session, "inspiration.subscription.discovery.platform"), form)
        );
    }

    @Operation(summary = "分页查询热门 RSS 渠道")
    @GetMapping("/subscription/discovery/popular")
    public BaseResult<InspirationDiscoveryChannelPageVO> subscriptionDiscoveryPopular(
            @ModelAttribute InspirationDiscoveryForm form,
            HttpSession session
    ) {
        return BaseResultFactory.creatSuccessResult(
                subscriptionDiscoveryFacade.popularChannels(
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
                subscriptionDiscoveryFacade.searchPlatforms(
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
                subscriptionDiscoveryFacade.channels(context(session, "inspiration.subscription.discovery.channel"), form)
        );
    }

    @Operation(summary = "预览 RSS 发现频道最近内容")
    @GetMapping("/subscription/discovery/channel/preview")
    public BaseResult<List<InspirationSubscriptionItemVO>> subscriptionDiscoveryChannelPreview(
            @RequestParam Long channelId,
            @RequestParam(required = false) Integer limit,
            HttpSession session
    ) {
        return BaseResultFactory.creatSuccessResult(
                subscriptionDiscoveryFacade.previewChannel(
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
                subscriptionDiscoveryFacade.validateCustomSubscription(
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
                subscriptionDiscoveryFacade.recognizeSource(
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
                subscriptionActionFacade.createCustomSubscription(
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
                subscriptionDiscoveryFacade.previewHtmlSubscription(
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
                subscriptionActionFacade.createHtmlSubscription(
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
                subscriptionDiscoveryFacade.previewOpml(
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
                subscriptionActionFacade.importOpml(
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
                subscriptionActionFacade.createTemplateSubscription(
                        context(session, "inspiration.subscription.template.create"),
                        form
                )
        );
    }

    @Operation(summary = "预览参数模板，不创建渠道或订阅")
    @PostMapping("/subscription/template/preview")
    public BaseResult<InspirationSourceRecognitionVO> templateSubscriptionPreview(
            @RequestBody InspirationTemplateSubscriptionForm form, HttpSession session) {
        return BaseResultFactory.creatSuccessResult(subscriptionDiscoveryFacade.previewTemplate(
                context(session, "inspiration.subscription.template.preview"), form));
    }

    private WorkspaceRequestContext context(HttpSession session, String requestSource) {
        userService.currentUserIdentity(session);
        return workspaceContextService.resolveCurrent(requestSource);
    }
}
