package com.pip.studio.module.publish.controller;

import com.pip.studio.common.result.BaseResult;
import com.pip.studio.common.result.BaseResultFactory;
import com.pip.studio.module.publish.model.vo.PublishAdapterCatalogVO;
import com.pip.studio.module.publish.model.vo.PublishAdapterPlatformVO;
import com.pip.studio.module.publish.model.vo.PublishRuleImpactVO;
import com.pip.studio.module.publish.model.vo.PublishDeliveryEvidenceVO;
import com.pip.studio.module.publish.model.vo.PublishControlledAttemptOutcomeVO;
import com.pip.studio.module.publish.model.vo.PublishAttemptMonitorVO;
import com.pip.studio.module.publish.model.vo.PublishAdapterRuntimeStatusVO;
import com.pip.studio.module.publish.model.vo.PlatformApplicationHealthVO;
import com.pip.studio.module.publish.model.vo.PlatformDisableImpactVO;
import com.pip.studio.module.publish.model.form.PublishAttemptMonitorQueryForm;
import com.pip.studio.module.publish.service.PublishAdapterAdminQueryService;
import com.pip.studio.module.publish.service.PublishAttemptMonitorQueryService;
import com.pip.studio.module.publish.service.PublishAdapterRuntimeStatusService;
import com.pip.studio.module.publish.service.PlatformApplicationHealthService;
import com.pip.studio.module.publish.service.PlatformDisableImpactQueryService;
import com.pip.studio.module.publish.service.PublishDeliveryEvidenceQueryService;
import com.pip.studio.module.publish.service.PublishRuleImpactQueryService;
import com.pip.studio.module.user.service.UserService;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 已部署代码声明只读 HTTP 入口，不提供安装、测试、激活或平台调用。 */
@RestController
@RequestMapping("/publish/admin")
@RequiredArgsConstructor
public class PublishAdapterAdminController {
    private final UserService users;
    private final PublishAdapterAdminQueryService adapters;
    private final PublishRuleImpactQueryService ruleImpact;
    private final PublishDeliveryEvidenceQueryService deliveryEvidence;
    private final PublishAttemptMonitorQueryService attemptMonitor;
    private final PublishAdapterRuntimeStatusService runtimeStatus;
    private final PlatformApplicationHealthService applicationHealth;
    private final PlatformDisableImpactQueryService disableImpact;

    @GetMapping("/adapter/catalog")
    @Operation(summary = "按稳定键游标读取当前实例连接器代码摘要")
    public BaseResult<PublishAdapterCatalogVO> catalog(HttpSession session,
            @RequestParam(required = false) String afterKey, @RequestParam(defaultValue = "20") int limit) {
        return BaseResultFactory.creatSuccessResult(PublishAdapterCatalogVO.from(
                adapters.catalog(users.currentUserIdentity(session), afterKey, limit)));
    }

    @GetMapping("/adapter/platform")
    @Operation(summary = "读取指定连接器对单个真实平台的代码声明，不证明线上可发送")
    public BaseResult<PublishAdapterPlatformVO> platform(HttpSession session,
            @RequestParam String adapterKey, @RequestParam String platformKey) {
        return BaseResultFactory.creatSuccessResult(PublishAdapterPlatformVO.from(
                adapters.platform(users.currentUserIdentity(session), adapterKey, platformKey)));
    }

    @GetMapping("/monitor/attempts")
    @Operation(summary = "按空间分页读取脱敏发布运行摘要，不返回请求/响应原文")
    public BaseResult<com.pip.studio.common.result.PageResponseVO<PublishAttemptMonitorVO>> attempts(
            HttpSession session, PublishAttemptMonitorQueryForm form) {
        var result = attemptMonitor.page(users.currentUserIdentity(session), form);
        return BaseResultFactory.creatSuccessResult(new com.pip.studio.common.result.PageResponseVO<>(
                result.getRecords().stream().map(PublishAttemptMonitorVO::from).toList(),
                result.getTotalCount()));
    }

    @GetMapping("/adapter/runtime")
    @Operation(summary = "读取适配器实例运行状态，无近期心跳返回 unknown")
    public BaseResult<java.util.List<PublishAdapterRuntimeStatusVO>> runtime(HttpSession session) {
        return BaseResultFactory.creatSuccessResult(runtimeStatus.list(users.currentUserIdentity(session))
                .stream().map(PublishAdapterRuntimeStatusVO::from).toList());
    }

    @GetMapping("/platform/application-health")
    @Operation(summary = "读取平台接入应用分层诊断，不主动探测第三方平台")
    public BaseResult<com.pip.studio.common.result.PageResponseVO<PlatformApplicationHealthVO>> applicationHealth(
            HttpSession session, @RequestParam(required = false) String platformKey,
            @RequestParam(required = false) String query,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize) {
        var result = applicationHealth.page(users.currentUserIdentity(session), platformKey, query, page, pageSize);
        return BaseResultFactory.creatSuccessResult(new com.pip.studio.common.result.PageResponseVO<>(
                result.getRecords().stream().map(PlatformApplicationHealthVO::from).toList(),
                result.getTotalCount()));
    }

    @PostMapping("/platform/application-health/probe")
    @Operation(summary = "手动探测指定平台接入应用；不修改账号授权或发布状态")
    public BaseResult<PlatformApplicationHealthVO> probeApplicationHealth(
            HttpSession session, @RequestParam Long applicationId) {
        return BaseResultFactory.creatSuccessResult(PlatformApplicationHealthVO.from(
                applicationHealth.probe(users.currentUserIdentity(session), applicationId)));
    }

    @GetMapping("/platform/disable-impact")
    @Operation(summary = "读取平台停用影响聚合，不返回租户明细")
    public BaseResult<PlatformDisableImpactVO> disableImpact(HttpSession session,
            @RequestParam String platformKey) {
        users.currentUserIdentity(session);
        return BaseResultFactory.creatSuccessResult(
                PlatformDisableImpactVO.from(disableImpact.query(platformKey)));
    }

    @GetMapping("/rule/impact")
    @Operation(summary = "读取场景当前发布目标聚合；不证明候选规则可生效")
    public BaseResult<PublishRuleImpactVO> impact(HttpSession session,
            @RequestParam String sceneKey, @RequestParam Long ruleBundleId,
            @RequestParam Long expectedSceneVersion, @RequestParam Long expectedRuleVersion,
            @RequestParam String expectedRuleHash) {
        return BaseResultFactory.creatSuccessResult(PublishRuleImpactVO.from(ruleImpact.impact(
                users.currentUserIdentity(session), sceneKey, ruleBundleId,
                expectedSceneVersion, expectedRuleVersion, expectedRuleHash)));
    }

    @GetMapping("/rule/deliveryEvidence")
    @Operation(summary = "核对本 Workspace 已有草稿回执及最终确认，不登记联调通过或改变规则状态")
    public BaseResult<PublishDeliveryEvidenceVO> deliveryEvidence(HttpSession session,
            @RequestParam Long workspaceId, @RequestParam Long attemptId,
            @RequestParam Long ruleBundleId, @RequestParam String expectedRuleHash) {
        return BaseResultFactory.creatSuccessResult(PublishDeliveryEvidenceVO.from(deliveryEvidence.inspect(
                users.currentUserIdentity(session), workspaceId, attemptId, ruleBundleId, expectedRuleHash)));
    }

    @GetMapping("/rule/controlledAttemptOutcome")
    @Operation(summary = "核对受控失败或未知 Attempt 的内部事实，不登记平台结果或联调通过")
    public BaseResult<PublishControlledAttemptOutcomeVO> controlledAttemptOutcome(HttpSession session,
            @RequestParam Long workspaceId, @RequestParam Long attemptId,
            @RequestParam Long ruleBundleId, @RequestParam String expectedRuleHash) {
        return BaseResultFactory.creatSuccessResult(PublishControlledAttemptOutcomeVO.from(
                deliveryEvidence.inspectNonSuccess(users.currentUserIdentity(session),
                        workspaceId, attemptId, ruleBundleId, expectedRuleHash)));
    }
}
