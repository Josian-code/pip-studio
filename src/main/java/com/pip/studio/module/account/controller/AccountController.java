package com.pip.studio.module.account.controller;

import com.pip.studio.module.workspace.service.WorkspaceContextService;
import com.pip.studio.common.result.BaseResult;
import com.pip.studio.common.result.BaseResultFactory;
import com.pip.studio.common.result.PageResponseVO;
import com.pip.studio.common.enums.SocialPlatformStatusEnum;
import com.pip.studio.module.account.model.form.PlatformAccountSaveForm;
import com.pip.studio.module.account.model.form.PlatformAccountSwitchForm;
import com.pip.studio.module.account.model.form.PlatformAccountRecordSaveForm;
import com.pip.studio.module.account.model.form.AccountProfileSaveForm;
import com.pip.studio.module.account.model.vo.PlatformAccountDetailVO;
import com.pip.studio.module.account.model.vo.PlatformAccountListVO;
import com.pip.studio.module.account.model.vo.PlatformAccountSaveVO;
import com.pip.studio.module.account.model.vo.PlatformAccountSwitchVO;
import com.pip.studio.module.account.model.vo.PlatformAccountSummaryVO;
import com.pip.studio.module.account.model.vo.WorkspacePlatformSummaryVO;
import com.pip.studio.module.account.model.vo.PlatformAccountIdentityVO;
import com.pip.studio.module.account.model.vo.AccountProfileSnapshotVO;
import com.pip.studio.module.account.service.PlatformAccountService;
import com.pip.studio.module.account.service.PlatformAccountIdentityService;
import com.pip.studio.module.account.service.AccountProfileService;
import com.pip.studio.module.account.service.WorkspaceCredentialService;
import com.pip.studio.module.account.service.AccountCredentialMaintenanceService;
import com.pip.studio.module.account.service.AccountConnectionService;
import com.pip.studio.module.account.service.AccountCredentialService;
import com.pip.studio.module.account.model.form.AccountCredentialPrepareForm;
import com.pip.studio.module.account.model.form.AccountCredentialExecuteForm;
import com.pip.studio.module.account.model.vo.AccountCredentialConfirmationVO;
import com.pip.studio.module.account.model.form.AccountConnectionPrepareForm;
import com.pip.studio.module.account.model.form.AccountConnectionExecuteForm;
import com.pip.studio.module.account.model.vo.AccountConnectionStateVO;
import com.pip.studio.module.account.model.vo.AccountConnectionActionVO;
import com.pip.studio.module.account.model.form.CredentialMaintenancePrepareForm;
import com.pip.studio.module.account.model.form.CredentialMaintenanceExecuteForm;
import com.pip.studio.module.account.model.vo.PlatformAccountCredentialStateVO;
import com.pip.studio.module.account.model.vo.CredentialMaintenanceConfirmationVO;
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
import org.springframework.web.multipart.MultipartFile;

/**
 * 平台账号接口。
 */
@Tag(name = "平台账号", description = "Workspace 内平台账号接口")
@RestController
@RequestMapping("/account")
@RequiredArgsConstructor
public class AccountController {

    private final WorkspaceContextService workspaceContextService;
    private final PlatformAccountService platformAccountService;
    private final PlatformAccountIdentityService identityService;
    private final AccountProfileService profileService;
    private final com.pip.studio.module.account.service.AccountContentDefaultsService contentDefaultsService;
    private final com.pip.studio.module.account.service.AccountScenePreferenceService scenePreferenceService;
    private final WorkspaceCredentialService credentialService;
    private final AccountCredentialMaintenanceService credentialMaintenanceService;
    private final AccountConnectionService connectionService;
    private final AccountCredentialService accountCredentialService;
    private final com.pip.studio.module.account.service.AccountConnectionBindingService connectionBindings;
    private final com.pip.studio.module.account.service.AccountConnectionParametersService connectionParameters;
    private final com.pip.studio.module.account.service.PlatformAccountAvatarService avatarService;

    /** 新增表单先读平台定义，不为预览表单创建空账号。 */
    @GetMapping("/platform/setup")
    @Operation(summary = "读取新增账号所需的平台参数和创作默认")
    public BaseResult<com.pip.studio.module.account.model.vo.PlatformAccountSetupVO> accountSetup(
            @RequestParam Long workspaceId, @RequestParam String platformKey, HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, CacheControl.noStore().getHeaderValue());
        return BaseResultFactory.creatSuccessResult(com.pip.studio.module.account.model.vo.PlatformAccountSetupVO.from(
                connectionParameters.setup(workspaceContextService.resolveCurrent(workspaceId, "web"), platformKey)));
    }

    /** 只读返回有类型参数与存储标志，不解密或调用平台。 */
    @GetMapping("/connection/parameters")
    @Operation(summary = "读取账号对接参数定义和无秘密配置")
    public BaseResult<com.pip.studio.module.account.model.vo.AccountConnectionParametersVO> connectionParameters(
            @RequestParam Long workspaceId, @RequestParam Long accountId, HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, CacheControl.noStore().getHeaderValue());
        return BaseResultFactory.creatSuccessResult(com.pip.studio.module.account.model.vo.AccountConnectionParametersVO.from(
                connectionParameters.detail(workspaceContextService.resolveCurrent(workspaceId, "web"), accountId)));
    }

    /** 创建无秘密的参数保存确认；实际值在执行阶段进入加密 Owner。 */
    @PostMapping("/connection/parameters/prepare")
    @Operation(summary = "准备账号参数保存确认，不包含秘密")
    public BaseResult<com.pip.studio.module.account.model.vo.AccountParametersConfirmationVO> prepareParameters(
            @Valid @RequestBody com.pip.studio.module.account.model.form.AccountParametersPrepareForm form,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, CacheControl.noStore().getHeaderValue());
        return BaseResultFactory.creatSuccessResult(com.pip.studio.module.account.model.vo.AccountParametersConfirmationVO.from(
                connectionParameters.prepare(workspaceContextService.resolveCurrent(form.workspaceId(), "web"), form)));
    }

    /** 执行已确认的参数保存；不执行授权、扫码、连接检测或发送。 */
    @PostMapping("/connection/parameters/execute")
    @Operation(summary = "确认后加密保存账号对接参数")
    public BaseResult<com.pip.studio.module.account.model.vo.AccountConnectionParametersVO> executeParameters(
            @Valid @RequestBody com.pip.studio.module.account.model.form.AccountParametersExecuteForm form,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, CacheControl.noStore().getHeaderValue());
        return BaseResultFactory.creatSuccessResult(com.pip.studio.module.account.model.vo.AccountConnectionParametersVO.from(
                connectionParameters.execute(workspaceContextService.resolveCurrent(form.workspaceId(), "web"), form)));
    }

    /** 只读恢复原意图；未观察到不证明原请求未执行。 */
    @GetMapping("/connection/parameters/recovery")
    @Operation(summary = "恢复本人原参数配置确认")
    public BaseResult<com.pip.studio.module.account.model.vo.AccountParametersRecoveryVO> parametersRecovery(
            @RequestParam Long workspaceId, @RequestParam String idempotencyKey, HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, CacheControl.noStore().getHeaderValue());
        var original = connectionParameters.recover(workspaceContextService.resolveCurrent(workspaceId, "web"), idempotencyKey);
        return BaseResultFactory.creatSuccessResult(new com.pip.studio.module.account.model.vo.AccountParametersRecoveryVO(
                original != null, original == null ? null : com.pip.studio.module.account.model.vo.AccountParametersConfirmationVO.from(original)));
    }

    /** 独立读取当前已实现消费者的场景默认值，不读取秘密或触发外部检查。 */
    @Operation(summary = "读取账号场景默认值")
    @GetMapping("/scenePreference/detail")
    public BaseResult<com.pip.studio.module.account.model.vo.AccountScenePreferenceVO> scenePreference(
            @RequestParam("workspaceId") Long workspaceId, @RequestParam("accountId") Long accountId) {
        return BaseResultFactory.creatSuccessResult(scenePreferenceService.snapshot(
                workspaceContextService.resolveCurrent(workspaceId, "web"), accountId));
    }

    /** 普通偏好独立保存，不修改画像、连接或历史已确认包。 */
    @Operation(summary = "保存账号场景默认值")
    @PostMapping("/scenePreference/save")
    public BaseResult<com.pip.studio.module.account.model.vo.AccountScenePreferenceVO> saveScenePreference(
            @Valid @RequestBody com.pip.studio.module.account.model.form.AccountScenePreferenceSaveForm form) {
        return BaseResultFactory.creatSuccessResult(scenePreferenceService.save(
                workspaceContextService.resolveCurrent(form.workspaceId(), "web"), form));
    }

    /** 分页查询有权账号的生效连接证据，不调用供应商或读取秘密。 */
    @Operation(summary = "查询账号连接方案")
    @GetMapping("/connection/options")
    public BaseResult<PageResponseVO<com.pip.studio.module.account.model.vo.AccountConnectionOptionVO>> connectionOptions(
            @Parameter(description = "明确空间 ID") @RequestParam("workspaceId") Long workspaceId,
            @Parameter(description = "明确账号 ID") @RequestParam("accountId") Long accountId,
            @Parameter(description = "页码，从 1 开始") @RequestParam(value = "page", defaultValue = "1") int page,
            @Parameter(description = "每页最多 50 条") @RequestParam(value = "size", defaultValue = "20") int size) {
        var result = connectionBindings.options(workspaceContextService.resolveCurrent(workspaceId, "web"), accountId, page, size);
        return BaseResultFactory.creatSuccessResult(new PageResponseVO<>(result.getRecords().stream()
                .map(com.pip.studio.module.account.model.vo.AccountConnectionOptionVO::from).toList(), result.getTotalCount()));
    }

    /** 准备向明确身份配置秘密的确认，不接收秘密、不调用平台。 */
    @Operation(summary = "准备账号凭据配置")
    @PostMapping("/credential/prepare")
    public BaseResult<AccountCredentialConfirmationVO> prepareCredential(@Valid @RequestBody AccountCredentialPrepareForm form) {
        return BaseResultFactory.creatSuccessResult(AccountCredentialConfirmationVO.from(accountCredentialService.prepare(
                workspaceContextService.resolveCurrent(form.workspaceId(), "web"), form)));
    }

    /** 原幂等键只读恢复，不重新配置或延长确认期限。 */
    @Operation(summary = "恢复账号凭据配置意图")
    @GetMapping("/credential/recovery")
    public BaseResult<com.pip.studio.module.account.model.vo.AccountCredentialRecoveryVO> credentialRecovery(
            @Parameter(description = "明确空间 ID") @RequestParam("workspaceId") Long workspaceId,
            @Parameter(description = "本人原准备键") @RequestParam("idempotencyKey") String idempotencyKey) {
        var result = accountCredentialService.recover(workspaceContextService.resolveCurrent(workspaceId, "web"), idempotencyKey);
        return BaseResultFactory.creatSuccessResult(new com.pip.studio.module.account.model.vo.AccountCredentialRecoveryVO(
                result != null, result == null ? null : AccountCredentialConfirmationVO.from(result)));
    }

    /** 原连接意图只读恢复，不创建或重启 Job。 */
    @Operation(summary = "恢复账号连接意图")
    @GetMapping("/connection/recovery")
    public BaseResult<com.pip.studio.module.account.model.vo.AccountConnectionRecoveryVO> connectionRecovery(
            @Parameter(description = "明确空间 ID") @RequestParam("workspaceId") Long workspaceId,
            @Parameter(description = "本人原准备键") @RequestParam("idempotencyKey") String idempotencyKey) {
        var result = connectionService.recover(workspaceContextService.resolveCurrent(workspaceId, "web"), idempotencyKey);
        return BaseResultFactory.creatSuccessResult(new com.pip.studio.module.account.model.vo.AccountConnectionRecoveryVO(
                result != null, result == null ? null : AccountConnectionActionVO.from(result)));
    }

    /** 秘密仅在本次请求内使用；确认后的同步写入不会自动校验或授权。 */
    @Operation(summary = "执行已确认的账号凭据配置")
    @PostMapping("/credential/execute")
    public BaseResult<PlatformAccountCredentialStateVO> executeCredential(@Valid @RequestBody AccountCredentialExecuteForm form) {
        return BaseResultFactory.creatSuccessResult(PlatformAccountCredentialStateVO.from(accountCredentialService.execute(
                workspaceContextService.resolveCurrent(form.workspaceId(), "web"), form)));
    }

    /** 只读凭据证据和连接协议部署状态，不获取 Token、不刷新、不推导发布权限。 */
    @Operation(summary = "查询账号连接状态")
    @GetMapping("/connection/state")
    public BaseResult<AccountConnectionStateVO> connectionState(
            @Parameter(description = "明确空间 ID") @RequestParam("workspaceId") Long workspaceId,
            @Parameter(description = "明确账号 ID") @RequestParam("accountId") Long accountId) {
        return BaseResultFactory.creatSuccessResult(AccountConnectionStateVO.from(connectionService.state(
                workspaceContextService.resolveCurrent(workspaceId, "web"), accountId)));
    }

    /** 冻结目标、操作和读取时版本；用户须再通过 execution 的确认接口明确确认。 */
    @Operation(summary = "准备账号连接检查或本地断开")
    @PostMapping("/connection/prepare")
    public BaseResult<AccountConnectionActionVO> prepareConnection(@Valid @RequestBody AccountConnectionPrepareForm form) {
        return BaseResultFactory.creatSuccessResult(AccountConnectionActionVO.from(connectionService.prepare(
                workspaceContextService.resolveCurrent(form.workspaceId(), "web"), form)));
    }

    /** 验证/刷新创建后台 Job，本地断开同步完成；此接口不会替用户自动确认。 */
    @Operation(summary = "提交已确认的账号连接动作")
    @PostMapping("/connection/execute")
    public BaseResult<AccountConnectionActionVO> executeConnection(@Valid @RequestBody AccountConnectionExecuteForm form) {
        return BaseResultFactory.creatSuccessResult(AccountConnectionActionVO.from(connectionService.submit(
                workspaceContextService.resolveCurrent(form.workspaceId(), "web"), form.commandId())));
    }

    /** 只读取存储状态，不读取秘密列，不进行平台验证或隐式迁移。 */
    @Operation(summary = "查询账号凭据存储状态")
    @GetMapping("/credential/state")
    public BaseResult<PlatformAccountCredentialStateVO> credentialState(
            @Parameter(description = "明确空间 ID") @RequestParam("workspaceId") Long workspaceId,
            @Parameter(description = "明确账号 ID") @RequestParam("accountId") Long accountId) {
        return BaseResultFactory.creatSuccessResult(PlatformAccountCredentialStateVO.from(credentialService.state(
                workspaceContextService.resolveCurrent(workspaceId, "web"), accountId)));
    }

    /** 准备人工确认；只冻结版本，不读取或修改秘密，不更换外部平台密钥。 */
    @Operation(summary = "准备凭据加密迁移或存储密钥轮换")
    @PostMapping("/credential/maintenance/prepare")
    public BaseResult<CredentialMaintenanceConfirmationVO> prepareCredentialMaintenance(
            @Valid @RequestBody CredentialMaintenancePrepareForm form) {
        return BaseResultFactory.creatSuccessResult(CredentialMaintenanceConfirmationVO.from(credentialMaintenanceService.prepare(
                workspaceContextService.resolveCurrent(form.workspaceId(), "web"), form)));
    }

    /** 只执行已通过 Command 人工确认且版本未变化的维护动作。 */
    @Operation(summary = "执行已确认的凭据存储维护")
    @PostMapping("/credential/maintenance/execute")
    public BaseResult<PlatformAccountCredentialStateVO> executeCredentialMaintenance(
            @Valid @RequestBody CredentialMaintenanceExecuteForm form) {
        return BaseResultFactory.creatSuccessResult(PlatformAccountCredentialStateVO.from(credentialMaintenanceService.execute(
                workspaceContextService.resolveCurrent(form.workspaceId(), "web"), form.commandId())));
    }

    /** 读取指定空间与账号的身份、连接状态及版本，不取激活账号兜底。 */
    @Operation(summary = "查询通用平台账号详情")
    @GetMapping("/record/detail")
    public BaseResult<PlatformAccountIdentityVO> recordDetail(
            @Parameter(description = "明确空间 ID") @RequestParam("workspaceId") Long workspaceId,
            @Parameter(description = "明确账号 ID") @RequestParam("accountId") Long accountId) {
        return BaseResultFactory.creatSuccessResult(PlatformAccountIdentityVO.from(identityService.snapshot(
                workspaceContextService.resolveCurrent(workspaceId, "web"), accountId)));
    }

    /** 保存账号普通资料，不接收秘密或用户伪造的授权状态。 */
    @Operation(summary = "保存通用平台账号记录")
    @PostMapping("/record/save")
    public BaseResult<PlatformAccountIdentityVO> saveRecord(@Valid @RequestBody PlatformAccountRecordSaveForm form) {
        return BaseResultFactory.creatSuccessResult(PlatformAccountIdentityVO.from(identityService.saveRecord(
                workspaceContextService.resolveCurrent(form.workspaceId(), "web"), form)));
    }

    /** 上传账号头像草稿，返回地址；普通资料保存时才把地址写入账号元数据。 */
    @Operation(summary = "上传通用平台账号头像")
    @PostMapping(value = "/record/avatar/upload", consumes = "multipart/form-data")
    public BaseResult<String> uploadAvatar(@RequestParam Long workspaceId, @RequestParam Long accountId,
            @RequestParam MultipartFile file, HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, CacheControl.noStore().getHeaderValue());
        return BaseResultFactory.creatSuccessResult(avatarService.upload(
                workspaceContextService.resolveCurrent(workspaceId, "web"), accountId, file));
    }

    /** 读取完整长期画像和当前身份版本；没有画像不会自动新增。 */
    @Operation(summary = "查询账号画像快照")
    @GetMapping("/profile/detail")
    public BaseResult<AccountProfileSnapshotVO> profileDetail(
            @Parameter(description = "明确空间 ID") @RequestParam("workspaceId") Long workspaceId,
            @Parameter(description = "明确账号 ID") @RequestParam("accountId") Long accountId) {
        return BaseResultFactory.creatSuccessResult(AccountProfileSnapshotVO.from(profileService.snapshot(
                workspaceContextService.resolveCurrent(workspaceId, "web"), accountId)));
    }

    /** 通过独立动作保存长期画像，本次创作约束不得隐式写回。 */
    @Operation(summary = "按版本保存账号长期画像")
    @PostMapping("/profile/save")
    public BaseResult<AccountProfileSnapshotVO> saveProfile(@Valid @RequestBody AccountProfileSaveForm form) {
        return BaseResultFactory.creatSuccessResult(AccountProfileSnapshotVO.from(profileService.save(
                workspaceContextService.resolveCurrent(form.workspaceId(), "web"), form)));
    }

    /** 局部保存各形式创作默认，保留账号画像与连接配置。 */
    @Operation(summary = "按版本保存账号创作默认")
    @PostMapping("/profile/defaults/save")
    public BaseResult<AccountProfileSnapshotVO> saveContentDefaults(
            @Valid @RequestBody com.pip.studio.module.account.model.form.AccountContentDefaultsSaveForm form) {
        return BaseResultFactory.creatSuccessResult(AccountProfileSnapshotVO.from(contentDefaultsService.save(
                workspaceContextService.resolveCurrent(form.workspaceId(), "web"), form)));
    }

    /**
     * 查询当前 Workspace 下平台账号列表。
     *
     * @param workspaceId 工作空间 ID，省略时只读解析已有默认空间
     * @return 平台账号列表响应
     */
    @Operation(summary = "查询平台账号列表")
    @GetMapping("/list")
    public BaseResult<PlatformAccountListVO> list(@RequestParam(name = "workspaceId", required = false) Long workspaceId) {
        return BaseResultFactory.creatSuccessResult(platformAccountService.listAccountsForContext(
                workspaceContextService.resolveCurrent(workspaceId, "web")));
    }

    /** 分页查询显式空间账号摘要，不改变旧激活偏好。 */
    @Operation(summary = "分页查询平台账号摘要", description = "数据库分页，不返回凭据或完整画像；连接状态不代表发送资格")
    @GetMapping("/page")
    public BaseResult<PageResponseVO<PlatformAccountSummaryVO>> page(
            @Parameter(description = "工作空间 ID，必须显式选择") @RequestParam("workspaceId") Long workspaceId,
            @Parameter(description = "可选发布平台键") @RequestParam(name = "platformKey", required = false) String platformKey,
            @Parameter(description = "账号名或记录身份关键字，最多 100 字符") @RequestParam(name = "query", required = false) String query,
            @Parameter(description = "领域精确值，最多 128 字符") @RequestParam(name = "domain", required = false) String domain,
            @Parameter(description = "受众关键字，最多 100 字符") @RequestParam(name = "audience", required = false) String audience,
            @Parameter(description = "已存储连接状态，不代表实时授权") @RequestParam(name = "authStatus", required = false) String authStatus,
            @Parameter(description = "页码，从 1 开始，默认 1") @RequestParam(name = "page", required = false) Integer page,
            @Parameter(description = "每页 1 至 100，默认 20") @RequestParam(name = "size", required = false) Integer size
    ) {
        var result = platformAccountService.pageForContext(workspaceContextService.resolveCurrent(workspaceId, "web"),
                platformKey, query, domain, audience, authStatus, page, size);
        return BaseResultFactory.creatSuccessResult(new PageResponseVO<>(
                result.getRecords().stream().map(PlatformAccountSummaryVO::from).toList(), result.getTotalCount()));
    }

    /** 分页查询统一平台目录及当前空间的账号数量，不加载规则正文。 */
    @Operation(summary = "分页查询我的社交媒体平台", description = "默认仅返回本空间已有账号的平台；停用平台的历史账号仍可查询")
    @GetMapping("/platform/page")
    public BaseResult<PageResponseVO<WorkspacePlatformSummaryVO>> platformPage(
            @Parameter(description = "工作空间 ID，必须显式选择") @RequestParam("workspaceId") Long workspaceId,
            @Parameter(description = "可选精确平台键，最多 64 字符") @RequestParam(name = "platformKey", required = false) String platformKey,
            @Parameter(description = "名称或平台键关键字，最多 100 字符") @RequestParam(name = "query", required = false) String query,
            @Parameter(description = "是否仅查询本空间已有账号的平台，默认 true") @RequestParam(name = "onlyMine", defaultValue = "true") boolean onlyMine,
            @Parameter(description = "可选平台目录状态 active/disabled") @RequestParam(name = "status", required = false) SocialPlatformStatusEnum status,
            @Parameter(description = "页码，从 1 开始，默认 1") @RequestParam(name = "page", required = false) Integer page,
            @Parameter(description = "每页 1 至 100，默认 20") @RequestParam(name = "size", required = false) Integer size
    ) {
        var result = platformAccountService.platformPageForContext(
                workspaceContextService.resolveCurrent(workspaceId, "web"), platformKey, query, onlyMine, status, page, size);
        return BaseResultFactory.creatSuccessResult(new PageResponseVO<>(
                result.getRecords().stream().map(WorkspacePlatformSummaryVO::from).toList(), result.getTotalCount()));
    }

    /**
     * 查询平台账号详情。
     *
     * @param accountId   平台账号 ID
     * @param workspaceId 工作空间 ID，按当前有效成员关系校验
     * @param mode        表单模式
     * @return 平台账号详情响应
     */
    @Operation(summary = "查询平台账号详情")
    @GetMapping("/detail")
    public BaseResult<PlatformAccountDetailVO> detail(
            @RequestParam(name = "accountId", required = false) Long accountId,
            @RequestParam(name = "workspaceId", required = false) Long workspaceId,
            @RequestParam(name = "mode", required = false, defaultValue = "") String mode
    ) {
        return BaseResultFactory.creatSuccessResult(platformAccountService.detailForContext(
                workspaceContextService.resolveCurrent(workspaceId, "web"), accountId, mode));
    }

    /**
     * 保存平台账号配置。
     *
     * @param request 保存请求
     * @return 保存结果
     */
    @Operation(summary = "保存平台账号配置")
    @PostMapping("/save")
    public BaseResult<PlatformAccountSaveVO> save(@RequestBody(required = false) @Valid PlatformAccountSaveForm request) {
        return BaseResultFactory.creatSuccessResult(platformAccountService.saveForContext(
                workspaceContextService.resolveCurrent(request == null ? null : request.getWorkspaceId(), "web"), request));
    }

    /**
     * 删除平台账号配置。
     *
     * @param accountId 平台账号 ID
     * @param workspaceId 空间 ID，省略时只读解析已有默认空间
     * @return 删除结果
     */
    @Operation(summary = "删除平台账号配置")
    @PostMapping("/delete")
    public BaseResult<?> delete(@RequestParam(name = "accountId", required = false) Long accountId,
                               @RequestParam(name = "workspaceId", required = false) Long workspaceId) {
        platformAccountService.deleteForContext(workspaceContextService.resolveCurrent(workspaceId, "web"), accountId);
        return BaseResultFactory.creatEmptySuccessResult();
    }

    /**
     * 切换当前平台账号。
     *
     * @param form 切换请求
     * @return 当前平台账号响应
     */
    @Operation(summary = "切换当前平台账号")
    @PostMapping("/switchActive")
    public BaseResult<PlatformAccountSwitchVO> switchActive(@RequestBody(required = false) PlatformAccountSwitchForm form) {
        return BaseResultFactory.creatSuccessResult(platformAccountService.switchActive(form));
    }

    @PostMapping("/default/save")
    public BaseResult<com.pip.studio.module.account.model.vo.WorkspaceDefaultAccountVO> saveWorkspaceDefault(
            @RequestBody @Valid com.pip.studio.module.account.model.form.WorkspaceDefaultAccountSaveForm form) {
        return BaseResultFactory.creatSuccessResult(platformAccountService.saveWorkspaceDefault(
                workspaceContextService.resolveCurrent(form.workspaceId(), "web"), form));
    }

    @PostMapping("/record/delete")
    public BaseResult<?> deleteRecord(@RequestBody @Valid com.pip.studio.module.account.model.form.PlatformAccountRecordDeleteForm form) {
        platformAccountService.deleteRecord(workspaceContextService.resolveCurrent(form.workspaceId(), "web"), form);
        return BaseResultFactory.creatEmptySuccessResult();
    }
}
