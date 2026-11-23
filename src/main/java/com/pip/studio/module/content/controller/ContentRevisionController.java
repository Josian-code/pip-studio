package com.pip.studio.module.content.controller;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.result.BaseResult;
import com.pip.studio.common.result.BaseResultFactory;
import com.pip.studio.common.result.PageResponseVO;
import com.pip.studio.module.content.model.form.ContentRevisionCopyForm;
import com.pip.studio.module.content.model.form.ContentRevisionCopyDraftForm;
import com.pip.studio.module.content.model.form.ContentRevisionConvertForm;
import com.pip.studio.module.content.model.form.ContentRevisionAdoptForm;
import com.pip.studio.module.content.model.form.ContentRevisionCreateForm;
import com.pip.studio.module.content.model.form.ContentRevisionFreezeForm;
import com.pip.studio.module.content.model.form.ContentRevisionReopenForm;
import com.pip.studio.module.content.model.form.ContentRevisionSaveForm;
import com.pip.studio.module.content.model.form.ContentImageCropForm;
import com.pip.studio.module.content.model.vo.ContentRevisionSummaryVO;
import com.pip.studio.module.content.model.vo.ContentRevisionVO;
import com.pip.studio.module.content.model.vo.ContentRevisionWorkspaceVO;
import com.pip.studio.module.content.model.vo.ContentQualityReportVO;
import com.pip.studio.module.content.model.vo.LegacyContentSnapshotVO;
import com.pip.studio.module.content.model.vo.LegacyContentReviewRefVO;
import com.pip.studio.module.content.model.form.LegacyContentAdoptForm;
import com.pip.studio.module.content.service.ContentRevisionService;
import com.pip.studio.module.content.service.ContentQualityReportService;
import com.pip.studio.module.content.service.LegacyContentMigrationService;
import com.pip.studio.module.content.service.LegacyContentImageArchiveService;
import com.pip.studio.module.content.service.ContentImageCropService;
import com.pip.studio.module.content.model.form.LegacyContentImageArchiveForm;
import com.pip.studio.module.material.model.vo.ImmutableImageVO;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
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
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 中立正文生命周期的 HTTP 适配，不启动模型、平台准备或发送。 */
@RestController
@RequestMapping("/content")
@RequiredArgsConstructor
@Tag(name = "ContentRevision", description = "作品工作副本与冻结正文")
public class ContentRevisionController {
    /** 普通 Web 入口来源，不由请求体控制执行身份。 */
    private static final String REQUEST_SOURCE = "web";

    private final ContentRevisionService revisionService;
    private final ContentQualityReportService qualityReportService;
    private final WorkspaceContextService contextService;
    private final LegacyContentMigrationService legacyMigrationService;
    private final LegacyContentImageArchiveService legacyImageArchiveService;
    private final ContentImageCropService imageCropService;

    /** 仅定位原操作者在当前空间的唯一旧作品，随后仍须审阅正文才能采用。 */
    @Operation(summary = "定位旧任务关联文章的历史作品")
    @GetMapping("/revision/legacy/article-review")
    public BaseResult<LegacyContentReviewRefVO> legacyArticleReview(
            @RequestParam("workspaceId") Long workspaceId,
            @RequestParam("articleId") Long articleId, HttpServletResponse response) {
        return BaseResultFactory.creatSuccessResult(new LegacyContentReviewRefVO(
                legacyMigrationService.resolveArticleContentItem(context(workspaceId, response), articleId).toString()));
    }

    /** 归档结果未知时只读恢复原键，不创建对象或素材。 */
    @Operation(summary = "恢复历史作品原图归档")
    @GetMapping("/revision/legacy/image/recovery")
    public BaseResult<ImmutableImageVO> recoverLegacyImage(@Valid @ModelAttribute LegacyContentImageArchiveForm form,
                                                           HttpServletResponse response) {
        return BaseResultFactory.creatSuccessResult(ImmutableImageVO.from(
                legacyImageArchiveService.recover(context(form.workspaceId(), response), form)));
    }

    /** 按原正文和图片位置归档，客户端不能传任意外链或对象 Key。 */
    @Operation(summary = "归档历史作品原图")
    @PostMapping("/revision/legacy/image/archive")
    public BaseResult<ImmutableImageVO> archiveLegacyImage(@Valid @RequestBody LegacyContentImageArchiveForm form,
                                                           HttpServletResponse response) {
        return BaseResultFactory.creatSuccessResult(ImmutableImageVO.from(
                legacyImageArchiveService.archive(context(form.workspaceId(), response), form)));
    }

    /** 精确读取历史转换输入，原 HTML 不是可直接渲染的受信任正文。 */
    @Operation(summary = "读取历史作品迁移快照")
    @GetMapping("/revision/legacy/preview")
    public BaseResult<LegacyContentSnapshotVO> legacyPreview(
            @RequestParam("workspaceId") Long workspaceId,
            @RequestParam("contentItemId") Long contentItemId,
            @RequestParam(value = "contentBodyId", required = false) Long contentBodyId, HttpServletResponse response) {
        return BaseResultFactory.creatSuccessResult(LegacyContentSnapshotVO.from(
                legacyMigrationService.preview(context(workspaceId, response), contentItemId, contentBodyId)));
    }

    /** 审阅转换稿后采用为新工作稿，保留原作品，不自动冻结或发送。 */
    @Operation(summary = "采用历史作品转换稿")
    @PostMapping("/revision/legacy/adopt")
    public BaseResult<ContentRevisionWorkspaceVO> adoptLegacy(@Valid @RequestBody LegacyContentAdoptForm form,
                                                             HttpServletResponse response) {
        return BaseResultFactory.creatSuccessResult(ContentRevisionWorkspaceVO.from(
                revisionService.adoptLegacy(context(form.workspaceId(), response), form)));
    }

    /** 永久幂等创建作品及工作稿，不冻结 Brief 或调用模型。 */
    @Operation(summary = "创建作品工作稿")
    @PostMapping("/revision/create")
    public BaseResult<ContentRevisionWorkspaceVO> create(@Valid @RequestBody ContentRevisionCreateForm form,
                                                         HttpServletResponse response) {
        return BaseResultFactory.creatSuccessResult(ContentRevisionWorkspaceVO.from(
                revisionService.create(context(form.workspaceId(), response), form)));
    }

    /** 双 CAS 保存工作稿，拒绝原位修改冻结版本。 */
    @Operation(summary = "保存作品工作稿")
    @PostMapping("/revision/save")
    public BaseResult<ContentRevisionWorkspaceVO> save(@Valid @RequestBody ContentRevisionSaveForm form,
                                                       HttpServletResponse response) {
        return BaseResultFactory.creatSuccessResult(ContentRevisionWorkspaceVO.from(
                revisionService.save(context(form.workspaceId(), response), form)));
    }

    /** 内容工作区裁切并保存为新的不可变图片资产；原图不覆盖，未调用模型。 */
    @Operation(summary = "裁切工作区图片")
    @PostMapping("/image-crop")
    public BaseResult<ContentRevisionWorkspaceVO> crop(@Valid @RequestBody ContentImageCropForm form,
                                                       HttpServletResponse response) {
        return BaseResultFactory.creatSuccessResult(ContentRevisionWorkspaceVO.from(
                imageCropService.crop(context(form.workspaceId(), response), form)));
    }

    /** 确认格式升级后新开工作稿，原 Markdown/富文本保留历史；不发出平台动作。 */
    @Operation(summary = "转换为结构化图文")
    @PostMapping("/revision/convert")
    public BaseResult<ContentRevisionWorkspaceVO> convert(@Valid @RequestBody ContentRevisionConvertForm form,
                                                          HttpServletResponse response) {
        return BaseResultFactory.creatSuccessResult(ContentRevisionWorkspaceVO.from(
                revisionService.convert(context(form.workspaceId(), response), form)));
    }

    /** 冻结精确正文与不可变图片证据，不代表对象永远可用、费用或平台发送确认。 */
    @Operation(summary = "冻结作品正文")
    @PostMapping("/revision/freeze")
    public BaseResult<ContentRevisionVO> freeze(@Valid @RequestBody ContentRevisionFreezeForm form,
                                               HttpServletResponse response) {
        return BaseResultFactory.creatSuccessResult(ContentRevisionVO.from(
                revisionService.freeze(context(form.workspaceId(), response), form)));
    }

    /** 从历史正文新开工作行，保留原冻结正文。 */
    @Operation(summary = "继续编辑冻结正文")
    @PostMapping("/revision/reopen")
    public BaseResult<ContentRevisionWorkspaceVO> reopen(@Valid @RequestBody ContentRevisionReopenForm form,
                                                         HttpServletResponse response) {
        return BaseResultFactory.creatSuccessResult(ContentRevisionWorkspaceVO.from(
                revisionService.reopen(context(form.workspaceId(), response), form)));
    }

    /** 复制冻结正文或候选为新作品，保留分发身份与原正文关系。 */
    @Operation(summary = "复制作品正文")
    @PostMapping("/revision/copy")
    public BaseResult<ContentRevisionWorkspaceVO> copy(@Valid @RequestBody ContentRevisionCopyForm form,
                                                       HttpServletResponse response) {
        return BaseResultFactory.creatSuccessResult(ContentRevisionWorkspaceVO.from(
                revisionService.copy(context(form.workspaceId(), response), form)));
    }

    /** 本地稿另存，沿用原作品分发身份与创建幂等范围；不覆盖原工作行。 */
    @Operation(summary = "另存本地作品稿")
    @PostMapping("/revision/copyDraft")
    public BaseResult<ContentRevisionWorkspaceVO> copyDraft(@Valid @RequestBody ContentRevisionCopyDraftForm form,
                                                           HttpServletResponse response) {
        return BaseResultFactory.creatSuccessResult(ContentRevisionWorkspaceVO.from(
                revisionService.copyDraft(context(form.workspaceId(), response), form)));
    }

    /** 显式采用已查看候选，原工作行已变化时拒绝覆盖。 */
    @Operation(summary = "采用图文生成候选")
    @PostMapping("/revision/adopt")
    public BaseResult<ContentRevisionWorkspaceVO> adopt(@Valid @RequestBody ContentRevisionAdoptForm form,
                                                        HttpServletResponse response) {
        return BaseResultFactory.creatSuccessResult(ContentRevisionWorkspaceVO.from(
                revisionService.adopt(context(form.workspaceId(), response), form)));
    }

    /** 读取当前头及工作指针，不用最新正文猜测当前编辑行。 */
    @Operation(summary = "读取作品编辑状态")
    @GetMapping("/revision/workspace")
    public BaseResult<ContentRevisionWorkspaceVO> workspace(
            @Parameter(description = "明确空间 ID") @RequestParam("workspaceId") Long workspaceId,
            @Parameter(description = "作品 ID") @RequestParam("contentItemId") Long contentItemId,
            HttpServletResponse response) {
        return BaseResultFactory.creatSuccessResult(ContentRevisionWorkspaceVO.from(
                revisionService.workspace(context(workspaceId, response), contentItemId)));
    }

    /** 已保存图文的本地规则提示，精确匹配工作稿双版本与摘要；无模型调用或写回。 */
    @Operation(summary = "检查已保存图文的文字提示")
    @GetMapping("/revision/quality-report")
    public BaseResult<ContentQualityReportVO> qualityReport(
            @RequestParam("workspaceId") Long workspaceId,
            @RequestParam("contentItemId") Long contentItemId,
            @RequestParam("contentBodyId") Long contentBodyId,
            @RequestParam("itemVersion") Long itemVersion,
            @RequestParam("bodyVersion") Long bodyVersion,
            @RequestParam("bodyHash") String bodyHash,
            HttpServletResponse response) {
        return BaseResultFactory.creatSuccessResult(ContentQualityReportVO.from(qualityReportService.report(
                context(workspaceId, response), contentItemId, contentBodyId, itemVersion, bodyVersion, bodyHash)));
    }

    /** 读取精确正文，不加载原 Prompt、平台字段或凭据。 */
    @Operation(summary = "读取作品正文版本")
    @GetMapping("/revision/detail")
    public BaseResult<ContentRevisionVO> detail(
            @Parameter(description = "明确空间 ID") @RequestParam("workspaceId") Long workspaceId,
            @Parameter(description = "正文 ID") @RequestParam("contentBodyId") Long contentBodyId,
            HttpServletResponse response) {
        return BaseResultFactory.creatSuccessResult(ContentRevisionVO.from(
                revisionService.detail(context(workspaceId, response), contentBodyId)));
    }

    /** 物理分页版本目录，不加载所有历史正文。 */
    @Operation(summary = "读取作品正文版本目录")
    @GetMapping("/revision/list")
    public BaseResult<PageResponseVO<ContentRevisionSummaryVO>> list(
            @Parameter(description = "明确空间 ID") @RequestParam("workspaceId") Long workspaceId,
            @Parameter(description = "作品 ID") @RequestParam("contentItemId") Long contentItemId,
            @Parameter(description = "页码，从 1 开始") @RequestParam("page") int page,
            @Parameter(description = "每页条数，1～50") @RequestParam("size") int size,
            @RequestParam(value = "historyOnly", defaultValue = "false") boolean historyOnly,
            HttpServletResponse response) {
        var result = revisionService.list(context(workspaceId, response), contentItemId, page, size, historyOnly);
        return BaseResultFactory.creatSuccessResult(new PageResponseVO<>(
                result.getRecords().stream().map(ContentRevisionSummaryVO::from).toList(), result.getTotalCount()));
    }

    private WorkspaceRequestContext context(Long workspaceId, HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, CacheControl.noStore().getHeaderValue());
        if (workspaceId == null || workspaceId <= 0) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        return contextService.resolveCurrent(workspaceId, REQUEST_SOURCE);
    }
}
