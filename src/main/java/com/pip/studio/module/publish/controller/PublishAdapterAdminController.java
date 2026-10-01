package com.pip.studio.module.publish.controller;

import com.pip.studio.common.result.BaseResult;
import com.pip.studio.common.result.BaseResultFactory;
import com.pip.studio.module.publish.model.vo.PublishAdapterCatalogVO;
import com.pip.studio.module.publish.model.vo.PublishAdapterPlatformVO;
import com.pip.studio.module.publish.model.vo.PublishRuleImpactVO;
import com.pip.studio.module.publish.model.vo.PublishDeliveryEvidenceVO;
import com.pip.studio.module.publish.model.vo.PublishControlledAttemptOutcomeVO;
import com.pip.studio.module.publish.service.PublishAdapterAdminQueryService;
import com.pip.studio.module.publish.service.PublishDeliveryEvidenceQueryService;
import com.pip.studio.module.publish.service.PublishRuleImpactQueryService;
import com.pip.studio.module.user.service.UserService;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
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
