package com.pip.studio.module.account.controller;

import com.pip.studio.common.result.BaseResult;
import com.pip.studio.common.result.BaseResultFactory;
import com.pip.studio.common.result.PageResponseVO;
import com.pip.studio.module.account.model.form.PlatformEvidenceSaveForm;
import com.pip.studio.module.account.model.form.PlatformRuleSaveForm;
import com.pip.studio.module.account.model.form.PlatformRuleOfflineCheckForm;
import com.pip.studio.module.account.model.form.PlatformRuleOfflineRunForm;
import com.pip.studio.module.account.model.form.PlatformDeliveryObservationForm;
import com.pip.studio.module.account.model.form.PlatformControlledDraftReceiptForm;
import com.pip.studio.module.account.model.form.PlatformControlledSubmissionReceiptForm;
import com.pip.studio.module.account.model.form.PlatformControlledAttemptOutcomeForm;
import com.pip.studio.module.account.model.form.PlatformRuleTestGrantIssueForm;
import com.pip.studio.module.account.model.form.PlatformRuleTestGrantRevokeForm;
import com.pip.studio.module.account.model.form.PlatformRuleReviewForm;
import com.pip.studio.module.account.model.form.PlatformRuleReviewSubmissionForm;
import com.pip.studio.module.account.model.form.PlatformRuleVerificationForm;
import com.pip.studio.module.account.model.form.PlatformRuleCanaryApproveForm;
import com.pip.studio.module.account.model.form.PlatformRuleCanaryRevokeForm;
import com.pip.studio.module.account.model.form.PlatformRuleActivateForm;
import com.pip.studio.module.account.model.form.PlatformRuleRollbackForm;
import com.pip.studio.module.account.model.form.PlatformProductionApproveForm;
import com.pip.studio.module.account.model.form.PlatformProductionControlForm;
import com.pip.studio.module.account.model.form.PlatformProductionSceneOpenForm;
import com.pip.studio.module.account.model.form.PlatformTestCatalogControlForm;
import com.pip.studio.module.account.model.form.PlatformTestSceneOpenForm;
import com.pip.studio.module.account.model.form.PlatformIntegrationSubmissionForm;
import com.pip.studio.module.account.model.form.PlatformIntegrationAssessmentForm;
import com.pip.studio.module.account.model.form.PlatformRuleStructureForm;
import com.pip.studio.module.account.model.form.PlatformSceneSaveForm;
import com.pip.studio.module.account.model.form.PlatformSceneEmergencyDisableForm;
import com.pip.studio.module.account.model.form.SocialPlatformSaveForm;
import com.pip.studio.module.account.model.form.PlatformCapabilityControlForm;
import com.pip.studio.module.account.model.form.PlatformApplicationSaveForm;
import com.pip.studio.module.account.model.form.PlatformDictionarySaveForm;
import com.pip.studio.module.account.model.form.PlatformMediaPolicySaveForm;
import com.pip.studio.module.account.model.form.PlatformStyleTemplateSaveForm;
import com.pip.studio.module.account.model.form.PlatformDictionaryRefreshForm;
import com.pip.studio.module.account.model.vo.PlatformEvidenceVO;
import com.pip.studio.module.account.model.vo.SocialPlatformAlertVO;
import com.pip.studio.module.account.model.vo.PlatformRuleStructureVO;
import com.pip.studio.module.account.model.vo.PlatformRuleVO;
import com.pip.studio.module.account.model.vo.PlatformRuleOfflineCheckVO;
import com.pip.studio.module.account.model.vo.PlatformRuleOfflineRunVO;
import com.pip.studio.module.account.model.vo.PlatformDeliveryObservationVO;
import com.pip.studio.module.account.model.vo.PlatformControlledDraftReceiptVO;
import com.pip.studio.module.account.model.vo.PlatformControlledSubmissionReceiptVO;
import com.pip.studio.module.account.model.vo.PlatformControlledAttemptOutcomeRecordVO;
import com.pip.studio.module.account.model.vo.PlatformRuleTestGrantVO;
import com.pip.studio.module.account.model.vo.PlatformRuleReviewVO;
import com.pip.studio.module.account.model.vo.PlatformRuleGateSnapshotVO;
import com.pip.studio.module.account.model.vo.PlatformRuleTransitionVO;
import com.pip.studio.module.account.model.vo.PlatformRuleReviewDossierVO;
import com.pip.studio.module.account.model.vo.PlatformRuleVerificationVO;
import com.pip.studio.module.account.model.vo.PlatformRuleCanaryVO;
import com.pip.studio.module.account.model.vo.PlatformRuleGovernanceResultVO;
import com.pip.studio.module.account.model.vo.PlatformProductionApprovalVO;
import com.pip.studio.module.account.model.vo.PlatformIntegrationSubmissionVO;
import com.pip.studio.module.account.model.vo.PlatformIntegrationAssessmentVO;
import com.pip.studio.module.account.model.vo.PlatformEvidenceArtifactVO;
import com.pip.studio.module.account.model.vo.PlatformSceneVO;
import com.pip.studio.module.account.model.vo.PlatformApplicationVO;
import com.pip.studio.module.account.model.vo.PlatformDictionarySnapshotVO;
import com.pip.studio.module.account.model.vo.PlatformMediaPolicyVO;
import com.pip.studio.module.account.model.vo.PlatformStyleTemplateVO;
import com.pip.studio.module.account.model.vo.PlatformDictionaryRefreshRunVO;
import com.pip.studio.module.account.model.vo.PlatformChangeLogVO;
import com.pip.studio.module.account.model.vo.SocialPlatformVO;
import com.pip.studio.module.account.model.dto.SocialPlatformCatalogRowDTO;
import com.pip.studio.module.account.service.PlatformEvidenceService;
import com.pip.studio.module.account.service.PlatformRuleService;
import com.pip.studio.module.account.service.PlatformRuleValidationService;
import com.pip.studio.module.account.service.PlatformRuleOfflineCheckService;
import com.pip.studio.module.account.service.PlatformRuleOfflineRunService;
import com.pip.studio.module.account.service.PlatformDeliveryObservationService;
import com.pip.studio.module.account.service.PlatformControlledDraftReceiptService;
import com.pip.studio.module.account.service.PlatformControlledAttemptOutcomeService;
import com.pip.studio.module.account.service.PlatformRuleTestGrantService;
import com.pip.studio.module.account.service.PlatformRuleReviewService;
import com.pip.studio.module.account.service.PlatformRuleReviewSubmissionService;
import com.pip.studio.module.account.service.PlatformRuleVerificationService;
import com.pip.studio.module.account.service.PlatformRuleCanaryService;
import com.pip.studio.module.account.service.PlatformRuleActivationService;
import com.pip.studio.module.account.service.PlatformProductionApprovalService;
import com.pip.studio.module.account.service.PlatformProductionControlService;
import com.pip.studio.module.account.service.PlatformTestControlService;
import com.pip.studio.module.account.service.PlatformIntegrationSubmissionService;
import com.pip.studio.module.account.service.PlatformIntegrationAssessmentService;
import com.pip.studio.module.account.service.PlatformEvidenceArtifactService;
import com.pip.studio.module.account.service.SocialPlatformCatalogService;
import com.pip.studio.module.account.service.PlatformApplicationService;
import com.pip.studio.module.account.service.PlatformDictionaryAdminService;
import com.pip.studio.module.account.service.PlatformMediaPolicyAdminService;
import com.pip.studio.module.account.service.PlatformStyleTemplateAdminService;
import com.pip.studio.module.account.service.PlatformDictionaryRefreshService;
import com.pip.studio.module.account.service.PlatformChangeLogQueryService;
import com.pip.studio.module.account.service.SocialPlatformAlertQueryService;
import com.pip.studio.module.admin.service.AdminPermissionService;
import com.pip.studio.module.user.model.dto.CurrentUserIdentity;
import com.pip.studio.module.user.service.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import static com.pip.studio.common.enums.AdminPermissionEnum.SOCIAL_PLATFORM_READ;

/** 发布平台配置与受限联调材料入口；提交审核不等于验证批准、激活或发送。 */
@RestController
@RequestMapping("/account/admin/socialPlatform")
@Tag(name = "社交媒体平台基础管理")
@RequiredArgsConstructor
public class SocialPlatformAdminController {
    private final UserService userService;
    private final AdminPermissionService adminPermissions;
    private final SocialPlatformCatalogService catalogService;
    private final com.pip.studio.module.account.service.AccountConnectionStrategyQueryService connectionStrategies;
    private final PlatformRuleService ruleService;
    private final PlatformRuleValidationService validationService;
    private final PlatformRuleOfflineCheckService offlineCheckService;
    private final PlatformRuleOfflineRunService offlineRunService;
    private final PlatformDeliveryObservationService deliveryObservations;
    private final PlatformControlledDraftReceiptService controlledDraftReceipts;
    private final PlatformControlledAttemptOutcomeService controlledAttemptOutcomes;
    private final PlatformRuleTestGrantService testGrants;
    private final PlatformRuleReviewService reviews;
    private final PlatformRuleReviewSubmissionService reviewSubmissions;
    private final PlatformRuleVerificationService ruleVerifications;
    private final PlatformRuleCanaryService ruleCanaries;
    private final PlatformRuleActivationService ruleActivation;
    private final PlatformProductionApprovalService productionApprovals;
    private final PlatformProductionControlService productionControls;
    private final PlatformTestControlService testControls;
    private final PlatformIntegrationSubmissionService integrationSubmissions;
    private final PlatformIntegrationAssessmentService integrationAssessments;
    private final PlatformEvidenceArtifactService evidenceArtifacts;
    private final PlatformEvidenceService evidenceService;
    private final PlatformApplicationService applications;
    private final PlatformDictionaryAdminService dictionaries;
    private final PlatformMediaPolicyAdminService mediaPolicies;
    private final PlatformStyleTemplateAdminService styleTemplates;
    private final PlatformDictionaryRefreshService dictionaryRefreshes;
    private final PlatformChangeLogQueryService changeLogs;
    private final SocialPlatformAlertQueryService alertQueries;

    @Operation(summary = "分页查询发布平台目录，不返回可执行能力结论")
    @GetMapping("/page")
    public BaseResult<PageResponseVO<SocialPlatformVO>> page(
            HttpSession session,
            @RequestParam(required = false) String query,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String catalogStage,
            @RequestParam(required = false) String contentType,
            @RequestParam(required = false) String deliveryMode,
            @RequestParam(required = false) String verificationStatus,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize) {
        var actor = admin(session);
        var result = catalogService.catalogPage(actor, query, status, catalogStage, contentType, deliveryMode,
                verificationStatus, page, pageSize);
        return BaseResultFactory.creatSuccessResult(new PageResponseVO<>(
                result.getRecords().stream().map(SocialPlatformVO::from).toList(), result.getTotalCount()));
    }

    @Operation(summary = "分页查询平台接入应用，不返回密钥正文")
    @GetMapping("/applicationPage")
    public BaseResult<PageResponseVO<PlatformApplicationVO>> applicationPage(
            HttpSession session, @RequestParam(required = false) String platformKey,
            @RequestParam(required = false) String query,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize) {
        var result = applications.page(userService.currentUserIdentity(session), platformKey, query, page, pageSize);
        return BaseResultFactory.creatSuccessResult(new PageResponseVO<>(
                result.getRecords().stream().map(PlatformApplicationVO::from).toList(), result.getTotalCount()));
    }

    @Operation(summary = "保存平台接入应用，只保存受控凭据引用和协议策略")
    @PostMapping("/saveApplication")
    public BaseResult<PlatformApplicationVO> saveApplication(
            HttpSession session, @RequestBody @Valid PlatformApplicationSaveForm form) {
        return BaseResultFactory.creatSuccessResult(PlatformApplicationVO.from(
                applications.save(userService.currentUserIdentity(session), form)));
    }

    @Operation(summary = "分页查询平台动态字典快照")
    @GetMapping("/dictionaryPage")
    public BaseResult<PageResponseVO<PlatformDictionarySnapshotVO>> dictionaryPage(
            HttpSession session, @RequestParam String platformKey,
            @RequestParam(required = false) String sceneKey,
            @RequestParam(required = false) String dictionaryKey,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize) {
        var result = dictionaries.page(userService.currentUserIdentity(session), platformKey, sceneKey,
                dictionaryKey, page, pageSize);
        return BaseResultFactory.creatSuccessResult(new PageResponseVO<>(
                result.getRecords().stream().map(PlatformDictionarySnapshotVO::from).toList(),
                result.getTotalCount()));
    }

    @Operation(summary = "追加平台动态字典快照")
    @PostMapping("/saveDictionary")
    public BaseResult<PlatformDictionarySnapshotVO> saveDictionary(
            HttpSession session, @RequestBody @Valid PlatformDictionarySaveForm form) {
        return BaseResultFactory.creatSuccessResult(PlatformDictionarySnapshotVO.from(
                dictionaries.save(userService.currentUserIdentity(session), form)));
    }

    @Operation(summary = "通过已部署的平台字典刷新器追加动态字典快照")
    @PostMapping("/refreshDictionary")
    public BaseResult<PlatformDictionaryRefreshRunVO> refreshDictionary(
            HttpSession session, @RequestBody @Valid PlatformDictionaryRefreshForm form) {
        return BaseResultFactory.creatSuccessResult(PlatformDictionaryRefreshRunVO.from(
                dictionaryRefreshes.refresh(userService.currentUserIdentity(session), form)));
    }

    @Operation(summary = "按原请求键恢复动态字典刷新结果，不重复调用平台")
    @GetMapping("/dictionaryRefreshRunByRequest")
    public BaseResult<PlatformDictionaryRefreshRunVO> dictionaryRefreshRunByRequest(
            HttpSession session, @RequestParam String requestId) {
        return BaseResultFactory.creatSuccessResult(PlatformDictionaryRefreshRunVO.from(
                dictionaryRefreshes.byRequest(userService.currentUserIdentity(session), requestId)));
    }

    @Operation(summary = "分页查看动态字典刷新记录")
    @GetMapping("/dictionaryRefreshRunPage")
    public BaseResult<PageResponseVO<PlatformDictionaryRefreshRunVO>> dictionaryRefreshRunPage(
            HttpSession session, @RequestParam String platformKey,
            @RequestParam(required = false) String sceneKey,
            @RequestParam(required = false) String dictionaryKey,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize) {
        var result = dictionaryRefreshes.page(userService.currentUserIdentity(session), platformKey, sceneKey,
                dictionaryKey, page, pageSize);
        return BaseResultFactory.creatSuccessResult(new PageResponseVO<>(
                result.getRecords().stream().map(PlatformDictionaryRefreshRunVO::from).toList(),
                result.getTotalCount()));
    }

    @Operation(summary = "分页查询场景媒体策略")
    @GetMapping("/mediaPolicyPage")
    public BaseResult<PageResponseVO<PlatformMediaPolicyVO>> mediaPolicyPage(
            HttpSession session, @RequestParam String sceneKey,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize) {
        var result = mediaPolicies.page(userService.currentUserIdentity(session), sceneKey, page, pageSize);
        return BaseResultFactory.creatSuccessResult(new PageResponseVO<>(
                result.getRecords().stream().map(PlatformMediaPolicyVO::from).toList(),
                result.getTotalCount()));
    }

    @Operation(summary = "保存场景媒体策略")
    @PostMapping("/saveMediaPolicy")
    public BaseResult<PlatformMediaPolicyVO> saveMediaPolicy(
            HttpSession session, @RequestBody @Valid PlatformMediaPolicySaveForm form) {
        return BaseResultFactory.creatSuccessResult(PlatformMediaPolicyVO.from(
                mediaPolicies.save(userService.currentUserIdentity(session), form)));
    }

    @Operation(summary = "分页查询场景样式模板")
    @GetMapping("/styleTemplatePage")
    public BaseResult<PageResponseVO<PlatformStyleTemplateVO>> styleTemplatePage(
            HttpSession session, @RequestParam String sceneKey,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize) {
        var result = styleTemplates.page(userService.currentUserIdentity(session), sceneKey, page, pageSize);
        return BaseResultFactory.creatSuccessResult(new PageResponseVO<>(
                result.getRecords().stream().map(PlatformStyleTemplateVO::from).toList(),
                result.getTotalCount()));
    }

    @Operation(summary = "保存场景样式模板版本")
    @PostMapping("/saveStyleTemplate")
    public BaseResult<PlatformStyleTemplateVO> saveStyleTemplate(
            HttpSession session, @RequestBody @Valid PlatformStyleTemplateSaveForm form) {
        return BaseResultFactory.creatSuccessResult(PlatformStyleTemplateVO.from(
                styleTemplates.save(userService.currentUserIdentity(session), form)));
    }

    @Operation(summary = "读取发布平台元数据与独立开关")
    @GetMapping("/detail")
    public BaseResult<SocialPlatformVO> detail(HttpSession session, @RequestParam String platformKey) {
        admin(session);
        return BaseResultFactory.creatSuccessResult(SocialPlatformVO.from(catalogService.platform(platformKey)));
    }

    @Operation(summary = "读取平台脱敏告警明细，不返回租户账号或正文")
    @GetMapping("/alertSummary")
    public BaseResult<java.util.List<SocialPlatformAlertVO>> alertSummary(
            HttpSession session, @RequestParam String platformKey) {
        return BaseResultFactory.creatSuccessResult(alertQueries.query(
                userService.currentUserIdentity(session), platformKey).stream()
                .map(SocialPlatformAlertVO::from).toList());
    }

    @Operation(summary = "分页查询某平台已登记场景")
    @GetMapping("/scenePage")
    public BaseResult<PageResponseVO<PlatformSceneVO>> scenePage(
            HttpSession session, @RequestParam String platformKey,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize) {
        admin(session);
        var result = catalogService.scenes(platformKey, page, pageSize);
        return BaseResultFactory.creatSuccessResult(new PageResponseVO<>(
                result.getRecords().stream().map(PlatformSceneVO::from).toList(), result.getTotalCount()));
    }

    @Operation(summary = "读取场景身份和当前生效规则引用")
    @GetMapping("/sceneDetail")
    public BaseResult<PlatformSceneVO> sceneDetail(HttpSession session, @RequestParam String sceneKey) {
        admin(session);
        return BaseResultFactory.creatSuccessResult(PlatformSceneVO.from(catalogService.scene(sceneKey)));
    }

    @Operation(summary = "分页读取场景规则版本")
    @GetMapping("/versionPage")
    public BaseResult<PageResponseVO<PlatformRuleVO>> versionPage(
            HttpSession session, @RequestParam String sceneKey,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize) {
        var result = ruleService.page(admin(session), sceneKey, page, pageSize);
        return BaseResultFactory.creatSuccessResult(new PageResponseVO<>(
                result.getRecords().stream().map(PlatformRuleVO::from).toList(), result.getTotalCount()));
    }

    @Operation(summary = "分页查询平台版本与治理变更摘要")
    @GetMapping("/changeLogPage")
    public BaseResult<PageResponseVO<PlatformChangeLogVO>> changeLogPage(
            HttpSession session, @RequestParam String platformKey,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize) {
        var result = changeLogs.page(userService.currentUserIdentity(session), platformKey, page, pageSize);
        return BaseResultFactory.creatSuccessResult(new PageResponseVO<>(
                result.getRecords().stream().map(PlatformChangeLogVO::from).toList(),
                result.getTotalCount()));
    }

    @Operation(summary = "启停平台目录；启用不会打开发布权限")
    @PostMapping("/setEnabled")
    public BaseResult<SocialPlatformVO> setEnabled(HttpSession session,
            @RequestBody @Valid com.pip.studio.module.account.model.form.SocialPlatformEnabledForm form) {
        return BaseResultFactory.creatSuccessResult(SocialPlatformVO.from(
            catalogService.setEnabled(userService.currentUserIdentity(session), form)));
    }

    @Operation(summary = "保存平台名称，新建默认停用；不能改变既有开关")
    @PostMapping("/savePlatform")
    public BaseResult<SocialPlatformVO> savePlatform(HttpSession session, @RequestBody @Valid SocialPlatformSaveForm form) {
        return BaseResultFactory.creatSuccessResult(SocialPlatformVO.from(
                catalogService.savePlatform(userService.currentUserIdentity(session), form)));
    }

    @GetMapping("/connectionStrategies")
    public BaseResult<java.util.List<com.pip.studio.module.account.model.vo.AccountConnectionStrategyVO>> connectionStrategies(HttpSession session) {
        return BaseResultFactory.creatSuccessResult(connectionStrategies.list(userService.currentUserIdentity(session)));
    }

    @PostMapping("/saveContent")
    public BaseResult<SocialPlatformVO> saveContent(HttpSession session,
            @RequestBody @Valid com.pip.studio.module.account.model.form.SocialPlatformContentSaveForm form) {
        return BaseResultFactory.creatSuccessResult(SocialPlatformVO.from(catalogService.saveContent(userService.currentUserIdentity(session), form)));
    }

    @PostMapping("/saveConnectionConfig")
    public BaseResult<SocialPlatformVO> saveConnectionConfig(HttpSession session,
            @RequestBody @Valid com.pip.studio.module.account.model.form.SocialPlatformConnectionConfigSaveForm form) {
        return BaseResultFactory.creatSuccessResult(SocialPlatformVO.from(catalogService.saveConnectionConfig(userService.currentUserIdentity(session), form)));
    }

    @Operation(summary = "独立控制平台目录阶段及记录账号、准备、提交开关")
    @PostMapping("/controlCapabilities")
    public BaseResult<SocialPlatformVO> controlCapabilities(
            HttpSession session, @RequestBody @Valid PlatformCapabilityControlForm form) {
        return BaseResultFactory.creatSuccessResult(SocialPlatformVO.from(
                catalogService.controlCapabilities(userService.currentUserIdentity(session), form)));
    }

    @Operation(summary = "保存场景身份，新建场景默认停用")
    @PostMapping("/saveScene")
    public BaseResult<PlatformSceneVO> saveScene(HttpSession session, @RequestBody @Valid PlatformSceneSaveForm form) {
        return BaseResultFactory.creatSuccessResult(PlatformSceneVO.from(
                catalogService.saveScene(userService.currentUserIdentity(session), form)));
    }

    @Operation(summary = "按 CAS 单向紧急停用场景，不删除历史规则或回执")
    @PostMapping("/emergencyDisableScene")
    public BaseResult<PlatformSceneVO> emergencyDisableScene(
            HttpSession session, @RequestBody @Valid PlatformSceneEmergencyDisableForm form) {
        return BaseResultFactory.creatSuccessResult(PlatformSceneVO.from(
                catalogService.emergencyDisable(userService.currentUserIdentity(session), form)));
    }

    @Operation(summary = "创建或 CAS 修改规则草稿，不自动进入已验证或生效状态")
    @PostMapping("/saveDraft")
    public BaseResult<PlatformRuleVO> saveDraft(HttpSession session, @RequestBody @Valid PlatformRuleSaveForm form) {
        return BaseResultFactory.creatSuccessResult(PlatformRuleVO.from(
                ruleService.saveDraft(userService.currentUserIdentity(session), form)));
    }

    @Operation(summary = "校验规则结构，无数据库或第三方副作用")
    @PostMapping("/validateStructure")
    public BaseResult<PlatformRuleStructureVO> validateStructure(HttpSession session, @RequestBody @Valid PlatformRuleStructureForm form) {
        admin(session);
        var result = validationService.compile(form.spec());
        return BaseResultFactory.creatSuccessResult(new PlatformRuleStructureVO(result.spec().schemaVersion(), result.ruleHash()));
    }

    @Operation(summary = "对明确规则版本运行合成字段样例及本实例声明检查，不改变验证或生效状态")
    @PostMapping("/checkOffline")
    public BaseResult<PlatformRuleOfflineCheckVO> checkOffline(
            HttpSession session, @RequestBody @Valid PlatformRuleOfflineCheckForm form) {
        return BaseResultFactory.creatSuccessResult(PlatformRuleOfflineCheckVO.from(
                offlineCheckService.check(userService.currentUserIdentity(session), form)));
    }

    @Operation(summary = "重算并追加离线验证记录，不能使规则进入已验证或生效状态")
    @PostMapping("/recordOfflineRun")
    public BaseResult<PlatformRuleOfflineRunVO> recordOfflineRun(
            HttpSession session, @RequestBody @Valid PlatformRuleOfflineRunForm form) {
        return BaseResultFactory.creatSuccessResult(PlatformRuleOfflineRunVO.from(
                offlineRunService.record(userService.currentUserIdentity(session), form)));
    }

    @Operation(summary = "按当前管理员原请求键恢复离线验证记录，不重做检查")
    @GetMapping("/offlineRunByRequest")
    public BaseResult<PlatformRuleOfflineRunVO> offlineRunByRequest(
            HttpSession session, @RequestParam String requestId) {
        return BaseResultFactory.creatSuccessResult(PlatformRuleOfflineRunVO.from(
                offlineRunService.byRequest(userService.currentUserIdentity(session), requestId)));
    }

    @Operation(summary = "分页查看明确规则版本的脱敏离线验证历史")
    @GetMapping("/offlineRunPage")
    public BaseResult<PageResponseVO<PlatformRuleOfflineRunVO>> offlineRunPage(
            HttpSession session, @RequestParam String sceneKey, @RequestParam Long ruleBundleId,
            @RequestParam(defaultValue = "1") int page, @RequestParam(defaultValue = "20") int pageSize) {
        var result = offlineRunService.page(admin(session), sceneKey, ruleBundleId, page, pageSize);
        return BaseResultFactory.creatSuccessResult(new PageResponseVO<>(
                result.getRecords().stream().map(PlatformRuleOfflineRunVO::from).toList(), result.getTotalCount()));
    }

    @Operation(summary = "登记经 publish Owner 核对的已有草稿回执观察，不登记真实联调通过")
    @PostMapping("/recordDeliveryObservation")
    public BaseResult<PlatformDeliveryObservationVO> recordDeliveryObservation(
            HttpSession session, @RequestBody @Valid PlatformDeliveryObservationForm form) {
        return BaseResultFactory.creatSuccessResult(PlatformDeliveryObservationVO.from(
                deliveryObservations.recordObservation(userService.currentUserIdentity(session), form)));
    }

    @Operation(summary = "按原管理员请求键与 Workspace 读取脱敏投递观察")
    @GetMapping("/deliveryObservationByRequest")
    public BaseResult<PlatformDeliveryObservationVO> deliveryObservationByRequest(
            HttpSession session, @RequestParam Long workspaceId, @RequestParam String requestId) {
        return BaseResultFactory.creatSuccessResult(PlatformDeliveryObservationVO.from(
                deliveryObservations.byRequest(userService.currentUserIdentity(session), workspaceId, requestId)));
    }

    @Operation(summary = "按 Workspace、场景和规则版本分页读取投递观察")
    @GetMapping("/deliveryObservationPage")
    public BaseResult<PageResponseVO<PlatformDeliveryObservationVO>> deliveryObservationPage(
            HttpSession session, @RequestParam Long workspaceId, @RequestParam String sceneKey,
            @RequestParam Long ruleBundleId, @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize) {
        var result = deliveryObservations.page(userService.currentUserIdentity(session),
                workspaceId, sceneKey, ruleBundleId, page, pageSize);
        return BaseResultFactory.creatSuccessResult(new PageResponseVO<>(
                result.getRecords().stream().map(PlatformDeliveryObservationVO::from).toList(),
                result.getTotalCount()));
    }

    @Operation(summary = "登记已有受控草稿回执与资格的关联，不判定联调通过")
    @PostMapping("/recordControlledDraftReceipt")
    public BaseResult<PlatformControlledDraftReceiptVO> recordControlledDraftReceipt(
            HttpSession session, @RequestBody @Valid PlatformControlledDraftReceiptForm form) {
        return BaseResultFactory.creatSuccessResult(PlatformControlledDraftReceiptVO.from(
                controlledDraftReceipts.record(userService.currentUserIdentity(session), form)));
    }

    @Operation(summary = "按原请求键读取受控草稿回执登记")
    @GetMapping("/controlledDraftReceiptByRequest")
    public BaseResult<PlatformControlledDraftReceiptVO> controlledDraftReceiptByRequest(
            HttpSession session, @RequestParam Long workspaceId, @RequestParam String requestId) {
        return BaseResultFactory.creatSuccessResult(PlatformControlledDraftReceiptVO.from(
                controlledDraftReceipts.byRequest(userService.currentUserIdentity(session), workspaceId, requestId)));
    }

    @Operation(summary = "在指定空间、场景和规则下物理分页读取受控回执登记")
    @GetMapping("/controlledDraftReceiptPage")
    public BaseResult<PageResponseVO<PlatformControlledDraftReceiptVO>> controlledDraftReceiptPage(
            HttpSession session, @RequestParam Long workspaceId, @RequestParam String sceneKey,
            @RequestParam Long ruleBundleId, @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize) {
        var result = controlledDraftReceipts.page(userService.currentUserIdentity(session),
                workspaceId, sceneKey, ruleBundleId, page, pageSize);
        return BaseResultFactory.creatSuccessResult(new PageResponseVO<>(
                result.getRecords().stream().map(PlatformControlledDraftReceiptVO::from).toList(),
                result.getTotalCount()));
    }

    @Operation(summary = "登记已有投稿受理回执，不判断审核通过")
    @PostMapping("/recordControlledSubmissionReceipt")
    public BaseResult<PlatformControlledSubmissionReceiptVO> recordControlledSubmissionReceipt(
            HttpSession session, @RequestBody @Valid PlatformControlledSubmissionReceiptForm form) {
        return BaseResultFactory.creatSuccessResult(PlatformControlledSubmissionReceiptVO.from(
                controlledDraftReceipts.recordSubmission(userService.currentUserIdentity(session), form)));
    }

    @Operation(summary = "按原请求键读取受控投稿受理登记")
    @GetMapping("/controlledSubmissionReceiptByRequest")
    public BaseResult<PlatformControlledSubmissionReceiptVO> controlledSubmissionReceiptByRequest(
            HttpSession session, @RequestParam Long workspaceId, @RequestParam String requestId) {
        return BaseResultFactory.creatSuccessResult(PlatformControlledSubmissionReceiptVO.from(
                controlledDraftReceipts.submissionByRequest(
                        userService.currentUserIdentity(session), workspaceId, requestId)));
    }

    @Operation(summary = "物理分页读取受控投稿受理登记")
    @GetMapping("/controlledSubmissionReceiptPage")
    public BaseResult<PageResponseVO<PlatformControlledSubmissionReceiptVO>> controlledSubmissionReceiptPage(
            HttpSession session, @RequestParam Long workspaceId, @RequestParam String sceneKey,
            @RequestParam Long ruleBundleId, @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize) {
        var result = controlledDraftReceipts.submissionPage(userService.currentUserIdentity(session),
                workspaceId, sceneKey, ruleBundleId, page, pageSize);
        return BaseResultFactory.creatSuccessResult(new PageResponseVO<>(
                result.getRecords().stream().map(PlatformControlledSubmissionReceiptVO::from).toList(),
                result.getTotalCount()));
    }

    @Operation(summary = "登记已有的用户交接报告，仅证明材料交接")
    @PostMapping("/recordControlledHandoffReceipt")
    public BaseResult<PlatformControlledSubmissionReceiptVO> recordControlledHandoffReceipt(
            HttpSession session, @RequestBody @Valid PlatformControlledSubmissionReceiptForm form) {
        return BaseResultFactory.creatSuccessResult(PlatformControlledSubmissionReceiptVO.from(
                controlledDraftReceipts.recordHandoff(userService.currentUserIdentity(session), form)));
    }

    @Operation(summary = "按原请求键读取用户交接报告登记")
    @GetMapping("/controlledHandoffReceiptByRequest")
    public BaseResult<PlatformControlledSubmissionReceiptVO> controlledHandoffReceiptByRequest(
            HttpSession session, @RequestParam Long workspaceId, @RequestParam String requestId) {
        return BaseResultFactory.creatSuccessResult(PlatformControlledSubmissionReceiptVO.from(
                controlledDraftReceipts.handoffByRequest(
                        userService.currentUserIdentity(session), workspaceId, requestId)));
    }

    @Operation(summary = "物理分页读取用户交接报告登记")
    @GetMapping("/controlledHandoffReceiptPage")
    public BaseResult<PageResponseVO<PlatformControlledSubmissionReceiptVO>> controlledHandoffReceiptPage(
            HttpSession session, @RequestParam Long workspaceId, @RequestParam String sceneKey,
            @RequestParam Long ruleBundleId, @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize) {
        var result = controlledDraftReceipts.handoffPage(userService.currentUserIdentity(session),
                workspaceId, sceneKey, ruleBundleId, page, pageSize);
        return BaseResultFactory.creatSuccessResult(new PageResponseVO<>(
                result.getRecords().stream().map(PlatformControlledSubmissionReceiptVO::from).toList(),
                result.getTotalCount()));
    }

    @Operation(summary = "登记受控失败/未知 Attempt 的内部观察，不判断供应商结果或验证通过")
    @PostMapping("/recordControlledAttemptOutcome")
    public BaseResult<PlatformControlledAttemptOutcomeRecordVO> recordControlledAttemptOutcome(
            HttpSession session, @RequestBody @Valid PlatformControlledAttemptOutcomeForm form) {
        return BaseResultFactory.creatSuccessResult(PlatformControlledAttemptOutcomeRecordVO.from(
                controlledAttemptOutcomes.record(userService.currentUserIdentity(session), form)));
    }

    @Operation(summary = "按原管理员请求键只读恢复异常观察")
    @GetMapping("/controlledAttemptOutcomeByRequest")
    public BaseResult<PlatformControlledAttemptOutcomeRecordVO> controlledAttemptOutcomeByRequest(
            HttpSession session, @RequestParam Long workspaceId, @RequestParam String requestId) {
        return BaseResultFactory.creatSuccessResult(PlatformControlledAttemptOutcomeRecordVO.from(
                controlledAttemptOutcomes.byRequest(userService.currentUserIdentity(session), workspaceId, requestId)));
    }

    @Operation(summary = "在明确空间、场景与规则内物理分页读取受控异常观察")
    @GetMapping("/controlledAttemptOutcomePage")
    public BaseResult<PageResponseVO<PlatformControlledAttemptOutcomeRecordVO>> controlledAttemptOutcomePage(
            HttpSession session, @RequestParam Long workspaceId, @RequestParam String sceneKey,
            @RequestParam Long ruleBundleId, @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize) {
        var result = controlledAttemptOutcomes.page(userService.currentUserIdentity(session),
                workspaceId, sceneKey, ruleBundleId, page, pageSize);
        return BaseResultFactory.creatSuccessResult(new PageResponseVO<>(
                result.getRecords().stream().map(PlatformControlledAttemptOutcomeRecordVO::from).toList(),
                result.getTotalCount()));
    }

    @Operation(summary = "私有上传受控联调原件，仅支持有界 PNG、JPEG、PDF")
    @PostMapping(value = "/uploadEvidenceArtifact", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public BaseResult<PlatformEvidenceArtifactVO> uploadEvidenceArtifact(
            HttpSession session, @RequestParam Long workspaceId,
            @RequestParam String requestId, @RequestParam("file") MultipartFile file) {
        return BaseResultFactory.creatSuccessResult(PlatformEvidenceArtifactVO.from(
                evidenceArtifacts.upload(userService.currentUserIdentity(session), workspaceId, requestId, file)));
    }

    @Operation(summary = "上传人按原请求键恢复私有原件元数据，不返回原件")
    @GetMapping("/evidenceArtifactByRequest")
    public BaseResult<PlatformEvidenceArtifactVO> evidenceArtifactByRequest(
            HttpSession session, @RequestParam Long workspaceId, @RequestParam String requestId) {
        return BaseResultFactory.creatSuccessResult(PlatformEvidenceArtifactVO.from(
                evidenceArtifacts.byRequest(userService.currentUserIdentity(session), workspaceId, requestId)));
    }

    @Operation(summary = "经原上传人或独立评审人授权后读回原件，服务端验证 SHA-256")
    @GetMapping("/downloadEvidenceArtifact")
    public ResponseEntity<byte[]> downloadEvidenceArtifact(
            HttpSession session, @RequestParam Long workspaceId, @RequestParam Long artifactId) {
        byte[] bytes = evidenceArtifacts.readVerified(userService.currentUserIdentity(session),
                workspaceId, artifactId);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"integration-evidence.bin\"")
                .header("X-Content-Type-Options", "nosniff")
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .body(bytes);
    }

    @Operation(summary = "提交受控 Attempt 的外部材料索引与人工观察，等待独立核验")
    @PostMapping("/submitIntegrationEvidence")
    public BaseResult<PlatformIntegrationSubmissionVO> submitIntegrationEvidence(
            HttpSession session, @RequestBody @Valid PlatformIntegrationSubmissionForm form) {
        return BaseResultFactory.creatSuccessResult(PlatformIntegrationSubmissionVO.from(
                integrationSubmissions.submit(userService.currentUserIdentity(session), form)));
    }

    @Operation(summary = "由原提交者按请求键恢复联调材料索引")
    @GetMapping("/integrationSubmissionByRequest")
    public BaseResult<PlatformIntegrationSubmissionVO> integrationSubmissionByRequest(
            HttpSession session, @RequestParam Long workspaceId, @RequestParam String requestId) {
        return BaseResultFactory.creatSuccessResult(PlatformIntegrationSubmissionVO.from(
                integrationSubmissions.byRequest(userService.currentUserIdentity(session), workspaceId, requestId)));
    }

    @Operation(summary = "按测试空间、场景与规则分页读取待核验联调材料")
    @GetMapping("/integrationSubmissionPage")
    public BaseResult<PageResponseVO<PlatformIntegrationSubmissionVO>> integrationSubmissionPage(
            HttpSession session, @RequestParam Long workspaceId, @RequestParam String sceneKey,
            @RequestParam Long ruleBundleId, @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize) {
        var result = integrationSubmissions.page(userService.currentUserIdentity(session),
                workspaceId, sceneKey, ruleBundleId, page, pageSize);
        return BaseResultFactory.creatSuccessResult(new PageResponseVO<>(
                result.getRecords().stream().map(PlatformIntegrationSubmissionVO::from).toList(),
                result.getTotalCount()));
    }

    @Operation(summary = "独立评审人读回原件后追加具体材料范围的核对意见，不改变规则状态")
    @PostMapping("/assessIntegrationEvidence")
    public BaseResult<PlatformIntegrationAssessmentVO> assessIntegrationEvidence(
            HttpSession session, @RequestBody @Valid PlatformIntegrationAssessmentForm form) {
        return BaseResultFactory.creatSuccessResult(PlatformIntegrationAssessmentVO.from(
                integrationAssessments.assess(userService.currentUserIdentity(session), form)));
    }

    @Operation(summary = "按原评审人请求键恢复联调材料核对意见")
    @GetMapping("/integrationAssessmentByRequest")
    public BaseResult<PlatformIntegrationAssessmentVO> integrationAssessmentByRequest(
            HttpSession session, @RequestParam Long workspaceId, @RequestParam String requestId) {
        return BaseResultFactory.creatSuccessResult(PlatformIntegrationAssessmentVO.from(
                integrationAssessments.byRequest(userService.currentUserIdentity(session), workspaceId, requestId)));
    }

    @Operation(summary = "在明确空间、场景和规则下分页读取独立联调材料意见")
    @GetMapping("/integrationAssessmentPage")
    public BaseResult<PageResponseVO<PlatformIntegrationAssessmentVO>> integrationAssessmentPage(
            HttpSession session, @RequestParam Long workspaceId, @RequestParam String sceneKey,
            @RequestParam Long ruleBundleId, @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize) {
        var result = integrationAssessments.page(userService.currentUserIdentity(session),
                workspaceId, sceneKey, ruleBundleId, page, pageSize);
        return BaseResultFactory.creatSuccessResult(new PageResponseVO<>(
                result.getRecords().stream().map(PlatformIntegrationAssessmentVO::from).toList(),
                result.getTotalCount()));
    }

    @Operation(summary = "独立评审者为自身指定账号和草稿规则签发短期联调资格，不开放发稿")
    @PostMapping("/issueTestGrant")
    public BaseResult<PlatformRuleTestGrantVO> issueTestGrant(
            HttpSession session, @RequestBody @Valid PlatformRuleTestGrantIssueForm form) {
        return BaseResultFactory.creatSuccessResult(PlatformRuleTestGrantVO.from(
                testGrants.issue(userService.currentUserIdentity(session), form)));
    }

    @Operation(summary = "按原签发人请求键恢复脱敏联调资格")
    @GetMapping("/testGrantByRequest")
    public BaseResult<PlatformRuleTestGrantVO> testGrantByRequest(
            HttpSession session, @RequestParam Long workspaceId, @RequestParam String requestId) {
        return BaseResultFactory.creatSuccessResult(PlatformRuleTestGrantVO.from(
                testGrants.byRequest(userService.currentUserIdentity(session), workspaceId, requestId)));
    }

    @Operation(summary = "按空间、场景和规则物理分页读取联调资格，不读取凭据")
    @GetMapping("/testGrantPage")
    public BaseResult<PageResponseVO<PlatformRuleTestGrantVO>> testGrantPage(
            HttpSession session, @RequestParam Long workspaceId, @RequestParam String sceneKey,
            @RequestParam Long ruleBundleId, @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize) {
        var result = testGrants.page(userService.currentUserIdentity(session),
                workspaceId, sceneKey, ruleBundleId, page, pageSize);
        return BaseResultFactory.creatSuccessResult(new PageResponseVO<>(
                result.getRecords().stream().map(PlatformRuleTestGrantVO::from).toList(), result.getTotalCount()));
    }

    @Operation(summary = "按 CAS 撤销明确的联调资格，不影响已提交平台动作")
    @PostMapping("/revokeTestGrant")
    public BaseResult<PlatformRuleTestGrantVO> revokeTestGrant(
            HttpSession session, @RequestBody @Valid PlatformRuleTestGrantRevokeForm form) {
        return BaseResultFactory.creatSuccessResult(PlatformRuleTestGrantVO.from(
                testGrants.revoke(userService.currentUserIdentity(session), form)));
    }

    @Operation(summary = "追加独立评审建议，证据齐备的推荐也不改变规则状态")
    @PostMapping("/recordReview")
    public BaseResult<PlatformRuleReviewVO> recordReview(
            HttpSession session, @RequestBody @Valid PlatformRuleReviewForm form) {
        return BaseResultFactory.creatSuccessResult(PlatformRuleReviewVO.from(
                reviews.record(userService.currentUserIdentity(session), form)));
    }

    @Operation(summary = "由原评审人按请求键恢复评审材料")
    @GetMapping("/reviewByRequest")
    public BaseResult<PlatformRuleReviewVO> reviewByRequest(
            HttpSession session, @RequestParam Long workspaceId, @RequestParam String requestId) {
        return BaseResultFactory.creatSuccessResult(PlatformRuleReviewVO.from(
                reviews.byRequest(userService.currentUserIdentity(session), workspaceId, requestId)));
    }

    @Operation(summary = "按空间、场景和规则物理分页读取评审意见")
    @GetMapping("/reviewPage")
    public BaseResult<PageResponseVO<PlatformRuleReviewVO>> reviewPage(
            HttpSession session, @RequestParam Long workspaceId, @RequestParam String sceneKey,
            @RequestParam Long ruleBundleId, @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize) {
        var result = reviews.page(userService.currentUserIdentity(session),
                workspaceId, sceneKey, ruleBundleId, page, pageSize);
        return BaseResultFactory.creatSuccessResult(new PageResponseVO<>(
                result.getRecords().stream().map(PlatformRuleReviewVO::from).toList(), result.getTotalCount()));
    }

    @Operation(summary = "只读复核最近评审证据与本实例声明；不返回规则激活资格")
    @GetMapping("/ruleGateSnapshot")
    public BaseResult<PlatformRuleGateSnapshotVO> ruleGateSnapshot(
            HttpSession session, @RequestParam Long workspaceId, @RequestParam String sceneKey,
            @RequestParam Long ruleBundleId) {
        return BaseResultFactory.creatSuccessResult(PlatformRuleGateSnapshotVO.from(
                reviews.gateSnapshot(userService.currentUserIdentity(session), workspaceId, sceneKey, ruleBundleId)));
    }

    @Operation(summary = "冻结草稿并进入审核中；不授予验证、灰度或发送资格")
    @PostMapping("/submitRuleForReview")
    public BaseResult<PlatformRuleTransitionVO> submitRuleForReview(
            HttpSession session, @RequestBody @Valid PlatformRuleReviewSubmissionForm form) {
        return BaseResultFactory.creatSuccessResult(PlatformRuleTransitionVO.from(
                reviewSubmissions.submit(userService.currentUserIdentity(session), form)));
    }

    @Operation(summary = "原发起人只读恢复规则提交审核结果")
    @GetMapping("/ruleTransitionByRequest")
    public BaseResult<PlatformRuleTransitionVO> ruleTransitionByRequest(
            HttpSession session, @RequestParam Long workspaceId, @RequestParam String requestId) {
        return BaseResultFactory.creatSuccessResult(PlatformRuleTransitionVO.from(
                reviewSubmissions.byRequest(userService.currentUserIdentity(session), workspaceId, requestId)));
    }

    @Operation(summary = "只读追溯审核中转移之前的规则 CAS、评审和材料意见；不返回批准资格")
    @GetMapping("/ruleReviewDossier")
    public BaseResult<PlatformRuleReviewDossierVO> ruleReviewDossier(
            HttpSession session, @RequestParam Long workspaceId, @RequestParam String sceneKey,
            @RequestParam Long ruleBundleId) {
        return BaseResultFactory.creatSuccessResult(PlatformRuleReviewDossierVO.from(
                reviewSubmissions.dossier(userService.currentUserIdentity(session),
                        workspaceId, sceneKey, ruleBundleId)));
    }

    @Operation(summary = "独立核对原 CAS 材料并记录有限期验证；不更新场景指针或开放投递")
    @PostMapping("/verifyRule")
    public BaseResult<PlatformRuleVerificationVO> verifyRule(
            HttpSession session, @RequestBody @Valid PlatformRuleVerificationForm form) {
        return BaseResultFactory.creatSuccessResult(PlatformRuleVerificationVO.from(
                ruleVerifications.verify(userService.currentUserIdentity(session), form)));
    }

    @Operation(summary = "原签署人按请求键恢复规则验证记录，不刷新有效期")
    @GetMapping("/ruleVerificationByRequest")
    public BaseResult<PlatformRuleVerificationVO> ruleVerificationByRequest(
            HttpSession session, @RequestParam Long workspaceId, @RequestParam String requestId) {
        return BaseResultFactory.creatSuccessResult(PlatformRuleVerificationVO.from(
                ruleVerifications.byRequest(userService.currentUserIdentity(session), workspaceId, requestId)));
    }

    @Operation(summary = "独立批准人按验证 ID 查阅单账号签署范围，不授予发送资格")
    @GetMapping("/ruleVerificationById")
    public BaseResult<PlatformRuleVerificationVO> ruleVerificationById(
            HttpSession session, @RequestParam Long workspaceId, @RequestParam Long verificationId) {
        return BaseResultFactory.creatSuccessResult(PlatformRuleVerificationVO.from(
                ruleVerifications.byId(userService.currentUserIdentity(session), workspaceId, verificationId)));
    }

    @Operation(summary = "独立批准原验证账号的规则灰度，不向整个 Workspace 扩散")
    @PostMapping("/approveRuleCanary")
    public BaseResult<PlatformRuleCanaryVO> approveRuleCanary(
            HttpSession session, @RequestBody @Valid PlatformRuleCanaryApproveForm form) {
        return BaseResultFactory.creatSuccessResult(PlatformRuleCanaryVO.from(
                ruleCanaries.approve(userService.currentUserIdentity(session), form)));
    }

    @Operation(summary = "撤销场景当前灰度指针；历史回执保留")
    @PostMapping("/revokeRuleCanary")
    public BaseResult<PlatformRuleCanaryVO> revokeRuleCanary(
            HttpSession session, @RequestBody @Valid PlatformRuleCanaryRevokeForm form) {
        return BaseResultFactory.creatSuccessResult(PlatformRuleCanaryVO.from(
                ruleCanaries.revoke(userService.currentUserIdentity(session), form)));
    }

    @Operation(summary = "原批准人按请求键恢复灰度记录，不能续期")
    @GetMapping("/ruleCanaryByRequest")
    public BaseResult<PlatformRuleCanaryVO> ruleCanaryByRequest(
            HttpSession session, @RequestParam Long workspaceId, @RequestParam String requestId) {
        return BaseResultFactory.creatSuccessResult(PlatformRuleCanaryVO.from(
                ruleCanaries.byRequest(userService.currentUserIdentity(session), workspaceId, requestId)));
    }

    @Operation(summary = "读取当前场景明确灰度受众，过期记录仍可查看或撤销")
    @GetMapping("/currentRuleCanary")
    public BaseResult<PlatformRuleCanaryVO> currentRuleCanary(
            HttpSession session, @RequestParam String sceneKey) {
        var value = ruleCanaries.current(userService.currentUserIdentity(session), sceneKey);
        return BaseResultFactory.creatSuccessResult(value == null ? null : PlatformRuleCanaryVO.from(value));
    }

    @Operation(summary = "独立审阅账号覆盖及执行集群原件，批准正式平台扩大开放范围")
    @PostMapping("/approveProduction")
    public BaseResult<PlatformProductionApprovalVO> approveProduction(
            HttpSession session, @RequestBody @Valid PlatformProductionApproveForm form) {
        return BaseResultFactory.creatSuccessResult(PlatformProductionApprovalVO.from(
                productionApprovals.approve(userService.currentUserIdentity(session), form)));
    }

    @Operation(summary = "按明确 Workspace 读取正式上线批准记录")
    @GetMapping("/productionApproval")
    public BaseResult<PlatformProductionApprovalVO> productionApproval(HttpSession session,
            @RequestParam Long workspaceId, @RequestParam Long approvalId) {
        return BaseResultFactory.creatSuccessResult(PlatformProductionApprovalVO.from(
                productionApprovals.byId(userService.currentUserIdentity(session), workspaceId, approvalId)));
    }

    @Operation(summary = "原批准人只读恢复原正式上线批准请求")
    @GetMapping("/productionApprovalByRequest")
    public BaseResult<PlatformProductionApprovalVO> productionApprovalByRequest(HttpSession session,
            @RequestParam Long workspaceId, @RequestParam String requestId) {
        return BaseResultFactory.creatSuccessResult(PlatformProductionApprovalVO.from(
                productionApprovals.byRequest(userService.currentUserIdentity(session), workspaceId, requestId)));
    }

    @Operation(summary = "开放或关闭正式平台目录；开放必须引用已激活规则的正式批准")
    @PostMapping("/controlProductionPlatform")
    public BaseResult<SocialPlatformVO> controlProductionPlatform(
            HttpSession session, @RequestBody @Valid PlatformProductionControlForm form) {
        return BaseResultFactory.creatSuccessResult(SocialPlatformVO.from(
                productionControls.controlPlatform(userService.currentUserIdentity(session), form)));
    }

    @Operation(summary = "开放当前正式场景；复核规则激活事件和原批准")
    @PostMapping("/openProductionScene")
    public BaseResult<PlatformSceneVO> openProductionScene(
            HttpSession session, @RequestBody @Valid PlatformProductionSceneOpenForm form) {
        return BaseResultFactory.creatSuccessResult(PlatformSceneVO.from(
                productionControls.openScene(userService.currentUserIdentity(session), form)));
    }

    @Operation(summary = "将已验证或已完成灰度的规则正式生效；旧规则自动退役")
    @PostMapping("/activateRule")
    public BaseResult<PlatformRuleGovernanceResultVO> activateRule(
            HttpSession session, @RequestBody @Valid PlatformRuleActivateForm form) {
        return BaseResultFactory.creatSuccessResult(PlatformRuleGovernanceResultVO.from(
                ruleActivation.activate(userService.currentUserIdentity(session), form)));
    }

    @Operation(summary = "回滚到明确指定的历史兼容规则；不原地修改历史包")
    @PostMapping("/rollbackRule")
    public BaseResult<PlatformRuleGovernanceResultVO> rollbackRule(
            HttpSession session, @RequestBody @Valid PlatformRuleRollbackForm form) {
        return BaseResultFactory.creatSuccessResult(PlatformRuleGovernanceResultVO.from(
                ruleActivation.rollback(userService.currentUserIdentity(session), form)));
    }

    @Operation(summary = "仅测试环境开放或关闭 test_ 平台目录；真实平台不得使用")
    @PostMapping("/controlTestPlatform")
    public BaseResult<SocialPlatformVO> controlTestPlatform(
            HttpSession session, @RequestBody @Valid PlatformTestCatalogControlForm form) {
        return BaseResultFactory.creatSuccessResult(SocialPlatformVO.from(
                testControls.controlPlatform(userService.currentUserIdentity(session), form)));
    }

    @Operation(summary = "仅测试环境开放有当前生效规则的 test_ 场景")
    @PostMapping("/openTestScene")
    public BaseResult<PlatformSceneVO> openTestScene(
            HttpSession session, @RequestBody @Valid PlatformTestSceneOpenForm form) {
        return BaseResultFactory.creatSuccessResult(PlatformSceneVO.from(
                testControls.openScene(userService.currentUserIdentity(session), form)));
    }

    @Operation(summary = "原操作者按请求键恢复规则生效或回滚结果，不重复切换")
    @GetMapping("/ruleGovernanceByRequest")
    public BaseResult<PlatformRuleGovernanceResultVO> ruleGovernanceByRequest(
            HttpSession session, @RequestParam String requestId) {
        return BaseResultFactory.creatSuccessResult(PlatformRuleGovernanceResultVO.from(
                ruleActivation.byRequest(userService.currentUserIdentity(session), requestId)));
    }

    @Operation(summary = "追加资料证据，不允许人工登记真实联调成功")
    @PostMapping("/saveEvidence")
    public BaseResult<PlatformEvidenceVO> saveEvidence(HttpSession session, @RequestBody @Valid PlatformEvidenceSaveForm form) {
        return BaseResultFactory.creatSuccessResult(PlatformEvidenceVO.from(
                evidenceService.append(userService.currentUserIdentity(session), form)));
    }

    @Operation(summary = "分页查询场景资料证据")
    @GetMapping("/evidencePage")
    public BaseResult<PageResponseVO<PlatformEvidenceVO>> evidencePage(
            HttpSession session, @RequestParam String sceneKey,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize) {
        var result = evidenceService.page(admin(session), sceneKey, page, pageSize);
        return BaseResultFactory.creatSuccessResult(new PageResponseVO<>(
                result.getRecords().stream().map(PlatformEvidenceVO::from).toList(), result.getTotalCount()));
    }

    private CurrentUserIdentity admin(HttpSession session) {
        CurrentUserIdentity actor = userService.currentUserIdentity(session);
        adminPermissions.require(actor, SOCIAL_PLATFORM_READ);
        return actor;
    }
}
