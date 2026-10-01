package com.pip.studio.module.publish.controller;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.result.BaseResult;
import com.pip.studio.common.result.BaseResultFactory;
import com.pip.studio.module.publish.model.form.PublishPlanPrepareForm;
import com.pip.studio.module.publish.model.form.PublishPlanTargetExcludeForm;
import com.pip.studio.module.publish.model.form.PublishPackageVersionPrepareForm;
import com.pip.studio.module.publish.model.form.PublishPackageVersionReprepareForm;
import com.pip.studio.module.publish.model.form.PublishPlanConfirmForm;
import com.pip.studio.module.publish.model.form.PublishManualReconciliationPrepareForm;
import com.pip.studio.module.publish.model.form.PublishManualReconciliationExecuteForm;
import com.pip.studio.module.publish.model.form.PublishProviderQueryForm;
import com.pip.studio.module.publish.model.form.PublishHandoffAcknowledgeForm;
import com.pip.studio.module.publish.model.vo.PublishManualReconciliationConfirmationVO;
import com.pip.studio.module.publish.model.vo.PublishManualReconciliationResultVO;
import com.pip.studio.module.publish.model.vo.PublishManualReconciliationRecoveryVO;
import com.pip.studio.module.publish.model.vo.PublishPlanRecoveryVO;
import com.pip.studio.module.publish.model.vo.PublishPlanVO;
import com.pip.studio.module.publish.model.vo.PublishPackageVersionVO;
import com.pip.studio.module.publish.model.vo.PublishArticlePackagePreviewVO;
import com.pip.studio.module.publish.model.vo.PublishGalleryPackagePreviewVO;
import com.pip.studio.module.publish.model.vo.PublishPackageReviewVO;
import com.pip.studio.module.publish.model.vo.PublishPackageRecoveryVO;
import com.pip.studio.module.publish.model.vo.PublishPlanConfirmationVO;
import com.pip.studio.module.publish.model.vo.PublishUnknownAttemptVO;
import com.pip.studio.module.publish.model.vo.PublishPlanResultVO;
import com.pip.studio.module.publish.model.vo.PublishProviderQueryVO;
import com.pip.studio.module.publish.model.vo.PublishHandoffAcknowledgeVO;
import com.pip.studio.module.publish.model.vo.PublishHandoffArtifactVO;
import com.pip.studio.module.publish.service.PublishPackagePreparationService;
import com.pip.studio.module.publish.service.PublishPlanService;
import com.pip.studio.module.publish.service.PublishPlanConfirmationService;
import com.pip.studio.module.publish.service.PublishRecoveryService;
import com.pip.studio.module.publish.service.PublishPlanResultService;
import com.pip.studio.module.publish.service.PublishManualReconciliationService;
import com.pip.studio.module.publish.service.PublishProviderQueryService;
import com.pip.studio.module.publish.service.PublishHandoffService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceContextService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.http.MediaType;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import java.util.List;

/** 发布计划 HTTP 适配；无确认、占用写入或执行旁路。 */
@RestController
@RequestMapping("/publish/plan")
@RequiredArgsConstructor
@Tag(name = "PublishPlan", description = "冻结作品的发布计划与恢复")
public class PublishPlanController {
    /** 当前 Web 请求来源，不允许客户端自报操作者。 */
    private static final String REQUEST_SOURCE = "web";
    private final WorkspaceContextService contextService;
    private final PublishPlanService planService;
    private final PublishPackagePreparationService packagePreparationService;
    private final PublishPlanConfirmationService planConfirmationService;
    private final PublishRecoveryService recoveryService;
    private final PublishPlanResultService resultService;
    private final PublishManualReconciliationService reconciliationService;
    private final PublishProviderQueryService providerQueryService;
    private final PublishHandoffService handoffService;

    /** 保存准备意向，返回 preparing，不承诺已完成平台适配。 */
    @PostMapping("/prepare")
    @Operation(summary = "建立发布计划准备意向")
    public BaseResult<PublishPlanVO> prepare(@Valid @RequestBody PublishPlanPrepareForm form,
                                             HttpServletResponse response) {
        return BaseResultFactory.creatSuccessResult(PublishPlanVO.from(
                planService.prepare(context(form.workspaceId(), response), form)));
    }

    /** 原操作者确认前缩减目标集合；保留软移出目标与发布包历史，不执行平台动作。 */
    @PostMapping("/target/exclude")
    @Operation(summary = "移出未确认的发布目标")
    public BaseResult<PublishPlanVO> excludeTarget(
            @Valid @RequestBody PublishPlanTargetExcludeForm form, HttpServletResponse response) {
        return BaseResultFactory.creatSuccessResult(PublishPlanVO.from(
                planService.excludeTarget(context(form.workspaceId(), response), form)));
    }

    /** 只读批次与当前占用观测。 */
    @GetMapping("/detail")
    @Operation(summary = "查询发布计划")
    public BaseResult<PublishPlanVO> detail(@RequestParam("workspaceId") Long workspaceId,
            @RequestParam("planId") Long planId, HttpServletResponse response) {
        return BaseResultFactory.creatSuccessResult(PublishPlanVO.from(
                planService.detail(context(workspaceId, response), planId)));
    }

    /** 查询目标级发布结果；只读，不触发重试、核对或平台调用。 */
    @GetMapping("/result")
    @Operation(summary = "查询发布计划结果")
    public BaseResult<PublishPlanResultVO> result(@RequestParam("workspaceId") Long workspaceId,
            @RequestParam("planId") Long planId, HttpServletResponse response) {
        return BaseResultFactory.creatSuccessResult(
                resultService.result(context(workspaceId, response), planId));
    }

    /** 原请求只读恢复，不新建、重发或改变占用。 */
    @GetMapping("/recovery")
    @Operation(summary = "按原请求恢复发布计划")
    public BaseResult<PublishPlanRecoveryVO> recover(@RequestParam("workspaceId") Long workspaceId,
            @RequestParam("requestId") String requestId, HttpServletResponse response) {
        var plan = planService.recover(context(workspaceId, response), requestId);
        return BaseResultFactory.creatSuccessResult(new PublishPlanRecoveryVO(plan != null,
                plan == null ? null : PublishPlanVO.from(plan)));
    }

    /** 追加不可变平台包版本；不调用外部平台，不代表已确认或已发送。 */
    @PostMapping("/package/prepare")
    @Operation(summary = "准备平台发布包版本")
    public BaseResult<PublishPackageVersionVO> preparePackage(
        @Valid @RequestBody PublishPackageVersionPrepareForm form, HttpServletResponse response) {
        return BaseResultFactory.creatSuccessResult(
                packagePreparationService.prepare(context(form.workspaceId(), response), form));
    }

    /** 已准备包按当前版本 CAS 追加新版本，原版本不会被覆盖或再次确认。 */
    @PostMapping("/package/reprepare")
    @Operation(summary = "重新准备目标冻结发布包")
    public BaseResult<PublishPackageVersionVO> repreparePackage(
            @Valid @RequestBody PublishPackageVersionReprepareForm form, HttpServletResponse response) {
        return BaseResultFactory.creatSuccessResult(
                packagePreparationService.reprepare(context(form.workspaceId(), response), form));
    }

    /** 原发布包请求只读恢复；不重新准备、不追加版本、不调用平台。 */
    @GetMapping("/package/recovery")
    @Operation(summary = "按原请求恢复发布包准备")
    public BaseResult<PublishPackageRecoveryVO> recoverPackage(
            @RequestParam("workspaceId") Long workspaceId,
            @RequestParam("planTargetId") Long planTargetId,
            @RequestParam("packageRequestId") String packageRequestId,
            @RequestParam("requestHash") String requestHash,
            @RequestParam("requestType") String requestType,
            @RequestParam("expectedTargetVersion") Long expectedTargetVersion,
            @RequestParam(name = "expectedCurrentVersionId", required = false) Long expectedCurrentVersionId,
            HttpServletResponse response) {
        return BaseResultFactory.creatSuccessResult(packagePreparationService.recover(
                context(workspaceId, response), planTargetId, packageRequestId, requestHash, requestType,
                expectedTargetVersion, expectedCurrentVersionId));
    }

    /** 原目标只读恢复当前包版本；不触发重新准备。 */
    @GetMapping("/package/current")
    @Operation(summary = "恢复计划目标当前发布包版本")
    public BaseResult<PublishPackageVersionVO> currentPackage(
            @RequestParam("workspaceId") Long workspaceId,
            @RequestParam("planTargetId") Long planTargetId,
            HttpServletResponse response) {
        return BaseResultFactory.creatSuccessResult(packagePreparationService.currentVersion(
                context(workspaceId, response), planTargetId));
    }

    /** 只读最终冻结文章包，不读取最新工作稿；不触发平台或媒体上传。 */
    @GetMapping("/package/article/preview")
    @Operation(summary = "预览最终文章发布包")
    public BaseResult<PublishArticlePackagePreviewVO> previewArticle(
            @RequestParam("workspaceId") Long workspaceId,
            @RequestParam("planTargetId") Long planTargetId,
            @RequestParam("packageVersionId") Long packageVersionId,
            HttpServletResponse response) {
        return BaseResultFactory.creatSuccessResult(packagePreparationService.previewArticle(
                context(workspaceId, response), planTargetId, packageVersionId));
    }

    /** 只读最终冻结图集包，图片仅返回受控证据，用户需查看原图后再确认。 */
    @GetMapping("/package/gallery/preview")
    @Operation(summary = "预览最终图集发布包")
    public BaseResult<PublishGalleryPackagePreviewVO> previewGallery(
            @RequestParam("workspaceId") Long workspaceId,
            @RequestParam("planTargetId") Long planTargetId,
            @RequestParam("packageVersionId") Long packageVersionId,
            HttpServletResponse response) {
        return BaseResultFactory.creatSuccessResult(packagePreparationService.previewGallery(
                context(workspaceId, response), planTargetId, packageVersionId));
    }

    /** 只读目标冻结包的实际字段、缺口与媒体证据，不将未接入媒体当作可审阅。 */
    @GetMapping("/package/review")
    @Operation(summary = "审阅平台中立的冻结包")
    public BaseResult<PublishPackageReviewVO> reviewPackage(
            @RequestParam("workspaceId") Long workspaceId,
            @RequestParam("planTargetId") Long planTargetId,
            @RequestParam("packageVersionId") Long packageVersionId,
            HttpServletResponse response) {
        return BaseResultFactory.creatSuccessResult(packagePreparationService.review(
                context(workspaceId, response), planTargetId, packageVersionId));
    }

    /** 最终确认完整目标集合并原子入队；不在 HTTP 请求线程调用平台。 */
    @PostMapping("/confirm")
    @Operation(summary = "确认发布计划")
    public BaseResult<PublishPlanConfirmationVO> confirm(
            @Valid @RequestBody PublishPlanConfirmForm form, HttpServletResponse response) {
        return BaseResultFactory.creatSuccessResult(
                planConfirmationService.confirm(context(form.workspaceId(), response), form));
    }

    /** 只读查询未知发布结果；不重发、不修改 Claim。 */
    @GetMapping("/unknown")
    @Operation(summary = "查询待核对发布结果")
    public BaseResult<List<PublishUnknownAttemptVO>> unknown(
            @RequestParam("workspaceId") Long workspaceId,
            @RequestParam(name = "afterId", required = false) Long afterId,
            @RequestParam(name = "limit", required = false) Integer limit,
            HttpServletResponse response) {
        return BaseResultFactory.creatSuccessResult(
                recoveryService.unknown(context(workspaceId, response), afterId, limit));
    }

    /** 对已受理投稿按预算主动查询第三方；不重发也不把本地受理当公开。 */
    @PostMapping("/provider/query")
    @Operation(summary = "查询已受理投稿的第三方审核结果")
    public BaseResult<PublishProviderQueryVO> queryProvider(
            @Valid @RequestBody PublishProviderQueryForm form, HttpServletResponse response) {
        return BaseResultFactory.creatSuccessResult(providerQueryService.query(
                context(form.workspaceId(), response), form.attemptId()));
    }

    /** 读取原持久交接清单；GET 不创建产物或执行交接。 */
    @GetMapping("/handoff/detail")
    @Operation(summary = "读取原持久交接清单")
    public BaseResult<PublishHandoffArtifactVO> handoffDetail(@RequestParam("workspaceId") Long workspaceId,
            @RequestParam("planId") Long planId, @RequestParam("planTargetId") Long planTargetId,
            @RequestParam("attemptId") Long attemptId, HttpServletResponse response) {
        return BaseResultFactory.creatSuccessResult(handoffService.detail(
                context(workspaceId, response), planId, planTargetId, attemptId));
    }

    /** 鉴权下载原清单 JSON；GET 不重建材料或执行平台动作。 */
    @GetMapping("/handoff/download")
    @Operation(summary = "下载原持久交接清单")
    public ResponseEntity<byte[]> handoffDownload(@RequestParam("workspaceId") Long workspaceId,
            @RequestParam("planId") Long planId, @RequestParam("planTargetId") Long planTargetId,
            @RequestParam("attemptId") Long attemptId, HttpServletResponse response) {
        byte[] bytes = handoffService.download(context(workspaceId, response), planId, planTargetId, attemptId);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.APPLICATION_JSON)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                    .filename("handoff-" + attemptId + ".json").build().toString())
                .contentLength(bytes.length).body(bytes);
    }

    /** 用户报告完成客户端交接；不视为平台公开发布。 */
    @PostMapping("/handoff/acknowledge")
    @Operation(summary = "报告已完成客户端交接")
    public BaseResult<PublishHandoffAcknowledgeVO> acknowledgeHandoff(
            @Valid @RequestBody PublishHandoffAcknowledgeForm form, HttpServletResponse response) {
        return BaseResultFactory.creatSuccessResult(handoffService.acknowledge(
                context(form.workspaceId(), response), form));
    }

    /** 只准备人工核对意图；当前 Claim 仍保持 unknown，不调用平台或释放占用。 */
    @PostMapping("/reconciliation/prepare")
    @Operation(summary = "准备未知发布结果的人工核对")
    public BaseResult<PublishManualReconciliationConfirmationVO> prepareReconciliation(
            @Valid @RequestBody PublishManualReconciliationPrepareForm form, HttpServletResponse response) {
        return BaseResultFactory.creatSuccessResult(
                reconciliationService.prepare(context(form.workspaceId(), response), form));
    }

    /** 按原请求只读恢复人工核对 Command；不确认、不释放占用或重发。 */
    @GetMapping("/reconciliation/recovery")
    @Operation(summary = "恢复人工核对确认意图")
    public BaseResult<PublishManualReconciliationRecoveryVO> recoverReconciliation(
            @RequestParam("workspaceId") Long workspaceId,
            @RequestParam("idempotencyKey") String idempotencyKey, HttpServletResponse response) {
        var confirmation = reconciliationService.recover(context(workspaceId, response), idempotencyKey);
        return BaseResultFactory.creatSuccessResult(
                new PublishManualReconciliationRecoveryVO(confirmation != null, confirmation));
    }

    /** 必须先经统一 Command 人工确认，才能提交核对结论。 */
    @PostMapping("/reconciliation/execute")
    @Operation(summary = "执行已确认的人工核对结论")
    public BaseResult<PublishManualReconciliationResultVO> executeReconciliation(
            @Valid @RequestBody PublishManualReconciliationExecuteForm form, HttpServletResponse response) {
        return BaseResultFactory.creatSuccessResult(
                reconciliationService.execute(context(form.workspaceId(), response), form.commandId()));
    }

    private WorkspaceRequestContext context(Long workspaceId, HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, CacheControl.noStore().getHeaderValue());
        if (workspaceId == null || workspaceId <= 0) {
            throw new BusinessException(Code.PUBLISH_PLAN_INVALID);
        }
        return contextService.resolveCurrent(workspaceId, REQUEST_SOURCE);
    }
}
