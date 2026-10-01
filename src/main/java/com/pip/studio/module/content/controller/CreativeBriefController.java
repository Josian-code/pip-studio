package com.pip.studio.module.content.controller;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.result.BaseResult;
import com.pip.studio.common.result.BaseResultFactory;
import com.pip.studio.common.result.PageResponseVO;
import com.pip.studio.module.content.model.form.CreativeBriefFreezeForm;
import com.pip.studio.module.content.model.form.CreativeBriefPrepareForm;
import com.pip.studio.module.content.model.form.CreativeBriefPreviewForm;
import com.pip.studio.module.content.model.form.CreativeBriefSaveForm;
import com.pip.studio.module.content.model.form.CreativeInspirationAdoptForm;
import com.pip.studio.module.content.model.form.CreativeLegacySourceAdoptForm;
import com.pip.studio.module.content.model.form.CreativeReplicaMethodAdoptForm;
import com.pip.studio.module.content.model.vo.CreativeBriefPreviewVO;
import com.pip.studio.module.content.model.vo.CreativeBriefSnapshotVO;
import com.pip.studio.module.content.model.vo.CreativeInspirationAdoptionRecoveryVO;
import com.pip.studio.module.content.model.vo.CreativeLegacySourceAdoptionVO;
import com.pip.studio.module.content.model.vo.CreativeBriefPreparationVO;
import com.pip.studio.module.content.model.vo.CreativeBriefVersionVO;
import com.pip.studio.module.content.model.vo.CreativeBriefVersionSummaryVO;
import com.pip.studio.module.content.model.vo.CreativeImageCanvasesVO;
import com.pip.studio.module.content.service.CreativeBriefService;
import com.pip.studio.module.content.service.CreativeInspirationAdoptionService;
import com.pip.studio.module.content.service.CreativeLegacySourceAdoptionService;
import com.pip.studio.module.content.service.CreativeBriefVersionService;
import com.pip.studio.module.content.service.CreativeImageCanvasService;
import com.pip.studio.module.content.service.CreativeSourceSnapshotService;
import com.pip.studio.module.workspace.service.WorkspaceContextService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 创作草稿 HTTP 入口，不读取全局激活账号，不处理生成和发送。 */
@RestController
@RequestMapping("/content")
@RequiredArgsConstructor
@Tag(name = "CreativeBrief", description = "统一创作草稿和条件预览")
public class CreativeBriefController {
    private final CreativeBriefService briefService;
    private final CreativeInspirationAdoptionService adoptionService;
    private final CreativeLegacySourceAdoptionService legacySources;
    private final CreativeBriefVersionService versionService;
    private final CreativeImageCanvasService imageCanvases;
    private final CreativeSourceSnapshotService sourceSnapshots;
    private final WorkspaceContextService contextService;

    /** 保存完整草稿；新建幂等、编辑 CAS，不启动生成。 */
    @Operation(summary = "保存创作草稿")
    @PostMapping("/brief/save")
    public BaseResult<CreativeBriefSnapshotVO> save(@Valid @RequestBody CreativeBriefSaveForm form,
                                                    HttpServletResponse response) {
        noStore(response);
        return BaseResultFactory.creatSuccessResult(CreativeBriefSnapshotVO.from(
                briefService.save(contextService.resolveCurrent(form.workspaceId(), "web"), form)));
    }

    /** 只采用一个服务端候选或直采原热点，永久幂等创建 Brief，不启动生成。 */
    @Operation(summary = "采用灵感方向进入创作")
    @PostMapping("/brief/adoptInspiration")
    public BaseResult<CreativeBriefSnapshotVO> adoptInspiration(@Valid @RequestBody CreativeInspirationAdoptForm form,
            HttpServletResponse response) {
        noStore(response);
        return BaseResultFactory.creatSuccessResult(CreativeBriefSnapshotVO.from(
                adoptionService.adopt(contextService.resolveCurrent(form.workspaceId(), "web"), form)));
    }

    /** 审阅精确旧正文后创建资料来源与读取任务，不自动采用读取证据或生成。 */
    @Operation(summary = "以历史作品为资料开始创作")
    @PostMapping("/brief/adoptLegacySource")
    public BaseResult<CreativeLegacySourceAdoptionVO> adoptLegacySource(
            @Valid @RequestBody CreativeLegacySourceAdoptForm form, HttpServletResponse response) {
        noStore(response);
        return BaseResultFactory.creatSuccessResult(CreativeLegacySourceAdoptionVO.from(
                legacySources.adopt(contextService.resolveCurrent(form.workspaceId(), "web"), form)));
    }

    /** 明确采用用户方法或跳过收费分析，不冒充 AI 已分析原文。 */
    @Operation(summary = "确认复刻方法")
    @PostMapping("/brief/replicaMethod/adopt")
    public BaseResult<CreativeBriefSnapshotVO> adoptReplicaMethod(@Valid @RequestBody CreativeReplicaMethodAdoptForm form,
            HttpServletResponse response) {
        noStore(response);
        return BaseResultFactory.creatSuccessResult(CreativeBriefSnapshotVO.from(
                sourceSnapshots.adoptReplicaMethod(contextService.resolveCurrent(form.workspaceId(), "web"), form)));
    }

    /** 只读核对原采用键；未观察到不能当作原提交失败，更不能自动换键重试。 */
    @Operation(summary = "核对灵感采用请求")
    @GetMapping("/brief/adoptInspiration/recover")
    public BaseResult<CreativeInspirationAdoptionRecoveryVO> recoverInspiration(
            @Parameter(description = "明确空间 ID") @RequestParam("workspaceId") Long workspaceId,
            @Parameter(description = "原采用请求 UUID") @RequestParam("requestId") String requestId,
            HttpServletResponse response) {
        noStore(response);
        requireWorkspace(workspaceId);
        var briefId = adoptionService.recover(contextService.resolveCurrent(workspaceId, "web"), requestId);
        return BaseResultFactory.creatSuccessResult(new CreativeInspirationAdoptionRecoveryVO(
                briefId != null, briefId == null ? null : briefId.toString()));
    }

    /** 读取已存草稿；不自动刷新采用画像，不抓取来源。 */
    @Operation(summary = "读取创作草稿")
    @GetMapping("/brief/detail")
    public BaseResult<CreativeBriefSnapshotVO> detail(
            @Parameter(description = "明确空间 ID") @RequestParam("workspaceId") Long workspaceId,
            @Parameter(description = "明确 Brief ID") @RequestParam("briefId") Long briefId,
            HttpServletResponse response) {
        noStore(response);
        if (workspaceId == null || workspaceId <= 0) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        return BaseResultFactory.creatSuccessResult(CreativeBriefSnapshotVO.from(
                briefService.detail(contextService.resolveCurrent(workspaceId, "web"), briefId)));
    }

    /** 合并预览不持久化，不表示模型和平台预检通过。 */
    @Operation(summary = "预览创作条件")
    @PostMapping("/brief/preview")
    public BaseResult<CreativeBriefPreviewVO> preview(@Valid @RequestBody CreativeBriefPreviewForm form,
                                                     HttpServletResponse response) {
        noStore(response);
        return BaseResultFactory.creatSuccessResult(CreativeBriefPreviewVO.from(
                briefService.preview(contextService.resolveCurrent(form.workspaceId(), "web"), form)));
    }

    /** 只读生图画布建议；不冻结输入、不预占额度、不承诺平台投递。 */
    @Operation(summary = "查询当前可选生图画布")
    @GetMapping("/brief/imageCanvases")
    public BaseResult<CreativeImageCanvasesVO> imageCanvases(
            @RequestParam("workspaceId") Long workspaceId,
            @RequestParam(value = "accountId", required = false) Long accountId,
            @RequestParam(value = "sceneKey", required = false) String sceneKey,
            HttpServletResponse response) {
        noStore(response);
        requireWorkspace(workspaceId);
        return BaseResultFactory.creatSuccessResult(CreativeImageCanvasesVO.from(
                imageCanvases.options(contextService.resolveCurrent(workspaceId, "web"), accountId, sceneKey)));
    }

    /** 只读组装原草稿和采用证据，报价不调用模型或预占额度。 */
    @Operation(summary = "准备创作输入冻结")
    @PostMapping("/brief/prepare")
    public BaseResult<CreativeBriefPreparationVO> prepare(@Valid @RequestBody CreativeBriefPrepareForm form,
                                                         HttpServletResponse response) {
        noStore(response);
        return BaseResultFactory.creatSuccessResult(CreativeBriefPreparationVO.from(
                versionService.prepare(contextService.resolveCurrent(form.workspaceId(), "web"), form)));
    }

    /** 永久幂等保存不可变输入；不把此操作当作费用或发送授权。 */
    @Operation(summary = "冻结创作输入版本")
    @PostMapping("/brief/freeze")
    public BaseResult<CreativeBriefVersionVO> freeze(@Valid @RequestBody CreativeBriefFreezeForm form,
                                                    HttpServletResponse response) {
        noStore(response);
        return BaseResultFactory.creatSuccessResult(CreativeBriefVersionVO.from(
                versionService.freeze(contextService.resolveCurrent(form.preparation().workspaceId(), "web"), form)));
    }

    /** 读取原版本，不通过最新默认配置重建；来源权限独立复查。 */
    @Operation(summary = "读取冻结创作输入")
    @GetMapping("/brief/version")
    public BaseResult<CreativeBriefVersionVO> version(
            @Parameter(description = "明确空间 ID") @RequestParam("workspaceId") Long workspaceId,
            @Parameter(description = "不可变版本 ID") @RequestParam("versionId") Long versionId,
            HttpServletResponse response) {
        noStore(response);
        requireWorkspace(workspaceId);
        return BaseResultFactory.creatSuccessResult(CreativeBriefVersionVO.from(
                versionService.detail(contextService.resolveCurrent(workspaceId, "web"), versionId)));
    }

    /** 物理分页读取轻量历史目录，不读整份输入。 */
    @Operation(summary = "读取创作输入版本目录")
    @GetMapping("/brief/version/list")
    public BaseResult<PageResponseVO<CreativeBriefVersionSummaryVO>> versions(
            @Parameter(description = "明确空间 ID") @RequestParam("workspaceId") Long workspaceId,
            @Parameter(description = "原草稿 ID") @RequestParam("briefId") Long briefId,
            @Parameter(description = "页码，从 1 开始") @RequestParam("page") int page,
            @Parameter(description = "每页数量，1～50") @RequestParam("size") int size,
            HttpServletResponse response) {
        noStore(response);
        requireWorkspace(workspaceId);
        var result = versionService.list(contextService.resolveCurrent(workspaceId, "web"), briefId, page, size);
        return BaseResultFactory.creatSuccessResult(new PageResponseVO<>(
                result.getRecords().stream().map(CreativeBriefVersionSummaryVO::from).toList(), result.getTotalCount()));
    }

    private void requireWorkspace(Long workspaceId) {
        if (workspaceId == null || workspaceId <= 0) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
    }

    private void noStore(HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, CacheControl.noStore().getHeaderValue());
    }
}
