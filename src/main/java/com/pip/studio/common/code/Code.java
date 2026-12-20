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
    SECRET_ENCRYPTION_UNAVAILABLE(10015, "凭据加密密钥未部署或不可用，请联系管理员"),
    SECRET_CIPHERTEXT_INVALID(10016, "凭据密文无法校验，请重新配置连接"),
    SHARED_TOKEN_CACHE_UNAVAILABLE(10017, "平台连接共享缓存不可用，请稍后重试"),
    PLATFORM_TOKEN_REFRESH_BUSY(10018, "平台连接正在刷新，请稍后重试"),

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
     * 12:workspace 工作空间、成员和权限上下文。
     */
    WORKSPACE_FORBIDDEN(12001, "无权访问该工作空间，或空间已停用"),

    /**
     * 13:account 平台账号和账号配置。
     */
    ACCOUNT_NOT_BOUND(13001, "请先绑定公众号"),
    ACCOUNT_NOT_FOUND(13002, "公众号不存在"),
    ACCOUNT_CONFIG_INVALID(13003, "账号配置不完整"),
    SOCIAL_PLATFORM_NOT_FOUND(13004, "发布平台或场景不存在"),
    SOCIAL_PLATFORM_DUPLICATE(13005, "发布平台或场景标识已存在"),
    PLATFORM_RULE_INVALID(13006, "平台规则不符合当前支持的配置规范"),
    PLATFORM_RULE_NOT_FOUND(13007, "平台规则版本不存在"),
    PLATFORM_VERSION_CONFLICT(13008, "平台配置已被修改，请刷新后重试"),
    PLATFORM_RULE_IMMUTABLE(13009, "非草稿规则不能修改，请创建新版本"),
    ACCOUNT_VERSION_CONFLICT(13010, "账号或画像已被修改，请刷新后重试"),
    ACCOUNT_RECORD_INVALID(13011, "平台账号参数不合法"),
    ACCOUNT_PLATFORM_DISABLED(13012, "该平台已暂停新增账号"),
    ACCOUNT_IDENTITY_DUPLICATE(13013, "该平台身份已绑定，请使用已有账号"),
    ACCOUNT_PROFILE_INVALID(13014, "账号画像参数不合法"),
    ACCOUNT_DATA_CONFLICT(13015, "账号配置存在历史冲突，请先处理数据一致性"),
    PLATFORM_ACCOUNT_NOT_FOUND(13016, "平台账号不存在"),
    ACCOUNT_CREDENTIAL_UNAVAILABLE(13017, "账号凭据不可用，请重新配置连接"),
    ACCOUNT_CREDENTIAL_UPGRADE_REQUIRED(13018, "历史凭据需要确认迁移为加密存储"),
    ACCOUNT_CREDENTIAL_VERSION_CONFLICT(13019, "凭据或加密配置已变化，请重新确认"),
    ACCOUNT_CREDENTIAL_CONFIRMATION_INVALID(13020, "凭据维护确认无效或已过期"),
    ACCOUNT_AUTHORIZATION_UNAVAILABLE(13021, "账号授权已失效或撤销，请重新连接"),
    ACCOUNT_CONNECTION_UNSUPPORTED(13022, "该账号尚无可用的连接协议"),
    ACCOUNT_CONNECTION_CONFIRMATION_INVALID(13023, "连接操作确认无效、已过期或已被替代"),
    ACCOUNT_CONNECTION_FAILED(13024, "账号连接检查失败，请稍后重新确认"),
    ACCOUNT_CREDENTIAL_REJECTED(13025, "平台拒绝当前账号凭据，请重新配置连接"),
    ACCOUNT_CREDENTIAL_CONFIRMATION_REQUIRED(13026, "请通过独立的凭据配置入口确认保存 Secret"),
    ACCOUNT_BOUND_IDENTITY_IMMUTABLE(13027, "已配置凭据的账号不能更换 AppID，请为其他身份新建账号"),
    PLATFORM_CONFIG_PACKAGE_INVALID(13028, "平台配置包结构、版本或摘要无效"),
    PLATFORM_CONFIG_PREVIEW_CHANGED(13029, "平台配置或部署依赖已变化，请重新预览后确认"),
    PLATFORM_CONFIG_IDENTITY_UNSUPPORTED(13030, "连接器未认可该真实平台身份，不能导入"),
    PLATFORM_CONFIG_DEPENDENCY_CONFIRMATION_REQUIRED(13031, "请明确确认缺失能力，导入仅保存休眠草稿"),
    PLATFORM_CONFIG_REQUEST_CONFLICT(13032, "该导入请求标识已用于不同条件，请核对原请求"),
    PLATFORM_CONFIG_RECEIPT_INVALID(13033, "平台配置导入回执不完整，请保留原请求并核对"),
    PLATFORM_CONTROL_ACTION_REQUIRED(13034, "平台开关必须通过独立治理动作调整，不能由元数据保存修改"),
    PLATFORM_SCENE_EMERGENCY_DISABLED(13035, "该平台场景已紧急停用，不能提交新草稿"),
    PLATFORM_VALIDATION_REQUEST_CONFLICT(13036, "验证请求键已用于其他条件，请核对原记录"),
    PLATFORM_VALIDATION_RUN_INVALID(13037, "规则验证记录缺失或不完整，请核对原请求"),
    PLATFORM_TEST_GRANT_INVALID(13038, "受限联调资格条件不满足或记录无效"),
    PLATFORM_TEST_GRANT_CONFLICT(13039, "受限联调资格已变化或该目标已有未撤销资格"),
    PLATFORM_TEST_GRANT_REQUEST_CONFLICT(13040, "受限联调请求键已用于其他条件"),
    PLATFORM_REVIEW_INVALID(13041, "平台规则评审材料不完整或已不匹配当前规则"),
    PLATFORM_REVIEW_CONFLICT(13042, "平台规则评审请求键已使用，请按原请求查询"),
    PLATFORM_RULE_NOT_ACTIVE(13043, "当前场景尚无可供普通创作或发布的生效规则"),
    PLATFORM_PROTOCOL_BINDING_INVALID(13044, "平台协议绑定缺失或与已部署能力不一致"),
    PLATFORM_PROTOCOL_BINDING_CHANGED(13045, "账号连接或原协议目标已变化，请重新确认"),
    PLATFORM_PROTOCOL_ENDPOINT_UNAVAILABLE(13046, "原平台协议端点不可用，请联系管理员核对"),
    PLATFORM_DICTIONARY_PROVIDER_UNAVAILABLE(13047, "平台动态字典刷新器尚未接入"),
    PLATFORM_DICTIONARY_REFRESH_FAILED(13048, "平台动态字典刷新失败，请核对刷新记录"),
    PLATFORM_DICTIONARY_REFRESH_BUSY(13049, "平台动态字典正在刷新，请按原请求稍后查询"),
    PLATFORM_APPLICATION_UNAVAILABLE(13050, "平台接入应用的真实授权协议尚未部署"),
    PROTOCOL_APPLICATION_UNAVAILABLE(13051, "当前发布协议没有可用的平台接入应用"),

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
    CREATIVE_BRIEF_INVALID(15003, "创作草稿参数不合法"),
    CREATIVE_BRIEF_NOT_FOUND(15004, "创作草稿不存在"),
    CREATIVE_BRIEF_VERSION_CONFLICT(15005, "创作草稿已更新，请重新读取"),
    CREATIVE_BRIEF_REQUEST_CONFLICT(15006, "创作请求标识已被其他输入使用"),
    CREATIVE_BRIEF_DATA_INVALID(15007, "创作草稿数据异常，无法继续读取"),
    CREATIVE_SOURCE_INVALID(15008, "创作来源引用不合法或不可访问"),
    CREATIVE_SOURCE_SNAPSHOT_INVALID(15009, "来源快照不可用，请重新读取资料"),
    CREATIVE_SOURCE_RESOLUTION_FAILED(15010, "资料读取未完成，请重新提交读取"),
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
    CREATIVE_SOURCE_LIMIT_EXCEEDED(15041, "资料超过本次读取上限，请拆分资料"),
    CREATIVE_SOURCE_BUSY(15042, "当前空间已有资料读取任务，请等待完成后再试"),
    CREATIVE_SOURCE_ADOPTION_REQUIRED(15043, "请先查看并采用本次来源读取结果"),
    CREATIVE_SOURCE_ADOPTION_CONFLICT(15044, "来源读取结果与当前草稿不一致，请重新核对"),
    CREATIVE_FREEZE_INVALID(15051, "创作输入尚未满足冻结条件，请补齐要求"),
    CREATIVE_FREEZE_CHANGED(15052, "创作条件或模型策略已变化，请重新查看生成准备"),
    CREATIVE_GENERATION_UNSUPPORTED(15053, "该形式、表现子型或规格的统一生成能力尚未接入"),
    CREATIVE_SOURCE_INSUFFICIENT(15054, "主要来源没有足够的可读内容，请补充或更换资料"),
    CREATIVE_BRIEF_VERSION_NOT_FOUND(15055, "创作冻结版本不存在"),
    CREATIVE_BRIEF_VERSION_INVALID(15056, "创作冻结版本数据异常，不能执行"),
    CREATIVE_SCENE_REQUIRED(15057, "请选择一个已开放且匹配内容形式的平台场景"),
    CREATIVE_SOURCE_UNDERSTANDING_UNAVAILABLE(15058, "本次资料需要尚未接入的媒体理解能力，请补充文字资料"),
    CONTENT_REVISION_INVALID(15059, "作品版本输入不合法"),
    CONTENT_REVISION_CONFLICT(15060, "作品已发生变化，请重新读取后继续编辑"),
    CONTENT_REVISION_IMMUTABLE(15061, "该正文版本不可修改，请创建新的工作副本"),
    CONTENT_REVISION_NOT_FOUND(15062, "作品版本不存在或不可读取"),
    CONTENT_REVISION_DATA_INVALID(15063, "作品版本数据异常"),
    CONTENT_REVISION_REQUEST_CONFLICT(15064, "作品创建请求已用于其他内容"),
    CONTENT_REVISION_MEDIA_UNSUPPORTED(15065, "当前中立正文版本尚未接入媒体冻结，请使用已开放的媒体创作流程"),
    CREATIVE_GENERATION_INVALID(15066, "生成请求与原输入或工作稿不一致"),
    CREATIVE_GENERATION_OUTPUT_INVALID(15067, "生成结果未通过正文结构检查，请核对任务结果"),
    CREATIVE_FACT_CONFLICT_UNRESOLVED(15068, "来源事实存在冲突，请先选择来源版本或填写解决说明"),
    CREATIVE_GENERATION_INTERRUPTED(15068, "生成未能保存完整候选，请先核对用量，不会自动重复调用"),
    CONTENT_EDIT_UNAVAILABLE(15069, "选区修改暂不可用，当前作品仍可手动编辑"),
    CONTENT_GALLERY_HANDOFF_UNAVAILABLE(15070, "图片组临时交接暂不可用，请保留原编辑器稍后重试"),
    CONTENT_GALLERY_HANDOFF_EXPIRED(15071, "图片组临时交接已过期，请返回原编辑器重新交接"),
    CONTENT_MEDIA_RENDER_FAILED(15072, "视频或音频成品渲染失败，请检查媒体运行环境后重试"),
    CREATIVE_LEGACY_ENTRY_RETIRED(15073, "旧创作入口已停用，请使用统一创作工作区"),
    CONTENT_TYPE_UNAVAILABLE(15074, "当前内容形式尚未具备可用的创作生产能力"),

    /**
     * 16:material 素材、媒体、模板和风格资产。
     */
    MEDIA_ASSET_INVALID(16001, "媒体资产参数不完整"),
    MEDIA_FILE_INVALID(16002, "媒体文件不可用"),
    MATERIAL_SOURCE_UNSUPPORTED(16004, "资料格式尚未支持或文件类型不符"),
    MATERIAL_IMAGE_INVALID(16005, "创作图片无效或超出当前支持范围"),
    MATERIAL_IMAGE_REQUEST_CONFLICT(16006, "图片上传请求已用于其他文件，请重新选择文件"),
    MATERIAL_IMAGE_IMMUTABLE(16007, "该图片是受保护的创作资产，不能覆盖或直接删除"),
    MATERIAL_IMAGE_DATA_INVALID(16008, "创作图片与保存记录不一致，请保留原稿并联系管理员"),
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
    PUBLISH_ADAPTER_NOT_FOUND(17005, "该连接器尚未部署到当前 API 实例"),
    PUBLISH_ADAPTER_DECLARATION_TOO_LARGE(17006, "该平台的连接器声明超出单次查询预算，请检查部署声明"),
    PUBLISH_PLAN_INVALID(17007, "发布计划条件不合法，请核对定稿和目标"),
    PUBLISH_PLAN_NOT_FOUND(17008, "发布计划不存在或不可读取"),
    PUBLISH_PLAN_REQUEST_CONFLICT(17009, "该发布计划请求已用于其他条件，请恢复原请求"),
    PUBLISH_PLAN_TARGET_DUPLICATE(17010, "同一发布计划每个平台只能选择一个账号和场景"),
    PUBLISH_PLAN_DATA_INVALID(17011, "发布计划记录不完整，请保留原请求并联系管理员"),
    PUBLISH_PLAN_TARGET_CHANGED(17012, "账号身份或场景已变化，请重新选择目标"),
    PUBLISH_DELIVERY_EVIDENCE_INVALID(17013, "草稿回执或确认链缺失，无法核对本次投递"),
    PUBLISH_PROVIDER_STATUS_INVALID(17014, "平台审核事件与原受理结果不一致"),
    PUBLISH_PROVIDER_STATUS_CONFLICT(17015, "平台审核事件标识或顺序已被其他结果占用"),
    PUBLISH_PROVIDER_QUERY_NOT_DUE(17016, "平台审核结果查询未到时间或已超出查询期限，请稍后或人工核对"),
    PUBLISH_LEGACY_ENTRY_RETIRED(17017, "旧发送入口已停用，请审阅作品后进入统一发布准备"),
    PUBLISH_EXECUTION_CONTRACT_CHANGED(17018, "发布执行目标或版本已变化，请重新准备并审阅平台包"),
    PUBLISH_PACKAGE_REQUEST_CONFLICT(17019, "该发布包请求键已用于其他输入，请恢复原请求"),
    PUBLISH_PACKAGE_REQUEST_UNKNOWN(17020, "发布包请求结果暂时无法确认，请按原请求键查询或人工核对"),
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
    ANALYTICS_INVALID(18041, "请核对账号、作品和统计日期"),
    ANALYTICS_PREVIEW_EXPIRED(18042, "报表预览已过期，请重新选择文件"),
    ANALYTICS_CONFLICT(18043, "作品或数据已变化，请刷新后重新核对"),
    ANALYTICS_IMPORT_FAILED(18044, "报表导入失败，未写入本批数据，请重新预览后导入"),

    /**
     * 19:agent 助手、会话和对话入口。
     */
    ASSISTANT_PARAM_INVALID(19001, "助手请求参数不完整"),
    ASSISTANT_STREAM_FAILED(19002, "助手输出失败"),
    // 智能助手会话、授权及本地设备。
    ASSISTANT_SESSION_INVALID(19003, "对话已清除或不在当前空间，请重新选择"),
    ASSISTANT_REQUEST_CONFLICT(19004, "同一请求已提交，请查看原对话"),
    ASSISTANT_TURN_ACTIVE(19005, "请等待上一条回复完成或先停止"),
    ASSISTANT_DEVICE_UNAVAILABLE(19006, "这台电脑或所选助手暂不可用，请检查连接和授权"),
    ASSISTANT_PAIR_INVALID(19007, "配对已失效，请重新生成配对码"),
    ASSISTANT_AGENT_FAILED(19008, "本机助手未能完成请求，请在电脑上检查登录和配置"),
    ASSISTANT_SCOPE_CHANGED(19009, "引用或发送目标已变化，请重新检查后发送"),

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
    MODEL_POLICY_INVALID(20015, "创作模型策略不合法"),
    MODEL_POLICY_NOT_FOUND(20016, "创作模型策略不存在"),
    MODEL_POLICY_CONFLICT(20017, "模型策略或默认选择已改变，请刷新后重试"),
    MANAGED_MODEL_ENDPOINT_UNAVAILABLE(20018, "托管模型端点或凭据未部署"),
    MODEL_SELECTION_INVALID(20019, "模型来源或指定配置不合法"),
    MODEL_PRICE_UNAVAILABLE(20020, "模型尚未登记可用的计量价格"),
    MODEL_METERING_INVALID(20021, "模型计量证据或冻结引用不合法"),

    /**
     * 22:execution Command、Job、任务事件和任务产物。
     */
    COMMAND_NOT_FOUND(22001, "Command 不存在"),
    COMMAND_STATUS_INVALID(22002, "Command 状态不正确"),
    JOB_NOT_FOUND(22011, "Job 不存在"),
    JOB_EVENT_INVALID(22012, "Job 事件参数不完整"),
    JOB_ARTIFACT_INVALID(22013, "Job 产物参数不完整"),
    JOB_LEASE_LOST(22014, "任务执行租约已失效"),
    JOB_CANCELED(22015, "任务已请求取消"),
    TASK_NOT_FOUND(22021, "任务不存在"),
    TASK_STATUS_INVALID(22022, "任务状态不正确"),
    TASK_RETRY_FAILED(22023, "任务重试失败"),
    SCHEDULED_TASK_INVALID(22024, "定时任务配置不可用"),
    TASK_EXECUTION_TIMEOUT(22025, "任务执行超时"),

    /**
     * 23:billing 受控预算、步骤用量与账本。
     */
    QUOTA_POLICY_INVALID(23001, "创作预算策略不合法或未经确认"),
    QUOTA_WALLET_UNAVAILABLE(23002, "创作额度钱包未配置或不可用"),
    QUOTA_INSUFFICIENT(23003, "可用创作额度不足"),
    QUOTA_BUDGET_NOT_FOUND(23004, "创作预算不存在"),
    QUOTA_BUDGET_CONFLICT(23005, "创作预算已改变或不可继续分配"),
    QUOTA_STEP_CONFLICT(23006, "创作步骤输入冲突或不可再次调用"),
    QUOTA_STEP_NOT_FOUND(23007, "创作用量步骤不存在"),
    QUOTA_DATA_INVALID(23008, "创作额度账本数据异常"),
    QUOTA_SETTLEMENT_CONFLICT(23009, "用量回执与已记录结果不一致"),

    /**
     * 26:admin 后台管理、系统配置和字典。
     */
    SYSTEM_CONFIG_INVALID(26001, "系统配置内容不合法"),
    DICTIONARY_TYPE_NOT_FOUND(26002, "字典类型不存在"),
    DICTIONARY_TYPE_CODE_EXISTS(26003, "字典类型编码已存在"),
    DICTIONARY_DATA_NOT_FOUND(26004, "字典数据不存在"),
    DICTIONARY_DATA_VALUE_EXISTS(26005, "同一字典类型下的字典值已存在"),
    ADMIN_PERMISSION_DENIED(26006, "当前用户无此管理职责，请联系授权负责人"),
    ADMIN_PERMISSION_SUBJECT_INVALID(26007, "授权对象不存在、已失效或不允许修改自己的职责"),
    ADMIN_PERMISSION_VERSION_CONFLICT(26008, "职责记录已经变化，请重新查看并准备确认"),
    ADMIN_PERMISSION_CONFIRMATION_INVALID(26009, "授权确认已失效、摘要不符或原请求不一致"),
    ADMIN_PERMISSION_NO_CHANGE(26010, "职责状态没有变化，无需重复授权"),
    ADMIN_PERMISSION_RECORD_INVALID(26011, "授权记录或执行回执不完整，请联系维护人员核对"),

    /**
     * 27:external 第三方 API、SDK 和协议适配。
     */
    WECHAT_API_FAILED(27001, "微信接口调用失败"),
    WECHAT_IMAGE_UPLOAD_FAILED(27002, "微信图片上传失败"),
    WECHAT_THUMB_UPLOAD_FAILED(27003, "微信封面上传失败"),
    WECHAT_DRAFT_CREATE_FAILED(27004, "微信草稿创建失败"),
    WECHAT_IP_NOT_ALLOWED(27008, "当前服务器未加入微信接口 IP 白名单"),
    WECHAT_AUTH_RATE_LIMITED(27006, "微信连接接口调用已达限制，请稍后重试"),
    WECHAT_AUTH_APPROVAL_REQUIRED(27007, "微信账号管理员尚未允许当前连接请求"),
    WEBPAGE_FETCH_FAILED(27005, "网页内容抓取失败"),
    WEBPAGE_SOURCE_BLOCKED(27009, "链接不符合安全读取条件"),
    WEBPAGE_SOURCE_TOO_LARGE(27010, "网页超过读取体量上限"),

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
