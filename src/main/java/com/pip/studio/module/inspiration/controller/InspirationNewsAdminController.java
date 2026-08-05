package com.pip.studio.module.inspiration.controller;

import com.pip.studio.common.result.BaseResult;
import com.pip.studio.common.result.BaseResultFactory;
import com.pip.studio.common.result.PageResponseVO;
import com.pip.studio.common.code.Code;
import com.pip.studio.module.admin.service.AdminAccessService;
import com.pip.studio.module.inspiration.model.dto.HotspotChannelAdminQuery;
import com.pip.studio.module.inspiration.model.dto.InspirationNewsPlatformQuery;
import com.pip.studio.module.inspiration.model.form.admin.InspirationAdminChannelDetailForm;
import com.pip.studio.module.inspiration.model.form.admin.InspirationAdminAuditListForm;
import com.pip.studio.module.inspiration.model.form.admin.InspirationAdminChannelItemDetailForm;
import com.pip.studio.module.inspiration.model.form.admin.InspirationAdminChannelItemListForm;
import com.pip.studio.module.inspiration.model.form.admin.InspirationAdminChannelListForm;
import com.pip.studio.module.inspiration.model.form.admin.InspirationAdminIssueListForm;
import com.pip.studio.module.inspiration.model.form.admin.InspirationAdminOverviewForm;
import com.pip.studio.module.inspiration.model.form.admin.InspirationAdminHotspotDetailForm;
import com.pip.studio.module.inspiration.model.form.admin.InspirationAdminHotspotSourceListForm;
import com.pip.studio.module.inspiration.model.form.admin.InspirationAdminPlatformDetailForm;
import com.pip.studio.module.inspiration.model.form.admin.InspirationAdminPlatformListForm;
import com.pip.studio.module.inspiration.model.form.admin.InspirationAdminPlatformCreateForm;
import com.pip.studio.module.inspiration.model.form.admin.InspirationAdminPlatformUpdateForm;
import com.pip.studio.module.inspiration.model.form.admin.InspirationAdminChannelCreateForm;
import com.pip.studio.module.inspiration.model.form.admin.InspirationAdminChannelUpdateForm;
import com.pip.studio.module.inspiration.model.form.admin.InspirationAdminChannelCollectJobForm;
import com.pip.studio.module.inspiration.model.form.admin.InspirationAdminChannelConfigSchemaForm;
import com.pip.studio.module.inspiration.model.form.admin.InspirationAdminBatchJobForm;
import com.pip.studio.module.inspiration.model.form.admin.InspirationAdminBatchPreviewForm;
import com.pip.studio.module.inspiration.model.form.admin.InspirationAdminBatchResultListForm;
import com.pip.studio.module.inspiration.model.form.admin.InspirationAdminProfileDetailForm;
import com.pip.studio.module.inspiration.model.form.admin.InspirationAdminRecordDetailForm;
import com.pip.studio.module.inspiration.model.form.admin.InspirationAdminRunListForm;
import com.pip.studio.module.inspiration.model.form.admin.InspirationAdminRunItemListForm;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminCatalogStatusVO;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminChangePreviewVO;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminAuditVO;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminChannelItemVO;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminChannelVO;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminChannelCollectJobVO;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminChannelConfigSchemaVO;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminBatchJobVO;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminBatchPreviewVO;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminBatchPolicyVO;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminBatchResultPageVO;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminConfigProfileVO;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminDependencyVO;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminIssueVO;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminHotspotSourceVO;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminHotspotVO;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminObservationVO;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminOverviewVO;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminPlatformRunSummaryVO;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminPlatformUserSummaryVO;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminPlatformVO;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminRetentionVO;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminRunVO;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminRunEvidenceVO;
import com.pip.studio.module.inspiration.model.vo.admin.InspirationAdminSubscriptionSummaryVO;
import com.pip.studio.module.inspiration.service.query.InspirationNewsAdminQueryService;
import com.pip.studio.module.inspiration.service.admin.InspirationAdminChannelManagementService;
import com.pip.studio.module.inspiration.service.admin.InspirationAdminChannelTaskService;
import com.pip.studio.module.inspiration.service.admin.InspirationAdminChannelConfigSchemaService;
import com.pip.studio.module.inspiration.service.admin.InspirationAdminBatchGovernanceService;
import com.pip.studio.module.inspiration.service.admin.InspirationAdminPlatformManagementService;
import com.pip.studio.module.inspiration.service.query.InspirationAdminBatchResultQueryService;
import com.pip.studio.module.user.model.dto.CurrentUserIdentity;
import com.pip.studio.module.user.service.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 灵感资讯选题后台接口。
 *
 * <p>查询接口只读取数据库、缓存和部署配置事实；外部采集、联网验证和恢复必须通过显式异步任务接口受理。</p>
 */
@Tag(name = "灵感资讯选题后台", description = "运行总览、平台、渠道、采集治理、采集记录和系统配置")
@RestController
@RequestMapping("/admin/inspiration/news")
@RequiredArgsConstructor
public class InspirationNewsAdminController {

    private final UserService userService;
    private final AdminAccessService adminAccessService;
    private final InspirationNewsAdminQueryService queryService;
    private final InspirationAdminPlatformManagementService platformManagementService;
    private final InspirationAdminChannelManagementService channelManagementService;
    private final InspirationAdminChannelTaskService channelTaskService;
    private final InspirationAdminChannelConfigSchemaService channelConfigSchemaService;
    private final InspirationAdminBatchGovernanceService batchGovernanceService;
    private final InspirationAdminBatchResultQueryService batchResultQueryService;

    /**
     * 查询渠道结构化采集配置字段和值。敏感来源和凭据只返回状态。
     */
    @Operation(summary = "查询渠道结构化采集配置")
    @GetMapping("/channel/config/schema")
    public BaseResult<InspirationAdminChannelConfigSchemaVO> channelConfigSchema(
            @ModelAttribute @Valid InspirationAdminChannelConfigSchemaForm form,
            HttpSession session
    ) {
        requireAdmin(session);
        return BaseResultFactory.creatSuccessResult(channelConfigSchemaService.schema(
                form.getChannelId(), form.getSourceKind(), form.getCollectMode(), form.getEntryType()
        ));
    }

    /**
     * 查询运行总览。
     */
    @Operation(summary = "查询灵感资讯选题运行总览")
    @GetMapping("/overview")
    public BaseResult<InspirationAdminOverviewVO> overview(
            @ModelAttribute @Valid InspirationAdminOverviewForm form,
        HttpSession session
    ) {
        requireAdmin(session);
        return BaseResultFactory.creatSuccessResult(queryService.overview(form.getRange(), form.getScope()));
    }

    /**
     * 分页查询待处理问题。
     */
    @Operation(summary = "分页查询灵感资讯选题待处理问题")
    @GetMapping("/issue/list")
    public BaseResult<PageResponseVO<InspirationAdminIssueVO>> listIssues(
            @ModelAttribute @Valid InspirationAdminIssueListForm form,
            HttpSession session
    ) {
        requireAdmin(session);
        return BaseResultFactory.creatSuccessResult(queryService.listIssues(
                form.getIssueType(), form.getKeyword(), form.getLimit(), form.getOffset()
        ));
    }

    /**
     * 分页查询平台。
     */
    @Operation(summary = "分页查询灵感平台")
    @GetMapping("/platform/list")
    public BaseResult<PageResponseVO<InspirationAdminPlatformVO>> listPlatforms(
            @ModelAttribute @Valid InspirationAdminPlatformListForm form,
            HttpSession session
    ) {
        requireAdmin(session);
        return BaseResultFactory.creatSuccessResult(queryService.listPlatforms(
                InspirationNewsPlatformQuery.builder()
                        .platformKey(form.getPlatformKey())
                        .status(form.getStatus())
                        .region(form.getRegion())
                        .contentType(form.getPlatformType())
                        .collectMode(form.getCollectMode())
                        .capability(form.getCapability())
                        .sourceScope(form.getSourceScope())
                        .catalogVisibility(form.getCatalogVisibility())
                        .issueStatus(form.getIssueStatus())
                        .logoStatus(form.getLogoStatus())
                        .collectionStatus(form.getCollectionStatus())
                        .keyword(form.getKeyword())
                        .limit(form.getLimit())
                        .offset(form.getOffset())
                        .build()
        ));
    }

    /**
     * 查询平台详情。
     */
    @Operation(summary = "查询灵感平台详情")
    @GetMapping("/platform/detail")
    public BaseResult<InspirationAdminPlatformVO> platformDetail(
            @ModelAttribute @Valid InspirationAdminPlatformDetailForm form,
            HttpSession session
    ) {
        requireAdmin(session);
        return BaseResultFactory.creatSuccessResult(queryService.getPlatform(form.getPlatformKey()));
    }

    /**
     * 查询平台运行摘要。
     */
    @Operation(summary = "查询灵感平台运行摘要")
    @GetMapping("/platform/run/summary")
    public BaseResult<InspirationAdminPlatformRunSummaryVO> platformRunSummary(
            @ModelAttribute @Valid InspirationAdminPlatformDetailForm form,
            HttpSession session
    ) {
        requireAdmin(session);
        return BaseResultFactory.creatSuccessResult(queryService.getPlatformRunSummary(form.getPlatformKey()));
    }

    /**
     * 查询平台用户统计摘要。
     */
    @Operation(summary = "查询灵感平台用户统计摘要")
    @GetMapping("/platform/user/summary")
    public BaseResult<InspirationAdminPlatformUserSummaryVO> platformUserSummary(
            @ModelAttribute @Valid InspirationAdminPlatformDetailForm form,
            HttpSession session
    ) {
        requireAdmin(session);
        return BaseResultFactory.creatSuccessResult(queryService.getPlatformUserSummary(form.getPlatformKey()));
    }

    /**
     * 新增平台主数据。
     */
    @Operation(summary = "新增灵感平台")
    @PostMapping("/platform/create")
    public BaseResult<InspirationAdminPlatformVO> createPlatform(
            @RequestBody @Valid InspirationAdminPlatformCreateForm form,
            HttpSession session
    ) {
        CurrentUserIdentity user = requireAdmin(session);
        return BaseResultFactory.creatSuccessResult(platformManagementService.create(form, user.userId()));
    }

    /**
     * 预览平台变更影响。
     */
    @Operation(summary = "预览灵感平台变更影响")
    @PostMapping("/platform/change/preview")
    public BaseResult<InspirationAdminChangePreviewVO> previewPlatformChange(
            @RequestBody @Valid InspirationAdminPlatformUpdateForm form,
            HttpSession session
    ) {
        requireAdmin(session);
        return BaseResultFactory.creatSuccessResult(platformManagementService.preview(form));
    }

    /**
     * 更新平台主数据。
     */
    @Operation(summary = "更新灵感平台")
    @PostMapping("/platform/update")
    public BaseResult<InspirationAdminPlatformVO> updatePlatform(
            @RequestBody @Valid InspirationAdminPlatformUpdateForm form,
            HttpSession session
    ) {
        CurrentUserIdentity user = requireAdmin(session);
        return BaseResultFactory.creatSuccessResult(platformManagementService.update(form, user.userId()));
    }

    /**
     * 分页查询渠道。
     */
    @Operation(summary = "分页查询灵感渠道")
    @GetMapping("/channel/list")
    public BaseResult<PageResponseVO<InspirationAdminChannelVO>> listChannels(
            @ModelAttribute @Valid InspirationAdminChannelListForm form,
            HttpSession session
    ) {
        requireAdmin(session);
        return BaseResultFactory.creatSuccessResult(queryService.listChannels(
                HotspotChannelAdminQuery.builder()
                        .platformKey(form.getPlatformKey())
                        .status(form.getStatus())
                        .region(form.getRegion())
                        .collectMode(form.getCollectMode())
                        .capability(form.getCapability())
                        .sourceScope(form.getSourceScope())
                        .entryType(form.getEntryType())
                        .inspirationType(form.getInspirationType())
                        .catalogVisibility(form.getCatalogVisibility())
                        .followable(form.getFollowable())
                        .configStatus(form.getConfigStatus())
                        .complianceStatus(form.getComplianceStatus())
                        .manualRequired(form.getManualRequired())
                        .issueStatus(form.getIssueStatus())
                        .keyword(form.getKeyword())
                        .limit(form.getLimit())
                        .offset(form.getOffset())
                        .build()
        ));
    }

    /**
     * 查询渠道详情。
     */
    @Operation(summary = "查询灵感渠道详情")
    @GetMapping("/channel/detail")
    public BaseResult<InspirationAdminChannelVO> channelDetail(
            @ModelAttribute @Valid InspirationAdminChannelDetailForm form,
            HttpSession session
    ) {
        requireAdmin(session);
        return BaseResultFactory.creatSuccessResult(queryService.getChannel(form.getChannelId()));
    }

    /**
     * 查询渠道订阅与 WebSub 摘要。
     */
    @Operation(summary = "查询渠道订阅与 WebSub 摘要")
    @GetMapping("/channel/subscription/summary")
    public BaseResult<InspirationAdminSubscriptionSummaryVO> channelSubscriptionSummary(
            @ModelAttribute @Valid InspirationAdminChannelDetailForm form,
            HttpSession session
    ) {
        requireAdmin(session);
        return BaseResultFactory.creatSuccessResult(queryService.getSubscriptionSummary(form.getChannelId()));
    }

    /**
     * 新增 System 候选渠道。
     */
    @Operation(summary = "新增灵感 System 候选渠道")
    @PostMapping("/channel/create")
    public BaseResult<InspirationAdminChannelVO> createChannel(
            @RequestBody @Valid InspirationAdminChannelCreateForm form,
            HttpSession session
    ) {
        CurrentUserIdentity user = requireAdmin(session);
        return BaseResultFactory.creatSuccessResult(channelManagementService.create(form, user.userId()));
    }

    /**
     * 预览渠道变更影响。
     */
    @Operation(summary = "预览灵感渠道变更影响")
    @PostMapping("/channel/change/preview")
    public BaseResult<InspirationAdminChangePreviewVO> previewChannelChange(
            @RequestBody @Valid InspirationAdminChannelUpdateForm form,
            HttpSession session
    ) {
        requireAdmin(session);
        return BaseResultFactory.creatSuccessResult(channelManagementService.preview(form));
    }

    /**
     * 更新渠道主数据。
     */
    @Operation(summary = "更新灵感渠道")
    @PostMapping("/channel/update")
    public BaseResult<InspirationAdminChannelVO> updateChannel(
            @RequestBody @Valid InspirationAdminChannelUpdateForm form,
            HttpSession session
    ) {
        CurrentUserIdentity user = requireAdmin(session);
        return BaseResultFactory.creatSuccessResult(channelManagementService.update(form, user.userId()));
    }

    /**
     * 受理单渠道立即采集、联网验证或恢复任务。
     */
    @Operation(summary = "受理灵感渠道后台异步任务")
    @PostMapping("/channel/collect/job")
    public BaseResult<InspirationAdminChannelCollectJobVO> submitChannelTask(
            @RequestBody @Valid InspirationAdminChannelCollectJobForm form,
            HttpSession session
    ) {
        CurrentUserIdentity user = requireAdmin(session);
        return BaseResultFactory.creatSuccessResult(channelTaskService.submit(form, user.userId()));
    }

    /**
     * 预览批量渠道治理影响。只读取服务端筛选结果并保存短期快照，不创建任务。
     */
    @Operation(summary = "预览灵感渠道批量治理影响")
    @PostMapping("/batch/preview")
    public BaseResult<InspirationAdminBatchPreviewVO> previewBatch(
            @RequestBody @Valid InspirationAdminBatchPreviewForm form,
            HttpSession session
    ) {
        CurrentUserIdentity user = requireAdmin(session);
        return BaseResultFactory.creatSuccessResult(batchGovernanceService.preview(form, user.userId()));
    }

    /**
     * 受理批量渠道治理异步任务。执行只引用服务端预览快照。
     */
    @Operation(summary = "受理灵感渠道批量治理任务")
    @PostMapping("/batch/job")
    public BaseResult<InspirationAdminBatchJobVO> submitBatch(
            @RequestBody @Valid InspirationAdminBatchJobForm form,
            HttpSession session
    ) {
        CurrentUserIdentity user = requireAdmin(session);
        return BaseResultFactory.creatSuccessResult(batchGovernanceService.submit(form, user.userId()));
    }

    /**
     * 分页查询批量治理结果 Artifact。
     */
    @Operation(summary = "分页查询灵感渠道批量治理结果")
    @GetMapping("/batch/result/list")
    public BaseResult<InspirationAdminBatchResultPageVO> listBatchResults(
            @ModelAttribute @Valid InspirationAdminBatchResultListForm form,
            HttpSession session
    ) {
        requireAdmin(session);
        return BaseResultFactory.creatSuccessResult(batchResultQueryService.list(form));
    }

    /**
     * 分页查询渠道内容事实。
     */
    @Operation(summary = "分页查询渠道内容事实")
    @GetMapping("/channel/item/list")
    public BaseResult<PageResponseVO<InspirationAdminChannelItemVO>> listChannelItems(
            @ModelAttribute @Valid InspirationAdminChannelItemListForm form,
            HttpSession session
    ) {
        requireAdmin(session);
        return BaseResultFactory.creatSuccessResult(queryService.listChannelItems(
                form.getChannelId(), form.getKeyword(), form.getPresenceStatus(), form.getLimit(), form.getOffset()
        ));
    }

    /**
     * 查询渠道内容详情。
     */
    @Operation(summary = "查询渠道内容详情")
    @GetMapping("/channel/item/detail")
    public BaseResult<InspirationAdminChannelItemVO> channelItemDetail(
            @ModelAttribute @Valid InspirationAdminChannelItemDetailForm form,
            HttpSession session
    ) {
        requireAdmin(session);
        return BaseResultFactory.creatSuccessResult(queryService.getChannelItem(form.getChannelId(), form.getItemId()));
    }

    /**
     * 分页查询采集记录。
     */
    @Operation(summary = "分页查询灵感渠道采集记录")
    @GetMapping("/run/list")
    public BaseResult<PageResponseVO<InspirationAdminRunVO>> listRuns(
            @ModelAttribute @Valid InspirationAdminRunListForm form,
            HttpSession session
    ) {
        requireAdmin(session);
        return BaseResultFactory.creatSuccessResult(queryService.listRuns(
                form.getPlatformKey(), form.getChannelId(), form.getStatus(), form.getTriggerType(),
                form.getStartedFrom(), form.getStartedTo(), form.getLimit(), form.getOffset()
        ));
    }

    /**
     * 查询采集记录详情。
     */
    @Operation(summary = "查询灵感渠道采集记录详情")
    @GetMapping("/run/detail")
    public BaseResult<InspirationAdminRunVO> runDetail(
            @ModelAttribute @Valid InspirationAdminRecordDetailForm form,
            HttpSession session
    ) {
        requireAdmin(session);
        return BaseResultFactory.creatSuccessResult(queryService.getRun(form.getRecordId()));
    }

    /**
     * 分页查询一次采集批次的观测条目。
     */
    @Operation(summary = "分页查询采集批次观测条目")
    @GetMapping("/run/item/list")
    public BaseResult<PageResponseVO<InspirationAdminObservationVO>> listRunItems(
            @ModelAttribute @Valid InspirationAdminRunItemListForm form,
            HttpSession session
    ) {
        requireAdmin(session);
        return BaseResultFactory.creatSuccessResult(queryService.listRunItems(
                form.getRecordId(), form.getKeyword(), form.getHitInRecord(), form.getLimit(), form.getOffset()
        ));
    }

    /**
     * 查询采集失败证据元数据。
     */
    @Operation(summary = "查询采集失败证据元数据")
    @GetMapping("/run/evidence/detail")
    public BaseResult<InspirationAdminRunEvidenceVO> runEvidenceDetail(
            @ModelAttribute @Valid InspirationAdminRecordDetailForm form,
            HttpSession session
    ) {
        requireAdmin(session);
        return BaseResultFactory.creatSuccessResult(queryService.getRunEvidence(form.getRecordId()));
    }

    /**
     * 查询归一化热点解释详情。
     */
    @Operation(summary = "查询归一化热点解释详情")
    @GetMapping("/hotspot/detail")
    public BaseResult<InspirationAdminHotspotVO> hotspotDetail(
            @ModelAttribute @Valid InspirationAdminHotspotDetailForm form,
            HttpSession session
    ) {
        requireAdmin(session);
        return BaseResultFactory.creatSuccessResult(queryService.getHotspot(form.getHotspotId()));
    }

    /**
     * 分页查询归一化热点来源。
     */
    @Operation(summary = "分页查询归一化热点来源")
    @GetMapping("/hotspot/source/list")
    public BaseResult<PageResponseVO<InspirationAdminHotspotSourceVO>> listHotspotSources(
            @ModelAttribute @Valid InspirationAdminHotspotSourceListForm form,
            HttpSession session
    ) {
        requireAdmin(session);
        return BaseResultFactory.creatSuccessResult(queryService.listHotspotSources(
                form.getHotspotId(), form.getLimit(), form.getOffset()
        ));
    }

    /**
     * 分页查询资讯选题后台审计记录。
     */
    @Operation(summary = "分页查询资讯选题后台审计记录")
    @GetMapping("/audit/list")
    public BaseResult<PageResponseVO<InspirationAdminAuditVO>> listAuditLogs(
            @ModelAttribute @Valid InspirationAdminAuditListForm form,
            HttpSession session
    ) {
        requireAdmin(session);
        return BaseResultFactory.creatSuccessResult(queryService.listAuditLogs(
                form.getResourceType(), form.getResourceId(), form.getAction(), form.getResult(),
                form.getCreatedFrom(), form.getCreatedTo(), form.getLimit(), form.getOffset()
        ));
    }

    /**
     * 查询外部运行依赖。
     */
    @Operation(summary = "查询灵感模块运行依赖")
    @GetMapping("/settings/dependency")
    public BaseResult<List<InspirationAdminDependencyVO>> dependencies(HttpSession session) {
        requireAdmin(session);
        return BaseResultFactory.creatSuccessResult(queryService.listDependencies());
    }

    /**
     * 查询数据保留策略。
     */
    @Operation(summary = "查询灵感模块数据保留策略")
    @GetMapping("/settings/retention")
    public BaseResult<List<InspirationAdminRetentionVO>> retention(HttpSession session) {
        requireAdmin(session);
        return BaseResultFactory.creatSuccessResult(queryService.retention());
    }

    /**
     * 查询批量治理当前版本化运行参数。
     */
    @Operation(summary = "查询灵感后台批量治理运行参数")
    @GetMapping("/settings/batch-policy")
    public BaseResult<InspirationAdminBatchPolicyVO> batchPolicy(HttpSession session) {
        requireAdmin(session);
        return BaseResultFactory.creatSuccessResult(queryService.batchPolicy());
    }

    /**
     * 查询策略档案列表。
     */
    @Operation(summary = "查询灵感模块策略档案")
    @GetMapping("/settings/profile/list")
    public BaseResult<List<InspirationAdminConfigProfileVO>> listProfiles(HttpSession session) {
        requireAdmin(session);
        return BaseResultFactory.creatSuccessResult(queryService.listProfiles());
    }

    /**
     * 查询策略档案详情。
     */
    @Operation(summary = "查询灵感模块策略档案详情")
    @GetMapping("/settings/profile/detail")
    public BaseResult<InspirationAdminConfigProfileVO> profileDetail(
            @ModelAttribute @Valid InspirationAdminProfileDetailForm form,
            HttpSession session
    ) {
        requireAdmin(session);
        return BaseResultFactory.creatSuccessResult(queryService.getProfile(form.getProfileId()));
    }

    /**
     * 查询平台和渠道目录状态。
     */
    @Operation(summary = "查询灵感平台和渠道目录状态")
    @GetMapping("/catalog/status")
    public BaseResult<InspirationAdminCatalogStatusVO> catalogStatus(HttpSession session) {
        requireAdmin(session);
        return BaseResultFactory.creatSuccessResult(queryService.catalogStatus());
    }

    private CurrentUserIdentity requireAdmin(HttpSession session) {
        CurrentUserIdentity user = userService.currentUserIdentity(session);
        adminAccessService.requireAdmin(user, Code.INSP_ADMIN_FORBIDDEN);
        return user;
    }
}
