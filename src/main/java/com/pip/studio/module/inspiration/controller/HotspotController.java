package com.pip.studio.module.inspiration.controller;

import com.pip.studio.common.result.BaseResult;
import com.pip.studio.common.result.BaseResultFactory;
import com.pip.studio.module.inspiration.model.form.HotspotExpansionGenerateForm;
import com.pip.studio.module.inspiration.model.form.HotspotExpansionListForm;
import com.pip.studio.module.inspiration.model.form.HotspotExpansionSelectForm;
import com.pip.studio.module.inspiration.model.form.HotspotArticlePreviewForm;
import com.pip.studio.module.inspiration.model.form.HotspotDetailForm;
import com.pip.studio.module.inspiration.model.form.HotspotListForm;
import com.pip.studio.module.inspiration.model.form.HotspotTrendForm;
import com.pip.studio.module.inspiration.model.vo.HotspotArticlePreviewVO;
import com.pip.studio.module.inspiration.model.vo.HotspotChannelVO;
import com.pip.studio.module.inspiration.model.vo.HotspotDetailVO;
import com.pip.studio.module.inspiration.model.vo.HotspotExpansionCreatePayloadVO;
import com.pip.studio.module.inspiration.model.vo.HotspotExpansionVO;
import com.pip.studio.module.inspiration.model.vo.HotspotFilterVO;
import com.pip.studio.module.inspiration.model.vo.HotspotIndustryVO;
import com.pip.studio.module.inspiration.model.vo.HotspotListVO;
import com.pip.studio.module.inspiration.model.vo.HotspotRefreshVO;
import com.pip.studio.module.inspiration.model.vo.HotspotChannelStatusVO;
import com.pip.studio.module.inspiration.model.vo.HotspotTrendVO;
import com.pip.studio.module.inspiration.model.vo.InspirationContentFetchVO;
import com.pip.studio.module.inspiration.model.vo.InspirationContentStatusVO;
import com.pip.studio.module.inspiration.model.vo.InspirationSubscriptionDetailVO;
import com.pip.studio.module.inspiration.service.article.HotspotArticleReferenceService;
import com.pip.studio.module.inspiration.service.collect.HotspotRefreshOrchestrationService;
import com.pip.studio.module.inspiration.service.content.OriginalContentFetchService;
import com.pip.studio.module.inspiration.service.expansion.HotspotExpansionService;
import com.pip.studio.module.inspiration.service.query.HotspotFilterQueryService;
import com.pip.studio.module.inspiration.service.query.HotspotLiveQueryService;
import com.pip.studio.module.inspiration.service.query.HotspotChannelGovernanceQueryService;
import com.pip.studio.module.inspiration.service.query.InspirationSubscriptionQueryService;
import com.pip.studio.module.inspiration.service.trend.HotspotTrendService;
import com.pip.studio.module.user.model.dto.CurrentUserIdentity;
import com.pip.studio.module.user.model.dto.UserRefDTO;
import com.pip.studio.module.user.service.UserService;
import com.pip.studio.module.workspace.service.WorkspaceContextService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 热点接口，负责灵感热点列表查询。
 */
@Tag(name = "热点", description = "灵感热点列表接口")
@RestController
@RequestMapping("/inspiration")
@RequiredArgsConstructor
public class HotspotController {

    private final UserService userService;
    private final HotspotLiveQueryService hotspotLiveQueryService;
    private final HotspotFilterQueryService hotspotFilterQueryService;
    private final HotspotChannelGovernanceQueryService hotspotChannelGovernanceQueryService;
    private final HotspotTrendService hotspotTrendService;
    private final HotspotExpansionService hotspotExpansionService;
    private final HotspotArticleReferenceService hotspotArticleReferenceService;
    private final HotspotRefreshOrchestrationService hotspotRefreshOrchestrationService;
    private final InspirationSubscriptionQueryService subscriptionQueryService;
    private final OriginalContentFetchService originalContentFetchService;
    private final WorkspaceContextService workspaceContextService;

    /**
     * 查询全球热点列表。
     *
     * @param form    查询参数
     * @param session 当前 HTTP 会话
     * @return 热点列表响应
     */
    @Operation(summary = "查询全球热点列表")
    @GetMapping("/hotspot/list")
    public BaseResult<HotspotListVO> globalHotspots(@ModelAttribute HotspotListForm form, HttpSession session) {
        userService.currentUserIdentity(session);
        return BaseResultFactory.creatSuccessResult(hotspotLiveQueryService.listHotspots(
                form,
                workspaceContextService.resolveCurrent("inspiration.hotspot.list")
        ));
    }

    /**
     * 查询热点详情。
     *
     * @param form    查询参数
     * @param session 当前 HTTP 会话
     * @return 热点详情
     */
    @Operation(summary = "查询热点详情")
    @GetMapping("/hotspot/detail")
    public BaseResult<HotspotDetailVO> hotspotDetail(@ModelAttribute HotspotDetailForm form, HttpSession session) {
        userService.currentUserIdentity(session);
        return BaseResultFactory.creatSuccessResult(hotspotLiveQueryService.detail(form));
    }

    @Operation(summary = "查询热点来源阅读详情")
    @GetMapping("/hotspot/source/detail")
    public BaseResult<InspirationSubscriptionDetailVO> hotspotSourceDetail(
            @RequestParam Long hotspotItemId,
            @RequestParam Long channelItemId,
            HttpSession session
    ) {
        userService.currentUserIdentity(session);
        return BaseResultFactory.creatSuccessResult(subscriptionQueryService.hotspotSourceDetail(
                workspaceContextService.resolveCurrent("inspiration.hotspot.source.detail"),
                hotspotItemId,
                channelItemId
        ));
    }

    @Operation(summary = "提交热点来源原文补齐任务")
    @PostMapping("/hotspot/source/content/fetch")
    public BaseResult<InspirationContentFetchVO> hotspotSourceContentFetch(
            @RequestParam Long hotspotItemId,
            @RequestParam Long channelItemId,
            HttpSession session
    ) {
        userService.currentUserIdentity(session);
        return BaseResultFactory.creatSuccessResult(originalContentFetchService.submitHotspotSource(
                workspaceContextService.resolveCurrent("inspiration.hotspot.source.content.fetch"),
                hotspotItemId,
                channelItemId
        ));
    }

    @Operation(summary = "查询热点来源原文补齐状态")
    @GetMapping("/hotspot/source/content/status")
    public BaseResult<InspirationContentStatusVO> hotspotSourceContentStatus(
            @RequestParam Long hotspotItemId,
            @RequestParam Long channelItemId,
            HttpSession session
    ) {
        userService.currentUserIdentity(session);
        return BaseResultFactory.creatSuccessResult(originalContentFetchService.hotspotSourceStatus(
                workspaceContextService.resolveCurrent("inspiration.hotspot.source.content.status"),
                hotspotItemId,
                channelItemId
        ));
    }

    /**
     * 查询热点短窗口趋势。
     *
     * @param form    查询参数
     * @param session 当前 HTTP 会话
     * @return 热点趋势
     */
    @Operation(summary = "查询热点短窗口趋势")
    @GetMapping("/hotspot/trend")
    public BaseResult<HotspotTrendVO> hotspotTrend(@ModelAttribute HotspotTrendForm form, HttpSession session) {
        userService.currentUserIdentity(session);
        return BaseResultFactory.creatSuccessResult(hotspotTrendService.trend(form));
    }

    /**
     * 查询热榜页面需要的渠道和行业筛选项。
     *
     * @param session 当前 HTTP 会话
     * @return 热榜筛选项
     */
    @Operation(summary = "查询热榜筛选项")
    @GetMapping("/hotspot/filter")
    public BaseResult<HotspotFilterVO> hotspotFilters(HttpSession session) {
        userService.currentUserIdentity(session);
        return BaseResultFactory.creatSuccessResult(hotspotFilterQueryService.listFilters());
    }

    /**
     * 查询热点渠道筛选项。
     *
     * @param session 当前 HTTP 会话
     * @return 渠道筛选项
     */
    @Operation(summary = "查询热点渠道筛选项")
    @GetMapping("/hotspot/channel/list")
    public BaseResult<List<HotspotChannelVO>> hotspotChannels(HttpSession session) {
        userService.currentUserIdentity(session);
        return BaseResultFactory.creatSuccessResult(hotspotFilterQueryService.listSourceFilters());
    }

    /**
     * 查询热点渠道状态。
     *
     * @param status      渠道状态
     * @param region      区域
     * @param collectMode 采集模式
     * @param limit       返回数量
     * @param offset      起始偏移
     * @param session     当前 HTTP 会话
     * @return 渠道状态列表
     */
    @Operation(summary = "查询热点渠道状态")
    @GetMapping("/hotspot/channel/status")
    public BaseResult<List<HotspotChannelStatusVO>> hotspotChannelStatus(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String region,
            @RequestParam(required = false) String collectMode,
            @RequestParam(defaultValue = "100") Integer limit,
            @RequestParam(defaultValue = "0") Integer offset,
            HttpSession session
    ) {
        userService.currentUserIdentity(session);
        return BaseResultFactory.creatSuccessResult(hotspotChannelGovernanceQueryService.listChannelStatuses(status, region, collectMode, limit, offset));
    }

    /**
     * 查询热点行业筛选项。
     *
     * @param session 当前 HTTP 会话
     * @return 行业筛选项
     */
    @Operation(summary = "查询热点行业筛选项")
    @GetMapping("/hotspot/industry/list")
    public BaseResult<List<HotspotIndustryVO>> hotspotIndustries(HttpSession session) {
        userService.currentUserIdentity(session);
        return BaseResultFactory.creatSuccessResult(hotspotFilterQueryService.listIndustryFilters());
    }

    /**
     * 查询当前用户对某热点的历史拓展结果。
     *
     * @param form    查询参数
     * @param session 当前 HTTP 会话
     * @return 历史拓展结果
     */
    @Operation(summary = "查询热点拓展结果")
    @GetMapping("/hotspot/expansion/list")
    public BaseResult<List<HotspotExpansionVO>> hotspotExpansionList(@ModelAttribute HotspotExpansionListForm form, HttpSession session) {
        CurrentUserIdentity user = userService.currentUserIdentity(session);
        return BaseResultFactory.creatSuccessResult(hotspotExpansionService.listExpansions(
                workspaceContextService.resolveCurrent("web"),
                toUserRef(user),
                form
        ));
    }

    /**
     * 查询当前用户的一次热点发散临时 session。
     *
     * @param sessionId 发散 session ID
     * @param session   当前 HTTP 会话
     * @return 临时发散结果
     */
    @Operation(summary = "查询热点拓展临时会话")
    @GetMapping("/hotspot/expansion/session")
    public BaseResult<HotspotExpansionVO> hotspotExpansionSession(@RequestParam String sessionId, HttpSession session) {
        CurrentUserIdentity user = userService.currentUserIdentity(session);
        return BaseResultFactory.creatSuccessResult(hotspotExpansionService.sessionExpansion(
                workspaceContextService.resolveCurrent("web"),
                toUserRef(user),
                sessionId
        ));
    }

    /**
     * 提交热点个性化拓展生成任务。
     *
     * @param form    生成请求
     * @param session 当前 HTTP 会话
     * @return 拓展任务响应
     */
    @Operation(summary = "生成热点个性化拓展")
    @PostMapping("/hotspot/expansion/generate")
    public BaseResult<HotspotExpansionVO> hotspotExpansionGenerate(
            @org.springframework.web.bind.annotation.RequestBody(required = false) HotspotExpansionGenerateForm form,
            HttpSession session
    ) {
        CurrentUserIdentity user = userService.currentUserIdentity(session);
        HotspotExpansionGenerateForm payload = form == null ? new HotspotExpansionGenerateForm() : form;
        return BaseResultFactory.creatSuccessResult(hotspotExpansionService.submitGeneration(
                workspaceContextService.resolveCurrent("web"),
                toUserRef(user),
                payload
        ));
    }

    /**
     * 选择热点拓展选题包并返回选题引用参数。
     *
     * @param form    选择请求
     * @param session 当前 HTTP 会话
     * @return 选题引用参数
     */
    @Operation(summary = "选择热点拓展选题")
    @PostMapping("/hotspot/expansion/select")
    public BaseResult<HotspotExpansionCreatePayloadVO> hotspotExpansionSelect(
            @org.springframework.web.bind.annotation.RequestBody(required = false) HotspotExpansionSelectForm form,
            HttpSession session
    ) {
        CurrentUserIdentity user = userService.currentUserIdentity(session);
        HotspotExpansionSelectForm payload = form == null ? new HotspotExpansionSelectForm() : form;
        return BaseResultFactory.creatSuccessResult(hotspotExpansionService.selectExpansionItem(
                workspaceContextService.resolveCurrent("web"),
                toUserRef(user),
                payload
        ));
    }

    /**
     * 按需预览热点原文摘要和引用摘录。该接口不保存完整正文，也不写引用快照。
     *
     * @param form    预览请求
     * @param session 当前 HTTP 会话
     * @return 原文摘要和少量摘录
     */
    @Operation(summary = "按需预览热点原文")
    @PostMapping("/hotspot/article/preview")
    public BaseResult<HotspotArticlePreviewVO> hotspotArticlePreview(
            @org.springframework.web.bind.annotation.RequestBody(required = false) HotspotArticlePreviewForm form,
            HttpSession session
    ) {
        CurrentUserIdentity user = userService.currentUserIdentity(session);
        HotspotArticlePreviewForm payload = form == null ? new HotspotArticlePreviewForm() : form;
        return BaseResultFactory.creatSuccessResult(hotspotArticleReferenceService.previewArticle(
                workspaceContextService.resolveCurrent("web"),
                toUserRef(user),
                payload
        ));
    }

    /**
     * 手动刷新全球热点来源。
     *
     * @param session 当前 HTTP 会话
     * @return 刷新结果
     */
    @Operation(summary = "手动刷新全球热点来源")
    @PostMapping("/hotspot/refresh")
    public BaseResult<HotspotRefreshVO> refreshGlobalHotspots(HttpSession session) {
        userService.currentUserIdentity(session);
        return BaseResultFactory.creatSuccessResult(
                hotspotRefreshOrchestrationService.submitRefreshJob(
                        workspaceContextService.resolveCurrent("manual")
                )
        );
    }

    /**
     * 手动刷新单个热点渠道。
     *
     * @param channelKey 渠道 key
     * @param session   当前 HTTP 会话
     * @return 刷新任务提交结果
     */
    @Operation(summary = "手动刷新单个热点渠道")
    @PostMapping("/hotspot/channel/refresh")
    public BaseResult<HotspotRefreshVO> refreshHotspotChannel(@RequestParam String channelKey, HttpSession session) {
        userService.currentUserIdentity(session);
        return BaseResultFactory.creatSuccessResult(
                hotspotRefreshOrchestrationService.submitHotlistSourceRefreshJob(
                        workspaceContextService.resolveCurrent("manual"),
                        channelKey
                )
        );
    }

    private UserRefDTO toUserRef(CurrentUserIdentity user) {
        return new UserRefDTO(user.userId(), user.name(), user.role());
    }

}
