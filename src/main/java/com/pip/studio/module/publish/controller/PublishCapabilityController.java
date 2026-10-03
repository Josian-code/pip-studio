package com.pip.studio.module.publish.controller;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.result.BaseResult;
import com.pip.studio.common.result.BaseResultFactory;
import com.pip.studio.module.publish.model.vo.PublishCapabilityDetailVO;
import com.pip.studio.module.publish.model.vo.PublishSceneDependencyVO;
import com.pip.studio.module.publish.model.vo.PublishAccountRecommendationResultVO;
import com.pip.studio.module.publish.model.form.PublishRecommendationFeedbackForm;
import com.pip.studio.module.publish.model.form.PublishRecommendationFeedbackClearForm;
import com.pip.studio.module.publish.service.PlatformCapabilityQueryService;
import com.pip.studio.module.publish.service.PublishAccountRecommendationService;
import com.pip.studio.module.publish.service.PublishRecommendationFeedbackService;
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

/** 平台能力与本稿推荐反馈入口；GET 不隐式初始化空间或产生外部动作。 */
@RestController
@RequestMapping("/publish")
@RequiredArgsConstructor
@Tag(name = "Publish", description = "发布平台能力及发布事实")
public class PublishCapabilityController {
    private final WorkspaceContextService workspaceContextService;
    private final PlatformCapabilityQueryService capabilityService;
    private final PublishAccountRecommendationService recommendationService;
    private final PublishRecommendationFeedbackService feedbackService;

    /** 本人对该精确定稿已标记的账号数，不读取其他成员的偏好。 */
    @Operation(summary = "查询本稿账号推荐反馈数")
    @GetMapping("/account/recommendations/feedback/count")
    public BaseResult<Integer> recommendationFeedbackCount(
            @RequestParam("workspaceId") Long workspaceId,
            @RequestParam("contentBodyId") Long contentBodyId, HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, CacheControl.noStore().getHeaderValue());
        if (workspaceId == null || workspaceId <= 0) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        return BaseResultFactory.creatSuccessResult(feedbackService.activeCount(
                workspaceContextService.resolveCurrent(workspaceId, "web"), contentBodyId));
    }

    /** 标记本稿的单个账号不适合推荐；不修改其发布资格和长期画像。 */
    @Operation(summary = "标记本稿推荐账号不适合")
    @PostMapping("/account/recommendations/feedback/mark")
    public BaseResult<?> markRecommendationFeedback(
            @Valid @RequestBody PublishRecommendationFeedbackForm form, HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, CacheControl.noStore().getHeaderValue());
        feedbackService.mark(workspaceContextService.resolveCurrent(form.workspaceId(), "web"),
                form.contentBodyId(), form.accountId());
        return BaseResultFactory.creatEmptySuccessResult();
    }

    /** 清除本人对本稿的推荐标记，不改变其他成员选择。 */
    @Operation(summary = "清除本稿账号推荐反馈")
    @PostMapping("/account/recommendations/feedback/clear")
    public BaseResult<?> clearRecommendationFeedback(
            @Valid @RequestBody PublishRecommendationFeedbackClearForm form, HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, CacheControl.noStore().getHeaderValue());
        feedbackService.clear(workspaceContextService.resolveCurrent(form.workspaceId(), "web"), form.contentBodyId());
        return BaseResultFactory.creatEmptySuccessResult();
    }

    /** 冻结作品到账号的只读推荐；账号与场景均须在实际准备和确认时重新校验。 */
    @Operation(summary = "推荐冻结作品的发布账号")
    @GetMapping("/account/recommendations")
    public BaseResult<PublishAccountRecommendationResultVO> recommendations(
            @RequestParam("workspaceId") Long workspaceId,
            @RequestParam("contentBodyId") Long contentBodyId, HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, CacheControl.noStore().getHeaderValue());
        if (workspaceId == null || workspaceId <= 0) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        return BaseResultFactory.creatSuccessResult(recommendationService.recommend(
                workspaceContextService.resolveCurrent(workspaceId, "web"), contentBodyId));
    }

    /** 查询明确账号、可选正文及真实场景的阶段条件，不缓存或返回执行授权。 */
    @Operation(summary = "查询账号的真实平台能力")
    @GetMapping("/capability/detail")
    public BaseResult<PublishCapabilityDetailVO> detail(
            @Parameter(description = "必须显式选择的空间 ID") @RequestParam("workspaceId") Long workspaceId,
            @Parameter(description = "必须显式选择的账号 ID") @RequestParam("accountId") Long accountId,
            @Parameter(description = "可选场景；必须属于账号平台") @RequestParam(name = "sceneKey", required = false) String sceneKey,
            @Parameter(description = "可选当前正文 ID，不是冻结包") @RequestParam(name = "contentBodyId", required = false) Long contentBodyId,
            @Parameter(description = "可选成品形式，在场景物理分页前过滤")
            @RequestParam(name = "contentType", required = false) String contentType,
            @Parameter(description = "可选受限联调资格 ID；须同时指定场景，仅供签发人本人预览")
            @RequestParam(name = "testGrantId", required = false) Long testGrantId,
            @Parameter(description = "场景页码，从 1 开始") @RequestParam(name = "page", defaultValue = "1") int page,
            @Parameter(description = "每页场景数，1 至 50") @RequestParam(name = "size", defaultValue = "20") int size,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, CacheControl.noStore().getHeaderValue());
        if (workspaceId == null || workspaceId <= 0) {
            throw new BusinessException(Code.PARAM_VERIFY_FAILED);
        }
        var context = workspaceContextService.resolveCurrent(workspaceId, "web");
        return BaseResultFactory.creatSuccessResult(PublishCapabilityDetailVO.from(
                capabilityService.detail(context, accountId, sceneKey, contentBodyId, testGrantId, contentType, page, size)));
    }

    /** 查询后台场景的适配器、流水线、应用和资源依赖，不执行外部动作。 */
    @Operation(summary = "查询平台场景接入依赖")
    @GetMapping("/capability/scene-dependency")
    public BaseResult<PublishSceneDependencyVO> sceneDependency(
            @RequestParam("sceneKey") String sceneKey,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, CacheControl.noStore().getHeaderValue());
        return BaseResultFactory.creatSuccessResult(
                PublishSceneDependencyVO.from(capabilityService.sceneDependency(sceneKey)));
    }
}
