package com.pip.studio.common.code;


import com.pip.studio.common.exception.BusinessException;
import lombok.AllArgsConstructor;

/**
 * 业务错误码定义。
 * <p>
 * 除成功响应外，错误码为 5 位数字：前 2 位表示 v1.1 目标模块，后 3 位表示模块内错误序号。
 * </p>
 * <pre>
 * 10 common       通用基础错误
 * 11 user         用户、登录和资料
 * 12 workspace    工作空间、成员和权限上下文
 * 13 account      平台账号和账号配置
 * 14 inspiration  热点、灵感和选题
 * 15 content      内容、文章、AIGC 质量和贴图内容
 * 16 material     素材、媒体、模板和风格资产
 * 17 publish      发布包、发布尝试和发布准备
 * 18 operation    工作台、运营上下文、指标和复盘
 * 19 agent        助手、会话和对话入口
 * 20 ai           模型配置、模型调用和图片生成
 * 21 tool         工具、Skill 和工具执行
 * 22 execution    Command、Job、任务事件和任务产物
 * 23 billing      额度、用量和成本
 * 24 notification 通知
 * 25 audit        审计
 * 26 admin        后台管理和运维视图
 * 27 external     第三方 API、SDK 和协议适配
 * </pre>
 */
@AllArgsConstructor
public enum Code implements BaseCode {
    /**
     * 成功响应。
     */
    SUCCESS(200, "成功"),

    /**
     * 10:通用。
     */
    ERROR(10001, "未知错误"),
    ACCESS_DENIED(10002, "权限拒绝"),
    DB_EXCEPTION(10003, "数据库异常"),
    REST_CALL_FAILED(10004, "rest调用失败"),
    PARAM_VERIFY_FAILED(10005, "参数校验失败"),
    SERVER_CONNECT_FAIL(10006, "连接失败"),
    STATUS_ERROR(10007, "数据状态不正确"),
    NOT_OPERATE_OTHERS(10008, "禁止操作别人的数据"),
    NEED_TYPE(10009,"必须指定查询公开或私有"),
    XSS_SQL_INJECTION(10010,"检测到恶意脚本或非法注入行为"),
    METHOD_NOT_SUPPORTED(10011, "请求方法不支持"),
    REQUEST_BODY_INVALID(10012, "请求参数格式错误"),
    RESOURCE_NOT_FOUND(10013, "资源不存在"),
    FILE_UPLOAD_INVALID(10014, "文件上传校验失败"),

    /**
     * 11:user 用户、登录和资料。
     */
    NOT_LOGIN(11001, "未登录或登录已过期，请重新登录"),
    USER_NOT_FOUND(11002, "用户不存在"),
    USER_PROFILE_INVALID(11003, "用户资料参数不完整"),
    USERNAME_EXISTS(11004, "账号已存在"),
    LOGIN_PARAM_INVALID(11006, "账号和密码不能为空"),
    LOGIN_FAILED(11007, "账号或密码不正确"),
    ADMIN_SELF_REGISTER_FORBIDDEN(11008, "管理员账号不能自助注册"),
    REGISTER_PARAM_INVALID(11009, "账号需 3-64 位且不含空格，密码需 8-32 位并包含大小写字母、数字和特殊符号"),
    USER_ACCOUNT_ACTION_INVALID(11010, "账户操作参数不完整"),

    /**
     * 13:account 平台账号和账号配置。
     */
    ACCOUNT_NOT_BOUND(13001, "请先绑定公众号"),
    ACCOUNT_NOT_FOUND(13002, "公众号不存在"),
    ACCOUNT_CONFIG_INVALID(13003, "公众号配置不完整"),

    /**
     * 14:inspiration 热点、灵感和选题。
     */
    HOTSPOT_NOT_FOUND(14001, "暂无可用热点"),
    HOTSPOT_REFRESH_FAILED(14002, "热点刷新失败"),
    HOTSPOT_SOURCE_REQUEST_FAILED(14003, "热点来源请求失败"),
    HOTSPOT_SOURCE_PARSE_FAILED(14004, "热点来源解析失败"),
    HOTSPOT_SOURCE_EMPTY_RESULT(14005, "热点来源没有返回可用数据"),
    HOTSPOT_EXPANSION_NOT_FOUND(14006, "热点拓展记录不存在"),
    HOTSPOT_EXPANSION_INVALID(14007, "热点拓展参数不完整"),
    HOTSPOT_RATE_LIMITED(14008, "热点操作过于频繁，请稍后再试"),
    HOTSPOT_URL_BLOCKED(14009, "热点链接不允许访问"),
    HOTSPOT_URL_REDIRECT_BLOCKED(14010, "热点链接重定向目标不允许访问"),
    HOTSPOT_ARTICLE_TOO_LARGE(14011, "热点原文内容过大"),
    HOTSPOT_ARTICLE_CONTENT_TYPE_UNSUPPORTED(14012, "热点原文内容类型不支持"),
    HOTSPOT_ARTICLE_FETCH_FAILED(14013, "热点原文抓取失败"),
    HOTSPOT_EXPANSION_SESSION_EXPIRED(14014, "热点发散会话已过期"),
    HOTSPOT_QUOTA_NOT_ENOUGH(14015, "热点发散额度不足"),
    HOTSPOT_SOURCE_RESTRICTED(14016, "热点来源处于受限状态"),
    HOTSPOT_SUBSCRIPTION_PROVIDER_UNAVAILABLE(14017, "RSS 模板服务暂未配置，请联系管理员"),
    INSPIRATION_OPML_INVALID(14018, "OPML 文件不可用"),
    INSPIRATION_OPML_PREVIEW_EXPIRED(14019, "OPML 预览已过期，请重新上传"),
    INSPIRATION_HTML_RECIPE_INVALID(14020, "网页转 RSS 配置不可用"),
    INSP_ADMIN_FORBIDDEN(14021, "无权访问灵感资讯选题后台"),
    INSP_RESOURCE_NOT_FOUND(14022, "灵感平台或渠道不存在"),
    INSP_INVALID_ARGUMENT(14023, "灵感后台请求参数不合法"),
    INSP_DUPLICATE_IDENTITY(14024, "平台、渠道或来源身份已存在"),
    INSP_SCOPE_PROTECTED(14025, "来源作用域受保护"),
    INSP_STATE_NOT_ALLOWED(14026, "当前状态不允许执行该操作"),
    INSP_VERSION_CONFLICT(14027, "数据已被其他管理员修改，请重新加载"),
    INSP_PREVIEW_EXPIRED(14028, "影响预览已过期或数据已变化，请重新预览"),
    INSP_IDEMPOTENCY_REPLAY(14029, "该灵感后台任务已受理"),
    INSP_JOB_NOT_ACCEPTED(14030, "灵感后台任务未完整受理"),
    INSP_EXTERNAL_VALIDATION_FAILED(14031, "渠道联网验证失败"),
    INSP_DATA_UNAVAILABLE(14032, "当前没有可读的权威数据"),
    INSP_ACTION_NOT_SUPPORTED(14033, "当前渠道不支持该后台操作"),
    INSP_BATCH_LIMIT_EXCEEDED(14034, "批量操作命中范围超过限制"),
    INSP_JOB_CANCELLED(14035, "后台任务已取消"),
    INSPIRATION_SOURCE_CREATION_DISABLED(14036, "管理员已暂停新增渠道"),

    /**
     * 15:content 内容、文章、AIGC 质量和贴图内容。
     */
    CONTENT_ITEM_NOT_FOUND(15001, "内容资产不存在"),
    CONTENT_BODY_INVALID(15002, "内容正文参数不完整"),
    ARTICLE_NOT_FOUND(15011, "文章不存在"),
    ARTICLE_GENERATION_PARAM_INVALID(15012, "文章生成参数不完整"),
    ARTICLE_GENERATION_FAILED(15013, "文章生成失败"),
    ARTICLE_MODEL_OUTPUT_INVALID(15014, "正文模型返回内容不可发布"),
    ARTICLE_SOURCE_READ_FAILED(15015, "文章素材读取失败"),
    AIGC_DETECTION_FAILED(15021, "AI 味检测失败"),
    AIGC_MODEL_OUTPUT_INVALID(15022, "AI 味检测模型输出不可解析"),
    AIGC_REWRITE_FAILED(15023, "AI 味改写失败"),
    STICKER_PARAM_INVALID(15031, "公众号贴图参数不完整"),
    STICKER_PLAN_FAILED(15032, "公众号贴图规划失败"),
    STICKER_IMAGE_COUNT_INVALID(15033, "公众号贴图图片数量不合法"),
    STICKER_IMAGE_GENERATION_FAILED(15034, "公众号贴图图片生成失败"),

    /**
     * 16:material 素材、媒体、模板和风格资产。
     */
    MEDIA_ASSET_INVALID(16001, "媒体资产参数不完整"),
    MEDIA_FILE_INVALID(16002, "媒体文件不可用"),
    STYLE_CONFIG_INVALID(16003, "样式配置参数不完整"),
    TEMPLATE_NOT_FOUND(16011, "模板不存在"),
    TEMPLATE_PARAM_INVALID(16012, "模板参数不完整"),
    TEMPLATE_FILE_INVALID(16013, "模板文件校验失败"),
    TEMPLATE_FETCH_FAILED(16014, "模板抓取失败"),
    TEMPLATE_ASSET_EXTRACTION_FAILED(16015, "模板资产提取失败"),
    TEMPLATE_ASSET_SAVE_FAILED(16016, "模板资产保存失败"),
    ARTICLE_COVER_GENERATION_FAILED(16021, "文章封面生成失败"),
    ARTICLE_INLINE_IMAGE_FAILED(16022, "正文配图生成失败"),
    OBJECT_STORAGE_UPLOAD_FAILED(16023, "对象存储上传失败"),
    OBJECT_STORAGE_READ_FAILED(16024, "对象存储读取失败"),
    OBJECT_STORAGE_DELETE_FAILED(16025, "对象存储删除失败"),
    FILE_MULTIPART_INVALID(16026, "文件分片上传参数不完整"),
    FILE_MULTIPART_COMPLETE_FAILED(16027, "文件分片合并失败"),

    /**
     * 17:publish 发布包、发布尝试和发布准备。
     */
    PUBLISH_PACKAGE_NOT_FOUND(17001, "发布包不存在"),
    PUBLISH_ATTEMPT_INVALID(17002, "发布尝试参数不完整"),
    ARTICLE_PUBLISH_PARAM_INVALID(17003, "文章发布参数不完整"),
    STICKER_PUBLISH_FAILED(17004, "公众号贴图发送失败"),

    /**
     * 18:operation 工作台、运营上下文、指标和复盘。
     */
    DASHBOARD_QUERY_FAILED(18001, "工作台数据查询失败"),
    OPERATING_BRIEF_NOT_FOUND(18011, "运营上下文快照不存在"),
    OPERATING_BRIEF_INVALID(18012, "运营上下文参数不完整"),
    OPERATION_RECORD_NOT_FOUND(18013, "运营记录不存在"),
    METRIC_SOURCE_NOT_FOUND(18021, "指标来源不存在"),
    ATTRIBUTION_LINK_NOT_FOUND(18022, "归因链路不存在"),
    REVIEW_INSIGHT_NOT_FOUND(18031, "复盘洞察不存在"),

    /**
     * 19:agent 助手、会话和对话入口。
     */
    ASSISTANT_PARAM_INVALID(19001, "助手请求参数不完整"),
    ASSISTANT_STREAM_FAILED(19002, "助手输出失败"),

    /**
     * 20:ai 模型配置、模型调用和图片生成。
     */
    TEXT_MODEL_CONFIG_INVALID(20001, "文本模型配置不完整"),
    TEXT_MODEL_NO_CONTENT(20002, "文本模型没有返回可用内容"),
    IMAGE_MODEL_CONFIG_INVALID(20003, "图片模型配置不完整"),
    IMAGE_MODEL_PROVIDER_UNSUPPORTED(20004, "图片模型协议不支持"),
    IMAGE_MODEL_OUTPUT_INVALID(20005, "图片模型输出不可用"),
    IMAGE_MODEL_REQUEST_FAILED(20006, "图片模型请求失败"),
    IMAGE_DOWNLOAD_FAILED(20007, "图片下载失败"),
    TEXT_MODEL_REQUEST_FAILED(20008, "文本模型请求失败"),
    MODEL_CATALOG_AUTH_FAILED(20009, "模型列表获取失败：API Key 无效或无权限"),
    MODEL_CATALOG_ENDPOINT_UNAVAILABLE(20010, "模型列表获取失败：供应商未开放模型列表接口或请求地址不正确"),
    MODEL_CATALOG_TIMEOUT(20011, "模型列表获取超时"),
    MODEL_CATALOG_PARSE_FAILED(20012, "模型列表返回不可解析"),
    MODEL_CATALOG_REQUEST_FAILED(20013, "模型列表获取失败"),
    MODEL_CATALOG_URL_INVALID(20014, "模型列表获取失败：请求地址必须以 http:// 或 https:// 开头"),

    /**
     * 22:execution Command、Job、任务事件和任务产物。
     */
    COMMAND_NOT_FOUND(22001, "Command 不存在"),
    COMMAND_STATUS_INVALID(22002, "Command 状态不正确"),
    JOB_NOT_FOUND(22011, "Job 不存在"),
    JOB_EVENT_INVALID(22012, "Job 事件参数不完整"),
    JOB_ARTIFACT_INVALID(22013, "Job 产物参数不完整"),
    TASK_NOT_FOUND(22021, "任务不存在"),
    TASK_STATUS_INVALID(22022, "任务状态不正确"),
    TASK_RETRY_FAILED(22023, "任务重试失败"),
    SCHEDULED_TASK_INVALID(22024, "定时任务配置不可用"),
    TASK_EXECUTION_TIMEOUT(22025, "任务执行超时"),

    /**
     * 26:admin 后台管理、系统配置和字典。
     */
    SYSTEM_CONFIG_INVALID(26001, "系统配置内容不合法"),
    DICTIONARY_TYPE_NOT_FOUND(26002, "字典类型不存在"),
    DICTIONARY_TYPE_CODE_EXISTS(26003, "字典类型编码已存在"),
    DICTIONARY_DATA_NOT_FOUND(26004, "字典数据不存在"),
    DICTIONARY_DATA_VALUE_EXISTS(26005, "同一字典类型下的字典值已存在"),

    /**
     * 27:external 第三方 API、SDK 和协议适配。
     */
    WECHAT_API_FAILED(27001, "微信接口调用失败"),
    WECHAT_IMAGE_UPLOAD_FAILED(27002, "微信图片上传失败"),
    WECHAT_THUMB_UPLOAD_FAILED(27003, "微信封面上传失败"),
    WECHAT_DRAFT_CREATE_FAILED(27004, "微信草稿创建失败"),
    WEBPAGE_FETCH_FAILED(27005, "网页内容抓取失败"),

    ;


    private int code;
    private String message;

    /**
     * 获取业务状态码。
     *
     * @return 业务状态码
     */
    @Override
    public int getCode() {
        return this.code;
    }

    /**
     * 获取业务状态说明。
     *
     * @return 状态说明
     */
    @Override
    public String getMessage() {
        return this.message;
    }

    /**
     * 更新业务状态说明。
     *
     * @param message 状态说明
     */
    public void setMessage(String message) {
        this.message = message;
    }

    /**
     * 根据状态码获取状态说明。
     *
     * @param codeInt 状态码
     * @return 状态说明
     */
    public static String getMsgByCodeInt(int codeInt) {
        for (Code code : Code.values()) {
            if (code.getCode() == codeInt) {
                return code.message;
            }
        }
        throw new BusinessException(Code.STATUS_ERROR);
    }

    /**
     * 根据状态码获取状态枚举。
     *
     * @param codeInt 状态码
     * @return 状态枚举
     */
    public static Code getCodeByCodeInt(int codeInt) {
        for (Code code : Code.values()) {
            if (code.getCode() == codeInt) {
                return code;
            }
        }
        throw new BusinessException(Code.STATUS_ERROR);
    }

}
