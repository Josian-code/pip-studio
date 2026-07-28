package com.pip.studio.module.admin.controller;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.result.BaseResult;
import com.pip.studio.common.result.BaseResultFactory;
import com.pip.studio.module.admin.model.form.AdminHotspotChannelRecoveryForm;
import com.pip.studio.module.admin.model.form.AdminHotspotFailureReplayForm;
import com.pip.studio.module.admin.model.form.AdminHotspotIndustryCorrectionForm;
import com.pip.studio.module.admin.model.form.AdminHotspotParserPolicyForm;
import com.pip.studio.module.admin.model.form.AdminHotspotParserRollbackForm;
import com.pip.studio.module.admin.model.form.AdminInspirationNewsConfigProfileForm;
import com.pip.studio.module.admin.model.form.AdminInspirationNewsConfigRollbackForm;
import com.pip.studio.module.admin.model.form.AdminQueueSettingsForm;
import com.pip.studio.module.admin.model.form.AdminTaskRequeueForm;
import com.pip.studio.module.admin.model.vo.AdminHotspotAuditListVO;
import com.pip.studio.module.admin.model.vo.AdminHotspotAuditVO;
import com.pip.studio.module.admin.model.vo.AdminHotspotChannelRecoveryVO;
import com.pip.studio.module.admin.model.vo.AdminHotspotFailureReplayVO;
import com.pip.studio.module.admin.model.vo.AdminHotspotIndustryCorrectionVO;
import com.pip.studio.module.admin.model.vo.AdminHotspotChannelListVO;
import com.pip.studio.module.admin.model.vo.AdminHotspotParserPolicyVO;
import com.pip.studio.module.admin.model.vo.AdminHotspotParserRuntimeVO;
import com.pip.studio.module.admin.model.vo.AdminInspirationNewsConfigActionVO;
import com.pip.studio.module.admin.model.vo.AdminInspirationNewsConfigImpactPreviewVO;
import com.pip.studio.module.admin.model.vo.AdminInspirationNewsConfigProfileListVO;
import com.pip.studio.module.admin.model.vo.AdminInspirationNewsPlatformItemListVO;
import com.pip.studio.module.admin.model.vo.AdminInspirationNewsPlatformListVO;
import com.pip.studio.module.admin.model.vo.AdminInspirationNewsPlatformRunListVO;
import com.pip.studio.module.admin.model.vo.AdminInspirationNewsSettingsVO;
import com.pip.studio.module.admin.model.vo.AdminPayloadVO;
import com.pip.studio.module.admin.service.AdminService;
import com.pip.studio.module.user.model.dto.CurrentUserIdentity;
import com.pip.studio.module.user.service.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * 系统管理接口，负责后台首页、热点渠道、队列配置和后台实时事件。
 */
@Tag(name = "系统管理", description = "后台首页、热点渠道和队列管理接口")
@RestController
@RequestMapping("/admin")
@RequiredArgsConstructor
public class AdminController {

    private final UserService userService;
    private final AdminService adminService;

    /**
     * 查询后台首页聚合数据。
     *
     * @param session 当前 HTTP 会话
     * @return 后台首页响应
     */
    @Operation(summary = "查询后台首页聚合数据")
    @GetMapping("/dashboard")
    public BaseResult<AdminPayloadVO> admin(HttpSession session) {
        CurrentUserIdentity user = userService.currentUserIdentity(session);
        assertAvailable(user);
        return BaseResultFactory.creatSuccessResult(adminService.admin(user.userId()));
    }

    /**
     * 查询灵感管理资讯选题平台聚合列表。
     *
     * @param status      来源状态
     * @param region      区域
     * @param contentType 资讯来源类型
     * @param collectMode 采集模式
     * @param collectionStatus 聚合采集状态
     * @param keyword     搜索关键词
     * @param limit       返回数量
     * @param offset      起始偏移
     * @param session     当前 HTTP 会话
     * @return 资讯平台聚合列表
     */
    @Operation(summary = "查询灵感管理资讯选题平台聚合列表")
    @GetMapping("/inspiration/news/platforms")
    public BaseResult<AdminInspirationNewsPlatformListVO> inspirationNewsPlatforms(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String region,
            @RequestParam(required = false) String contentType,
            @RequestParam(required = false) String collectMode,
            @RequestParam(required = false) String collectionStatus,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "20") Integer limit,
            @RequestParam(defaultValue = "0") Integer offset,
            HttpSession session
    ) {
        CurrentUserIdentity user = userService.currentUserIdentity(session);
        assertAvailable(user);
        return BaseResultFactory.creatSuccessResult(adminService.listInspirationNewsPlatformsTyped(
                user.userId(),
                status,
                region,
                contentType,
                collectMode,
                collectionStatus,
                keyword,
                limit,
                offset
        ));
    }

    /**
     * 查询灵感管理资讯选题平台热点数据。
     *
     * @param platformKey 平台 key
     * @param limit       返回数量
     * @param offset      起始偏移
     * @param session     当前 HTTP 会话
     * @return 平台热点数据列表
     */
    @Operation(summary = "查询灵感管理资讯选题平台热点数据")
    @GetMapping("/inspiration/news/platform-items")
    public BaseResult<AdminInspirationNewsPlatformItemListVO> inspirationNewsPlatformItems(
            @RequestParam String platformKey,
            @RequestParam(defaultValue = "30") Integer limit,
            @RequestParam(defaultValue = "0") Integer offset,
            HttpSession session
    ) {
        CurrentUserIdentity user = userService.currentUserIdentity(session);
        assertAvailable(user);
        return BaseResultFactory.creatSuccessResult(adminService.listInspirationNewsPlatformItemsTyped(
                user.userId(),
                platformKey,
                limit,
                offset
        ));
    }

    /**
     * 查询灵感管理资讯选题平台采集记录。
     *
     * @param platformKey 平台 key
     * @param limit       返回数量
     * @param offset      起始偏移
     * @param session     当前 HTTP 会话
     * @return 平台采集记录列表
     */
    @Operation(summary = "查询灵感管理资讯选题平台采集记录")
    @GetMapping("/inspiration/news/platform-runs")
    public BaseResult<AdminInspirationNewsPlatformRunListVO> inspirationNewsPlatformRuns(
            @RequestParam String platformKey,
            @RequestParam(defaultValue = "30") Integer limit,
            @RequestParam(defaultValue = "0") Integer offset,
            HttpSession session
    ) {
        CurrentUserIdentity user = userService.currentUserIdentity(session);
        assertAvailable(user);
        return BaseResultFactory.creatSuccessResult(adminService.listInspirationNewsPlatformRunsTyped(
                user.userId(),
                platformKey,
                limit,
                offset
        ));
    }

    /**
     * 查询灵感管理资讯选题基础配置快照。
     *
     * @param session 当前 HTTP 会话
     * @return 资讯选题基础配置
     */
    @Operation(summary = "查询灵感管理资讯选题基础配置快照")
    @GetMapping("/inspiration/news/settings")
    public BaseResult<AdminInspirationNewsSettingsVO> inspirationNewsSettings(HttpSession session) {
        CurrentUserIdentity user = userService.currentUserIdentity(session);
        assertAvailable(user);
        return BaseResultFactory.creatSuccessResult(adminService.inspirationNewsSettingsTyped(user.userId()));
    }

    /**
     * 查询灵感管理资讯选题基础配置版本列表。
     *
     * @param session 当前 HTTP 会话
     * @return 资讯选题基础配置版本列表
     */
    @Operation(summary = "查询灵感管理资讯选题基础配置版本列表")
    @GetMapping("/inspiration/news/config-profiles")
    public BaseResult<AdminInspirationNewsConfigProfileListVO> inspirationNewsConfigProfiles(HttpSession session) {
        CurrentUserIdentity user = userService.currentUserIdentity(session);
        assertAvailable(user);
        return BaseResultFactory.creatSuccessResult(adminService.listInspirationNewsConfigProfilesTyped(user.userId()));
    }

    /**
     * 保存灵感管理资讯选题基础配置草稿。
     *
     * @param form    草稿保存请求
     * @param session 当前 HTTP 会话
     * @return 配置写操作响应
     */
    @Operation(summary = "保存灵感管理资讯选题基础配置草稿")
    @PostMapping("/inspiration/news/config/draft")
    public BaseResult<AdminInspirationNewsConfigActionVO> saveInspirationNewsConfigDraft(
            @RequestBody(required = false) @Valid AdminInspirationNewsConfigProfileForm form,
            HttpSession session
    ) {
        CurrentUserIdentity user = userService.currentUserIdentity(session);
        assertAvailable(user);
        return BaseResultFactory.creatSuccessResult(adminService.saveInspirationNewsConfigDraftTyped(user.userId(), form));
    }

    /**
     * 预览灵感管理资讯选题基础配置影响。
     *
     * @param form    影响预览请求
     * @param session 当前 HTTP 会话
     * @return 配置影响预览响应
     */
    @Operation(summary = "预览灵感管理资讯选题基础配置影响")
    @PostMapping("/inspiration/news/config/impact-preview")
    public BaseResult<AdminInspirationNewsConfigImpactPreviewVO> previewInspirationNewsConfigImpact(
            @RequestBody(required = false) @Valid AdminInspirationNewsConfigProfileForm form,
            HttpSession session
    ) {
        CurrentUserIdentity user = userService.currentUserIdentity(session);
        assertAvailable(user);
        return BaseResultFactory.creatSuccessResult(adminService.previewInspirationNewsConfigImpactTyped(user.userId(), form));
    }

    /**
     * 发布灵感管理资讯选题基础配置草稿。
     *
     * @param profileId 草稿配置版本 ID
     * @param session   当前 HTTP 会话
     * @return 配置写操作响应
     */
    @Operation(summary = "发布灵感管理资讯选题基础配置草稿")
    @PostMapping("/inspiration/news/config/publish")
    public BaseResult<AdminInspirationNewsConfigActionVO> publishInspirationNewsConfigProfile(
            @RequestParam Long profileId,
            HttpSession session
    ) {
        CurrentUserIdentity user = userService.currentUserIdentity(session);
        assertAvailable(user);
        return BaseResultFactory.creatSuccessResult(adminService.publishInspirationNewsConfigProfileTyped(user.userId(), profileId));
    }

    /**
     * 回滚灵感管理资讯选题基础配置。
     *
     * @param form    回滚请求
     * @param session 当前 HTTP 会话
     * @return 配置写操作响应
     */
    @Operation(summary = "回滚灵感管理资讯选题基础配置")
    @PostMapping("/inspiration/news/config/rollback")
    public BaseResult<AdminInspirationNewsConfigActionVO> rollbackInspirationNewsConfigProfile(
            @RequestBody(required = false) @Valid AdminInspirationNewsConfigRollbackForm form,
            HttpSession session
    ) {
        CurrentUserIdentity user = userService.currentUserIdentity(session);
        assertAvailable(user);
        return BaseResultFactory.creatSuccessResult(adminService.rollbackInspirationNewsConfigProfileTyped(user.userId(), form));
    }

    /**
     * 查询灵感管理资讯选题平台下的渠道列表。
     *
     * @param platformKey 平台 key
     * @param status      渠道状态
     * @param region      区域
     * @param collectMode 采集模式
     * @param keyword     搜索关键词
     * @param limit       返回数量
     * @param offset      起始偏移
     * @param session     当前 HTTP 会话
     * @return 资讯渠道列表
     */
    @Operation(summary = "查询灵感管理资讯选题平台下的渠道列表")
    @GetMapping("/inspiration/news/platform-channels")
    public BaseResult<AdminHotspotChannelListVO> inspirationNewsPlatformChannels(
            @RequestParam(required = false) String platformKey,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String region,
            @RequestParam(required = false) String collectMode,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "50") Integer limit,
            @RequestParam(defaultValue = "0") Integer offset,
            HttpSession session
    ) {
        CurrentUserIdentity user = userService.currentUserIdentity(session);
        assertAvailable(user);
        return BaseResultFactory.creatSuccessResult(adminService.listHotspotChannelsTyped(
                user.userId(),
                platformKey,
                status,
                region,
                collectMode,
                keyword,
                limit,
                offset
        ));
    }

    /**
     * 恢复一个需要人工介入的热点渠道，并重新提交采集任务。
     *
     * @param form    渠道恢复请求
     * @param session 当前 HTTP 会话
     * @return 恢复任务提交结果
     */
    @Operation(summary = "恢复热点渠道采集")
    @PostMapping("/inspiration/news/channel/recover")
    public BaseResult<AdminHotspotChannelRecoveryVO> recoverInspirationNewsChannel(
            @RequestBody @Valid AdminHotspotChannelRecoveryForm form,
            HttpSession session
    ) {
        CurrentUserIdentity user = userService.currentUserIdentity(session);
        assertAvailable(user);
        return BaseResultFactory.creatSuccessResult(
                adminService.recoverHotspotChannelTyped(user.userId(), form)
        );
    }

    /**
     * 使用短期失败证据执行完全离线回放。
     *
     * @param form    失败证据回放请求
     * @param session 当前 HTTP 会话
     * @return 离线回放结果
     */
    @Operation(summary = "离线回放热点失败证据")
    @PostMapping("/inspiration/news/channel/failure-replay")
    public BaseResult<AdminHotspotFailureReplayVO> replayInspirationNewsChannelFailure(
            @RequestBody @Valid AdminHotspotFailureReplayForm form,
            HttpSession session
    ) {
        CurrentUserIdentity user = userService.currentUserIdentity(session);
        assertAvailable(user);
        return BaseResultFactory.creatSuccessResult(
                adminService.replayHotspotFailureTyped(user.userId(), form)
        );
    }

    /**
     * 更新热点渠道 Feed 解析策略。
     *
     * @param form    解析策略更新请求
     * @param session 当前 HTTP 会话
     * @return 更新后的解析策略
     */
    @Operation(summary = "更新热点渠道 Feed 解析策略")
    @PostMapping("/inspiration/news/channel/parser-policy")
    public BaseResult<AdminHotspotParserPolicyVO> updateInspirationNewsChannelParserPolicy(
            @RequestBody @Valid AdminHotspotParserPolicyForm form,
            HttpSession session
    ) {
        CurrentUserIdentity user = userService.currentUserIdentity(session);
        assertAvailable(user);
        return BaseResultFactory.creatSuccessResult(
                adminService.updateHotspotParserPolicyTyped(user.userId(), form)
        );
    }

    /**
     * 把热点渠道 Feed 解析策略回退到 ROME。
     *
     * @param form    解析策略回退请求
     * @param session 当前 HTTP 会话
     * @return 回退后的解析策略
     */
    @Operation(summary = "回退热点渠道 Feed 解析策略")
    @PostMapping("/inspiration/news/channel/parser-rollback")
    public BaseResult<AdminHotspotParserPolicyVO> rollbackInspirationNewsChannelParserPolicy(
            @RequestBody @Valid AdminHotspotParserRollbackForm form,
            HttpSession session
    ) {
        CurrentUserIdentity user = userService.currentUserIdentity(session);
        assertAvailable(user);
        return BaseResultFactory.creatSuccessResult(
                adminService.rollbackHotspotParserPolicyTyped(user.userId(), form)
        );
    }

    /**
     * 查询当前应用实例的 Feedparser Worker 配置可用性。
     *
     * @param session 当前 HTTP 会话
     * @return 脱敏运行配置
     */
    @Operation(summary = "查询 Feedparser Worker 配置可用性")
    @GetMapping("/inspiration/news/parser-runtime")
    public BaseResult<AdminHotspotParserRuntimeVO> inspirationNewsParserRuntime(HttpSession session) {
        CurrentUserIdentity user = userService.currentUserIdentity(session);
        assertAvailable(user);
        return BaseResultFactory.creatSuccessResult(
                adminService.hotspotParserRuntimeTyped(user.userId())
        );
    }

    /**
     * 查询后台热点审计明细。
     *
     * @param commandType Command 类型
     * @param status      Command 状态
     * @param keyword     搜索关键词
     * @param limit       返回数量
     * @param offset      起始偏移
     * @param session     当前 HTTP 会话
     * @return 热点审计明细列表
     */
    @Operation(summary = "查询后台热点审计明细")
    @GetMapping("/inspiration/news/audits")
    public BaseResult<AdminHotspotAuditListVO> hotspotAudits(
            @RequestParam(required = false) String commandType,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "20") Integer limit,
            @RequestParam(defaultValue = "0") Integer offset,
            HttpSession session
    ) {
        CurrentUserIdentity user = userService.currentUserIdentity(session);
        assertAvailable(user);
        return BaseResultFactory.creatSuccessResult(adminService.listHotspotAuditsTyped(
                user.userId(),
                commandType,
                status,
                keyword,
                limit,
                offset
        ));
    }

    /**
     * 查询后台热点审计详情。
     *
     * @param commandId Command ID
     * @param session   当前 HTTP 会话
     * @return 热点审计详情
     */
    @Operation(summary = "查询后台热点审计详情")
    @GetMapping("/inspiration/news/audit/detail")
    public BaseResult<AdminHotspotAuditVO> hotspotAuditDetail(
            @RequestParam Long commandId,
            HttpSession session
    ) {
        CurrentUserIdentity user = userService.currentUserIdentity(session);
        assertAvailable(user);
        return BaseResultFactory.creatSuccessResult(adminService.getHotspotAuditDetailTyped(user.userId(), commandId));
    }

    /**
     * 保存后台热点行业人工修正。
     *
     * @param itemId  热点条目 ID
     * @param form    修正请求
     * @param session 当前 HTTP 会话
     * @return 行业修正响应
     */
    @Operation(summary = "保存后台热点行业人工修正")
    @PostMapping("/inspiration/news/items/industry-correction")
    public BaseResult<AdminHotspotIndustryCorrectionVO> correctHotspotItemIndustries(
            @RequestParam Long itemId,
            @RequestBody(required = false) @Valid AdminHotspotIndustryCorrectionForm form,
            HttpSession session
    ) {
        CurrentUserIdentity user = userService.currentUserIdentity(session);
        assertAvailable(user);
        return BaseResultFactory.creatSuccessResult(adminService.correctHotspotItemIndustriesTyped(user.userId(), itemId, form));
    }

    /**
     * 保存队列配置。
     *
     * @param form    保存请求
     * @param session 当前 HTTP 会话
     * @return 后台首页响应
     */
    @Operation(summary = "保存队列配置")
    @PostMapping("/queue-settings")
    public BaseResult<AdminPayloadVO> saveQueueSettings(
            @RequestBody(required = false) @Valid AdminQueueSettingsForm form,
            HttpSession session
    ) {
        CurrentUserIdentity user = userService.currentUserIdentity(session);
        assertAvailable(user);
        return BaseResultFactory.creatSuccessResult(adminService.saveQueueSettingsTyped(user.userId(), form));
    }

    /**
     * 执行后台任务操作。
     *
     * @param form    操作请求
     * @param session 当前 HTTP 会话
     * @return 后台首页响应
     */
    @Operation(summary = "执行后台任务操作")
    @PostMapping("/tasks/requeue")
    public BaseResult<AdminPayloadVO> requeueTasks(
            @RequestBody(required = false) @Valid AdminTaskRequeueForm form,
            HttpSession session
    ) {
        CurrentUserIdentity user = userService.currentUserIdentity(session);
        assertAvailable(user);
        return BaseResultFactory.creatSuccessResult(adminService.requeueTasksTyped(user.userId(), form));
    }

    /**
     * 推送后台队列实时事件。
     *
     * @param session 当前 HTTP 会话
     * @return 管理员 SSE 连接
     */
    @Operation(summary = "推送后台队列实时事件")
    @GetMapping("/events")
    public SseEmitter adminEvents(HttpSession session) {
        CurrentUserIdentity user = userService.currentUserIdentity(session);
        assertAvailable(user);
        return adminService.adminEvents();
    }

    /**
     * 校验后台接口访问状态。
     *
     * @param user 当前用户身份
     */
    private void assertAvailable(CurrentUserIdentity user) {
        if (!"admin".equalsIgnoreCase(user.role())) {
            throw new BusinessException(Code.ACCESS_DENIED);
        }
    }

    private String firstNotBlank(String primary, String fallback) {
        if (primary != null && !primary.trim().isEmpty()) {
            return primary;
        }
        return fallback;
    }

}
