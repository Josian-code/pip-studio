-- Pip Studio account schema.
-- Module: 账号和发布偏好模块
-- Source: module-first SQL baseline split from the previous monolithic baseline.
-- Boundary: structure, indexes, sequences, functions and database comments only.

BEGIN;

CREATE TABLE IF NOT EXISTS tb_social_platform (
    f_id bigint PRIMARY KEY,
    f_platform_key varchar(64) NOT NULL,
    f_name varchar(128) NOT NULL,
    f_official_site varchar(2048),
    f_documentation_url varchar(2048),
    f_service_region varchar(128),
    f_description varchar(2000),
    f_logo_url varchar(2048),
    f_disabled_reason varchar(500),
    f_disabled_impact_json text,
    f_catalog_stage varchar(32) NOT NULL DEFAULT 'preparing',
    f_status varchar(32) NOT NULL DEFAULT 'active',
    f_allow_add_account boolean NOT NULL DEFAULT false,
    f_allow_prepare boolean NOT NULL DEFAULT false,
    f_allow_submit boolean NOT NULL DEFAULT false,
    f_create_user_id bigint NOT NULL DEFAULT 0,
    f_update_user_id bigint NOT NULL DEFAULT 0,
    f_refresh_time bigint NOT NULL DEFAULT 0,
    f_version bigint NOT NULL DEFAULT 0,
    f_deleted smallint NOT NULL DEFAULT 0,
    f_create_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
    f_update_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP
);
ALTER TABLE tb_social_platform
    ADD COLUMN IF NOT EXISTS f_official_site varchar(2048),
    ADD COLUMN IF NOT EXISTS f_documentation_url varchar(2048),
    ADD COLUMN IF NOT EXISTS f_service_region varchar(128),
    ADD COLUMN IF NOT EXISTS f_description varchar(2000),
    ADD COLUMN IF NOT EXISTS f_logo_url varchar(2048),
    ADD COLUMN IF NOT EXISTS f_disabled_reason varchar(500),
    ADD COLUMN IF NOT EXISTS f_disabled_impact_json text,
    ADD COLUMN IF NOT EXISTS f_catalog_stage varchar(32) NOT NULL DEFAULT 'preparing';
COMMENT ON TABLE tb_social_platform IS '全局发布平台目录，不等同灵感来源平台或已接通能力';
COMMENT ON COLUMN tb_social_platform.f_id IS '目录主键 ID';
COMMENT ON COLUMN tb_social_platform.f_platform_key IS '真实平台稳定唯一标识，停用和逻辑删除后不复用';
COMMENT ON COLUMN tb_social_platform.f_name IS '平台显示名称';
COMMENT ON COLUMN tb_social_platform.f_official_site IS '平台官网，后台资料引用';
COMMENT ON COLUMN tb_social_platform.f_documentation_url IS '官方开发文档地址，后台资料引用';
COMMENT ON COLUMN tb_social_platform.f_service_region IS '平台服务区域';
COMMENT ON COLUMN tb_social_platform.f_description IS '平台说明';
COMMENT ON COLUMN tb_social_platform.f_logo_url IS '平台 Logo 地址或受控对象存储引用';
COMMENT ON COLUMN tb_social_platform.f_disabled_reason IS '平台停用或暂停原因';
COMMENT ON COLUMN tb_social_platform.f_disabled_impact_json IS '平台停用影响摘要，不保存租户正文';
COMMENT ON COLUMN tb_social_platform.f_catalog_stage IS '筹备/可记录/可连接/可交付，独立于目录开关';
COMMENT ON COLUMN tb_social_platform.f_status IS '目录状态 active/disabled';
COMMENT ON COLUMN tb_social_platform.f_allow_add_account IS '是否允许新增账号记录';
COMMENT ON COLUMN tb_social_platform.f_allow_prepare IS '是否允许准备，仍需规则和适配器校验';
COMMENT ON COLUMN tb_social_platform.f_allow_submit IS '是否允许对外提交，仍需账号资格与最终确认';
COMMENT ON COLUMN tb_social_platform.f_create_user_id IS '创建管理员 ID，0 为系统种子';
COMMENT ON COLUMN tb_social_platform.f_update_user_id IS '最近更新管理员 ID';
COMMENT ON COLUMN tb_social_platform.f_refresh_time IS '刷新时间戳';
COMMENT ON COLUMN tb_social_platform.f_version IS '并发控制版本，不是业务规则版本';
COMMENT ON COLUMN tb_social_platform.f_deleted IS '逻辑删除标记';
COMMENT ON COLUMN tb_social_platform.f_create_time IS '创建时间';
COMMENT ON COLUMN tb_social_platform.f_update_time IS '更新时间';

CREATE TABLE IF NOT EXISTS tb_platform_application (
    f_id bigint PRIMARY KEY,
    f_platform_key varchar(64) NOT NULL,
    f_application_key varchar(128) NOT NULL,
    f_application_name varchar(128) NOT NULL,
    f_credential_ref varchar(255),
    f_auth_type varchar(64) NOT NULL,
    f_scopes_json text NOT NULL DEFAULT '[]',
    f_callback_policy varchar(1000),
    f_token_refresh_policy varchar(1000),
    f_revoke_policy varchar(1000),
    f_external_identity_mapping_json text,
    f_app_version varchar(128),
    f_status varchar(32) NOT NULL DEFAULT 'disabled',
    f_disabled_reason varchar(500),
    f_create_user_id bigint NOT NULL DEFAULT 0,
    f_update_user_id bigint NOT NULL DEFAULT 0,
    f_refresh_time bigint NOT NULL DEFAULT 0,
    f_version bigint NOT NULL DEFAULT 0,
    f_deleted smallint NOT NULL DEFAULT 0,
    f_create_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
    f_update_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP
);
COMMENT ON TABLE tb_platform_application IS '全局平台接入应用；只保存受控凭据引用和协议策略，不保存 Secret/Token';
COMMENT ON COLUMN tb_platform_application.f_platform_key IS '真实发布平台稳定标识';
COMMENT ON COLUMN tb_platform_application.f_application_key IS '平台应用稳定标识';
COMMENT ON COLUMN tb_platform_application.f_application_name IS '平台应用名称';
COMMENT ON COLUMN tb_platform_application.f_credential_ref IS '受控凭据引用，不是明文密钥';
COMMENT ON COLUMN tb_platform_application.f_auth_type IS '授权方式，如 oauth2、appCredential、clientHandoff';
COMMENT ON COLUMN tb_platform_application.f_scopes_json IS '服务端申请/核实的 scope 声明 JSON';
COMMENT ON COLUMN tb_platform_application.f_callback_policy IS '回调策略引用，不保存回调密钥';
COMMENT ON COLUMN tb_platform_application.f_token_refresh_policy IS 'Token 续期策略引用';
COMMENT ON COLUMN tb_platform_application.f_revoke_policy IS '撤销检测策略引用';
COMMENT ON COLUMN tb_platform_application.f_external_identity_mapping_json IS '外部身份到内部账号的受控字段映射';
COMMENT ON COLUMN tb_platform_application.f_app_version IS '第三方应用或客户端最低兼容版本说明';
COMMENT ON COLUMN tb_platform_application.f_status IS 'active/disabled';
COMMENT ON COLUMN tb_platform_application.f_disabled_reason IS '停用原因';

CREATE TABLE IF NOT EXISTS tb_platform_dictionary_snapshot (
    f_id bigint PRIMARY KEY,
    f_platform_key varchar(64) NOT NULL,
    f_scene_key varchar(128),
    f_dictionary_key varchar(128) NOT NULL,
    f_external_version varchar(128) NOT NULL,
    f_source varchar(64) NOT NULL,
    f_values_json jsonb NOT NULL,
    f_status varchar(32) NOT NULL DEFAULT 'active',
    f_fetched_at timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
    f_expires_at timestamp,
    f_create_user_id bigint NOT NULL DEFAULT 0,
    f_update_user_id bigint NOT NULL DEFAULT 0,
    f_refresh_time bigint NOT NULL DEFAULT 0,
    f_version bigint NOT NULL DEFAULT 0,
    f_deleted smallint NOT NULL DEFAULT 0,
    f_create_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
    f_update_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP
);
COMMENT ON TABLE tb_platform_dictionary_snapshot IS '平台动态字典不可变快照；失效值不得静默映射';
COMMENT ON COLUMN tb_platform_dictionary_snapshot.f_platform_key IS '真实发布平台标识';
COMMENT ON COLUMN tb_platform_dictionary_snapshot.f_scene_key IS '可选场景范围';
COMMENT ON COLUMN tb_platform_dictionary_snapshot.f_dictionary_key IS '字典稳定标识';
COMMENT ON COLUMN tb_platform_dictionary_snapshot.f_external_version IS '平台外部字典版本';
COMMENT ON COLUMN tb_platform_dictionary_snapshot.f_source IS '受控刷新策略标识';
COMMENT ON COLUMN tb_platform_dictionary_snapshot.f_values_json IS '规范化字典值 JSON';
COMMENT ON COLUMN tb_platform_dictionary_snapshot.f_status IS 'active/retired';
COMMENT ON COLUMN tb_platform_dictionary_snapshot.f_fetched_at IS '快照读取时间 UTC';
COMMENT ON COLUMN tb_platform_dictionary_snapshot.f_expires_at IS '快照失效时间 UTC';

CREATE TABLE IF NOT EXISTS tb_platform_dictionary_refresh_run (
    f_id bigint PRIMARY KEY,
    f_request_id varchar(128) NOT NULL,
    f_request_hash varchar(64) NOT NULL,
    f_platform_key varchar(64) NOT NULL,
    f_scene_key varchar(128),
    f_dictionary_key varchar(128) NOT NULL,
    f_source varchar(64) NOT NULL,
    f_previous_snapshot_id bigint,
    f_new_snapshot_id bigint,
    f_status varchar(32) NOT NULL,
    f_error_code varchar(64),
    f_error_message varchar(500),
    f_started_at timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
    f_finished_at timestamp,
    f_create_user_id bigint NOT NULL DEFAULT 0,
    f_update_user_id bigint NOT NULL DEFAULT 0,
    f_refresh_time bigint NOT NULL DEFAULT 0,
    f_version bigint NOT NULL DEFAULT 0,
    f_deleted smallint NOT NULL DEFAULT 0,
    f_create_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
    f_update_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP
);
COMMENT ON TABLE tb_platform_dictionary_refresh_run IS '平台动态字典刷新尝试；不保存第三方原始响应';
COMMENT ON COLUMN tb_platform_dictionary_refresh_run.f_request_id IS '手工或调度刷新请求键，支持原请求恢复';
COMMENT ON COLUMN tb_platform_dictionary_refresh_run.f_request_hash IS '刷新目标摘要，防止同请求键复用到其他目标';
COMMENT ON COLUMN tb_platform_dictionary_refresh_run.f_platform_key IS '真实发布平台标识';
COMMENT ON COLUMN tb_platform_dictionary_refresh_run.f_scene_key IS '可选发布场景';
COMMENT ON COLUMN tb_platform_dictionary_refresh_run.f_dictionary_key IS '字典稳定标识';
COMMENT ON COLUMN tb_platform_dictionary_refresh_run.f_source IS '受控 Provider source 标识';
COMMENT ON COLUMN tb_platform_dictionary_refresh_run.f_previous_snapshot_id IS '刷新开始时的旧快照';
COMMENT ON COLUMN tb_platform_dictionary_refresh_run.f_new_snapshot_id IS '成功追加的新快照';
COMMENT ON COLUMN tb_platform_dictionary_refresh_run.f_status IS 'running/succeeded/failed/unavailable';
COMMENT ON COLUMN tb_platform_dictionary_refresh_run.f_error_code IS '受控错误分类，不保存第三方原文';
COMMENT ON COLUMN tb_platform_dictionary_refresh_run.f_error_message IS '脱敏错误摘要';
COMMENT ON COLUMN tb_platform_dictionary_refresh_run.f_started_at IS '刷新开始时间 UTC';
COMMENT ON COLUMN tb_platform_dictionary_refresh_run.f_finished_at IS '刷新结束时间 UTC';

CREATE TABLE IF NOT EXISTS tb_platform_media_policy (
    f_id bigint PRIMARY KEY,
    f_scene_key varchar(128) NOT NULL,
    f_rule_bundle_id bigint,
    f_role varchar(64) NOT NULL,
    f_mime_types_json jsonb NOT NULL,
    f_container_types_json jsonb NOT NULL DEFAULT '[]',
    f_codecs_json jsonb NOT NULL DEFAULT '[]',
    f_min_count integer NOT NULL DEFAULT 0,
    f_max_count integer NOT NULL DEFAULT 1,
    f_max_bytes bigint,
    f_min_width_px integer,
    f_max_width_px integer,
    f_min_height_px integer,
    f_max_height_px integer,
    f_min_duration_ms bigint,
    f_max_duration_ms bigint,
    f_min_bitrate_kbps integer,
    f_max_bitrate_kbps integer,
    f_acquisition_mode varchar(64) NOT NULL,
    f_processing_policy_json jsonb NOT NULL DEFAULT '{}',
    f_rights_policy_json jsonb NOT NULL DEFAULT '{}',
    f_status varchar(32) NOT NULL DEFAULT 'active',
    f_create_user_id bigint NOT NULL DEFAULT 0,
    f_update_user_id bigint NOT NULL DEFAULT 0,
    f_refresh_time bigint NOT NULL DEFAULT 0,
    f_version bigint NOT NULL DEFAULT 0,
    f_deleted smallint NOT NULL DEFAULT 0,
    f_create_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
    f_update_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP
);
COMMENT ON TABLE tb_platform_media_policy IS '平台场景媒体角色、规格、获取、处理和权利策略';
COMMENT ON COLUMN tb_platform_media_policy.f_rule_bundle_id IS '可选规则版本引用；不改写已确认发布包';
COMMENT ON COLUMN tb_platform_media_policy.f_max_bytes IS '单文件最大字节数';
COMMENT ON COLUMN tb_platform_media_policy.f_min_duration_ms IS '最小时长毫秒';
COMMENT ON COLUMN tb_platform_media_policy.f_max_duration_ms IS '最大时长毫秒';
COMMENT ON COLUMN tb_platform_media_policy.f_acquisition_mode IS '平台上传、临时上传、永久素材、平台拉取或客户端获取';

CREATE TABLE IF NOT EXISTS tb_platform_style_template (
    f_id bigint PRIMARY KEY,
    f_platform_key varchar(64) NOT NULL,
    f_scene_key varchar(128) NOT NULL,
    f_content_type varchar(32) NOT NULL,
    f_template_key varchar(128) NOT NULL,
    f_template_version integer NOT NULL,
    f_schema_json jsonb NOT NULL,
    f_preview_json jsonb NOT NULL DEFAULT '{}',
    f_adapter_key varchar(128) NOT NULL,
    f_min_adapter_version integer NOT NULL,
    f_max_adapter_version integer NOT NULL,
    f_status varchar(32) NOT NULL DEFAULT 'draft',
    f_create_user_id bigint NOT NULL DEFAULT 0,
    f_update_user_id bigint NOT NULL DEFAULT 0,
    f_refresh_time bigint NOT NULL DEFAULT 0,
    f_version bigint NOT NULL DEFAULT 0,
    f_deleted smallint NOT NULL DEFAULT 0,
    f_create_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
    f_update_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP
);
COMMENT ON TABLE tb_platform_style_template IS '平台场景内容样式模板版本；不允许任意脚本';
COMMENT ON COLUMN tb_platform_style_template.f_schema_json IS '受限模板 Schema，不包含可执行脚本';
COMMENT ON COLUMN tb_platform_style_template.f_preview_json IS '预览差异和样例元数据';
COMMENT ON COLUMN tb_platform_style_template.f_adapter_key IS '兼容的已部署适配器';
COMMENT ON COLUMN tb_platform_style_template.f_status IS 'draft/active/retired';

CREATE TABLE IF NOT EXISTS tb_platform_scene (
    f_id bigint PRIMARY KEY,
    f_platform_key varchar(64) NOT NULL,
    f_scene_key varchar(128) NOT NULL,
    f_name varchar(128) NOT NULL,
    f_content_type varchar(32) NOT NULL,
    f_presentation_subtype varchar(64),
    f_delivery_mode varchar(32) NOT NULL,
    f_delivery_action varchar(32) NOT NULL,
    f_current_rule_bundle_id bigint,
    f_canary_rule_bundle_id bigint,
    f_next_version_no integer NOT NULL DEFAULT 1,
    f_disabled boolean NOT NULL DEFAULT true,
    f_emergency_disabled boolean NOT NULL DEFAULT false,
    f_create_user_id bigint NOT NULL DEFAULT 0,
    f_update_user_id bigint NOT NULL DEFAULT 0,
    f_refresh_time bigint NOT NULL DEFAULT 0,
    f_version bigint NOT NULL DEFAULT 0,
    f_deleted smallint NOT NULL DEFAULT 0,
    f_create_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
    f_update_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP
);
COMMENT ON TABLE tb_platform_scene IS '发布场景稳定身份，形式和交付组合独立于灵感来源';
COMMENT ON COLUMN tb_platform_scene.f_id IS '场景主键 ID';
COMMENT ON COLUMN tb_platform_scene.f_platform_key IS '真实发布平台标识';
COMMENT ON COLUMN tb_platform_scene.f_scene_key IS '带平台前缀的全局稳定场景键，不随规则版本变化';
COMMENT ON COLUMN tb_platform_scene.f_name IS '场景显示名称';
COMMENT ON COLUMN tb_platform_scene.f_content_type IS '目标成品形式 article/image/video/audio，枚举不代表已实现';
COMMENT ON COLUMN tb_platform_scene.f_presentation_subtype IS '内容表现子型，可为空';
COMMENT ON COLUMN tb_platform_scene.f_delivery_mode IS '交付通道 serverApi/clientHandoff/export';
COMMENT ON COLUMN tb_platform_scene.f_delivery_action IS '交付动作 saveDraft/submit/handoff/export，成功事实由固定动作契约解释';
COMMENT ON COLUMN tb_platform_scene.f_current_rule_bundle_id IS '已获准生效规则 ID，草稿不可直接占用';
COMMENT ON COLUMN tb_platform_scene.f_canary_rule_bundle_id IS '当前灰度规则 ID；必须结合受众与有效验证记录逐账号复核，不能全局使用';
COMMENT ON COLUMN tb_platform_scene.f_next_version_no IS '下一个业务版本号，创建规则持有本场景行锁时递增';
COMMENT ON COLUMN tb_platform_scene.f_disabled IS '新规则治理链路是否关闭；种子场景默认关闭，不表示旧草稿链路已熔断';
COMMENT ON COLUMN tb_platform_scene.f_emergency_disabled IS '值班人员显式紧急停用标记，新旧草稿提交均需权威复核';
COMMENT ON COLUMN tb_platform_scene.f_create_user_id IS '创建管理员 ID';
COMMENT ON COLUMN tb_platform_scene.f_update_user_id IS '最近更新管理员 ID';
COMMENT ON COLUMN tb_platform_scene.f_refresh_time IS '刷新时间戳';
COMMENT ON COLUMN tb_platform_scene.f_version IS '场景配置 CAS 版本；灰度指针使用原指针 CAS，不使非灰度发布包失效';
COMMENT ON COLUMN tb_platform_scene.f_deleted IS '逻辑删除标记';
COMMENT ON COLUMN tb_platform_scene.f_create_time IS '创建时间';
COMMENT ON COLUMN tb_platform_scene.f_update_time IS '更新时间';

CREATE TABLE IF NOT EXISTS tb_platform_rule_bundle (
    f_id bigint PRIMARY KEY,
    f_scene_key varchar(128) NOT NULL,
    f_version_no integer NOT NULL,
    f_schema_version integer NOT NULL,
    f_adapter_key varchar(128) NOT NULL,
    f_status varchar(32) NOT NULL DEFAULT 'draft',
    f_rule_json jsonb NOT NULL,
    f_rule_hash varchar(64) NOT NULL,
    f_create_user_id bigint NOT NULL DEFAULT 0,
    f_update_user_id bigint NOT NULL DEFAULT 0,
    f_refresh_time bigint NOT NULL DEFAULT 0,
    f_version bigint NOT NULL DEFAULT 0,
    f_deleted smallint NOT NULL DEFAULT 0,
    f_create_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
    f_update_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP
);
COMMENT ON TABLE tb_platform_rule_bundle IS '发布规则草稿与不可变版本，结构合法不等于联调或上线通过';
COMMENT ON COLUMN tb_platform_rule_bundle.f_id IS '规则版本主键 ID';
COMMENT ON COLUMN tb_platform_rule_bundle.f_scene_key IS '所属稳定场景键';
COMMENT ON COLUMN tb_platform_rule_bundle.f_version_no IS '场景内单调递增业务版本';
COMMENT ON COLUMN tb_platform_rule_bundle.f_schema_version IS '规则结构格式版本';
COMMENT ON COLUMN tb_platform_rule_bundle.f_adapter_key IS '可复用协议连接器键，不按平台复制实现';
COMMENT ON COLUMN tb_platform_rule_bundle.f_status IS '规则生命周期 draft/validated/inReview/canary/active/retired';
COMMENT ON COLUMN tb_platform_rule_bundle.f_rule_json IS '无秘密受限规则 JSON，包含字段、媒体、样式、授权和连接器版本约束';
COMMENT ON COLUMN tb_platform_rule_bundle.f_rule_hash IS '规范化 JSON 的 SHA-256，与 jsonb 对象键顺序无关';
COMMENT ON COLUMN tb_platform_rule_bundle.f_create_user_id IS '创建管理员 ID';
COMMENT ON COLUMN tb_platform_rule_bundle.f_update_user_id IS '最近更新管理员 ID';
COMMENT ON COLUMN tb_platform_rule_bundle.f_refresh_time IS '刷新时间戳';
COMMENT ON COLUMN tb_platform_rule_bundle.f_version IS 'CAS 并发控制版本，与业务版本号区分';
COMMENT ON COLUMN tb_platform_rule_bundle.f_deleted IS '逻辑删除标记，不释放已使用的业务版本号';
COMMENT ON COLUMN tb_platform_rule_bundle.f_create_time IS '创建时间';
COMMENT ON COLUMN tb_platform_rule_bundle.f_update_time IS '更新时间';

CREATE TABLE IF NOT EXISTS tb_platform_evidence (
    f_id bigint PRIMARY KEY,
    f_scene_key varchar(128) NOT NULL,
    f_rule_bundle_id bigint,
    f_rule_hash varchar(64),
    f_source_type varchar(32) NOT NULL,
    f_source_reference varchar(2048) NOT NULL,
    f_observed_at timestamp NOT NULL,
    f_review_due_at timestamp,
    f_summary text NOT NULL,
    f_conflicts text NOT NULL DEFAULT '',
    f_create_user_id bigint NOT NULL DEFAULT 0,
    f_refresh_time bigint NOT NULL DEFAULT 0,
    f_version bigint NOT NULL DEFAULT 0,
    f_deleted smallint NOT NULL DEFAULT 0,
    f_create_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
    f_update_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP
);
ALTER TABLE tb_platform_evidence
    ADD COLUMN IF NOT EXISTS f_review_due_at timestamp;
COMMENT ON TABLE tb_platform_evidence IS '只追加的平台资料证据，不代表真实联调成功或规则可上线';
COMMENT ON COLUMN tb_platform_evidence.f_id IS '证据主键 ID';
COMMENT ON COLUMN tb_platform_evidence.f_scene_key IS '对应稳定场景键';
COMMENT ON COLUMN tb_platform_evidence.f_rule_bundle_id IS '关联规则 ID，可为空';
COMMENT ON COLUMN tb_platform_evidence.f_rule_hash IS '登记时规则摘要，草稿变化不改写已有证据';
COMMENT ON COLUMN tb_platform_evidence.f_source_type IS '人工来源 officialDocument/sourceCode，不能手填真实联调成功';
COMMENT ON COLUMN tb_platform_evidence.f_source_reference IS '官方资料地址或仓库相对源码路径，无秘密且不自动抓取';
COMMENT ON COLUMN tb_platform_evidence.f_observed_at IS '实际查阅时间，UTC';
COMMENT ON COLUMN tb_platform_evidence.f_review_due_at IS '建议复查时间，UTC；为空表示没有设置期限';
COMMENT ON COLUMN tb_platform_evidence.f_summary IS '查阅范围与结论，不保存租户原文或凭据';
COMMENT ON COLUMN tb_platform_evidence.f_conflicts IS '未解决冲突和待验证问题';
COMMENT ON COLUMN tb_platform_evidence.f_create_user_id IS '登记管理员 ID';
COMMENT ON COLUMN tb_platform_evidence.f_refresh_time IS '刷新时间戳';
COMMENT ON COLUMN tb_platform_evidence.f_version IS '基础并发版本，证据正文只追加不修改';
COMMENT ON COLUMN tb_platform_evidence.f_deleted IS '逻辑删除标记';
COMMENT ON COLUMN tb_platform_evidence.f_create_time IS '创建时间';
COMMENT ON COLUMN tb_platform_evidence.f_update_time IS '更新时间';

CREATE TABLE IF NOT EXISTS tb_platform_rule_review (
    f_id bigint PRIMARY KEY,
    f_workspace_id bigint NOT NULL,
    f_scene_key varchar(128) NOT NULL,
    f_rule_bundle_id bigint NOT NULL,
    f_rule_hash varchar(64) NOT NULL,
    f_rule_version bigint NOT NULL,
    f_scene_version bigint NOT NULL,
    f_decision varchar(32) NOT NULL,
    f_offline_run_id bigint,
    f_controlled_receipt_run_id bigint,
    f_evidence_ids_json jsonb NOT NULL,
    f_assessment_json jsonb NOT NULL,
    f_reason varchar(500) NOT NULL,
    f_request_id varchar(36) NOT NULL,
    f_input_hash varchar(64) NOT NULL,
    f_create_user_id bigint NOT NULL,
    f_refresh_time bigint NOT NULL DEFAULT 0,
    f_version bigint NOT NULL DEFAULT 0,
    f_deleted smallint NOT NULL DEFAULT 0,
    f_create_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
    f_update_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP
);
COMMENT ON TABLE tb_platform_rule_review IS '按空间和规则版本追加的独立人工评审意见；推荐不等于验证或激活';
COMMENT ON COLUMN tb_platform_rule_review.f_id IS '评审记录 ID';
COMMENT ON COLUMN tb_platform_rule_review.f_workspace_id IS '所引用受控联调所属 Workspace';
COMMENT ON COLUMN tb_platform_rule_review.f_scene_key IS '明确场景键';
COMMENT ON COLUMN tb_platform_rule_review.f_rule_bundle_id IS '被评审规则版本 ID';
COMMENT ON COLUMN tb_platform_rule_review.f_rule_hash IS '评审时规则规范摘要';
COMMENT ON COLUMN tb_platform_rule_review.f_rule_version IS '评审时规则 CAS';
COMMENT ON COLUMN tb_platform_rule_review.f_scene_version IS '评审时场景 CAS';
COMMENT ON COLUMN tb_platform_rule_review.f_decision IS 'needsEvidence 或 recommendApproval；均不赋予发布能力';
COMMENT ON COLUMN tb_platform_rule_review.f_offline_run_id IS '同版本离线样例检查记录 ID，可空';
COMMENT ON COLUMN tb_platform_rule_review.f_controlled_receipt_run_id IS '同空间受控草稿回执登记 ID，可空';
COMMENT ON COLUMN tb_platform_rule_review.f_evidence_ids_json IS '同规则摘要的资料引用 ID 数组，无资料原文';
COMMENT ON COLUMN tb_platform_rule_review.f_assessment_json IS '人工核对的应用、媒体、失败和部署范围说明及缺口，无凭据/用户正文';
COMMENT ON COLUMN tb_platform_rule_review.f_reason IS '评审理由，不作为自动验证结论';
COMMENT ON COLUMN tb_platform_rule_review.f_request_id IS '评审人原请求 UUID';
COMMENT ON COLUMN tb_platform_rule_review.f_input_hash IS '原请求条件摘要，用于幂等冲突检测';
COMMENT ON COLUMN tb_platform_rule_review.f_create_user_id IS '独立评审管理员 ID';
COMMENT ON COLUMN tb_platform_rule_review.f_refresh_time IS '基础刷新时间戳';
COMMENT ON COLUMN tb_platform_rule_review.f_version IS '基础 CAS，记录追加后不修改';
COMMENT ON COLUMN tb_platform_rule_review.f_deleted IS '逻辑删除标志，原请求不可复用';
COMMENT ON COLUMN tb_platform_rule_review.f_create_time IS '服务端记录时间';
COMMENT ON COLUMN tb_platform_rule_review.f_update_time IS '服务端更新时间';

CREATE TABLE IF NOT EXISTS tb_platform_rule_test_grant (
    f_id bigint PRIMARY KEY,
    f_workspace_id bigint NOT NULL,
    f_platform_account_id bigint NOT NULL,
    f_operator_user_id bigint NOT NULL,
    f_platform_key varchar(128) NOT NULL,
    f_scene_key varchar(128) NOT NULL,
    f_scene_version bigint NOT NULL,
    f_rule_bundle_id bigint NOT NULL,
    f_rule_version bigint NOT NULL,
    f_rule_hash varchar(64) NOT NULL,
    f_adapter_key varchar(128) NOT NULL,
    f_delivery_action varchar(64) NOT NULL,
    f_identity_version integer NOT NULL,
    f_auth_version integer NOT NULL,
    f_credential_version bigint,
    f_connection_strategy_key varchar(128) NOT NULL,
    f_protocol_binding_snapshot_json text,
    f_authorized_scopes_json jsonb NOT NULL,
    f_external_identity_hash varchar(64),
    f_auth_expires_at timestamp,
    f_valid_until timestamp NOT NULL,
    f_status varchar(16) NOT NULL,
    f_request_id varchar(36) NOT NULL,
    f_input_hash varchar(64) NOT NULL,
    f_create_user_id bigint NOT NULL,
    f_update_user_id bigint NOT NULL,
    f_refresh_time bigint NOT NULL DEFAULT 0,
    f_version bigint NOT NULL DEFAULT 0,
    f_deleted smallint NOT NULL DEFAULT 0,
    f_create_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
    f_update_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP
);
COMMENT ON TABLE tb_platform_rule_test_grant IS '短期受限联调资格，独立评审且无发稿或规则激活能力';
COMMENT ON COLUMN tb_platform_rule_test_grant.f_id IS '资格 ID';
COMMENT ON COLUMN tb_platform_rule_test_grant.f_workspace_id IS '明确测试 Workspace';
COMMENT ON COLUMN tb_platform_rule_test_grant.f_platform_account_id IS '明确测试账号';
COMMENT ON COLUMN tb_platform_rule_test_grant.f_operator_user_id IS '后续实际测试操作者，本版为签发人本人';
COMMENT ON COLUMN tb_platform_rule_test_grant.f_platform_key IS '真实发布平台标识';
COMMENT ON COLUMN tb_platform_rule_test_grant.f_scene_key IS '测试场景键';
COMMENT ON COLUMN tb_platform_rule_test_grant.f_scene_version IS '签发时场景 CAS';
COMMENT ON COLUMN tb_platform_rule_test_grant.f_rule_bundle_id IS '草稿规则版本 ID';
COMMENT ON COLUMN tb_platform_rule_test_grant.f_rule_version IS '签发时规则 CAS';
COMMENT ON COLUMN tb_platform_rule_test_grant.f_rule_hash IS '签发时规则规范摘要';
COMMENT ON COLUMN tb_platform_rule_test_grant.f_adapter_key IS '规则所需适配器键，不代表 Worker 部署版本';
COMMENT ON COLUMN tb_platform_rule_test_grant.f_delivery_action IS '允许测试的实际动作，当前仅草稿保存';
COMMENT ON COLUMN tb_platform_rule_test_grant.f_identity_version IS '签发时账号身份版本';
COMMENT ON COLUMN tb_platform_rule_test_grant.f_auth_version IS '签发时账号授权版本';
COMMENT ON COLUMN tb_platform_rule_test_grant.f_credential_version IS '服务端真实凭据 CAS；隔离本地接力为空，不代表授权通过';
COMMENT ON COLUMN tb_platform_rule_test_grant.f_connection_strategy_key IS '签发时连接策略';
COMMENT ON COLUMN tb_platform_rule_test_grant.f_protocol_binding_snapshot_json IS '服务端签发时无秘密原协议绑定，fixed 历史可空';
COMMENT ON COLUMN tb_platform_rule_test_grant.f_authorized_scopes_json IS '签发时已验证 scope 快照，不能替代提交时复核';
COMMENT ON COLUMN tb_platform_rule_test_grant.f_external_identity_hash IS '服务端已核实外部身份摘要；隔离本地接力为空';
COMMENT ON COLUMN tb_platform_rule_test_grant.f_auth_expires_at IS '服务端真实授权期限 UTC；隔离本地接力为空，资格仍有独立期限';
COMMENT ON COLUMN tb_platform_rule_test_grant.f_valid_until IS '资格截止时间，UTC，不可延长，过期必须撤销后重签';
COMMENT ON COLUMN tb_platform_rule_test_grant.f_status IS 'issued/revoked，不等于真实验证结果';
COMMENT ON COLUMN tb_platform_rule_test_grant.f_request_id IS '签发人的原请求 UUID，永久唯一';
COMMENT ON COLUMN tb_platform_rule_test_grant.f_input_hash IS '原请求条件摘要，用于幂等冲突判定';
COMMENT ON COLUMN tb_platform_rule_test_grant.f_create_user_id IS '实际评审签发人';
COMMENT ON COLUMN tb_platform_rule_test_grant.f_update_user_id IS '最近撤销人或签发人';
COMMENT ON COLUMN tb_platform_rule_test_grant.f_refresh_time IS '基础刷新时间戳';
COMMENT ON COLUMN tb_platform_rule_test_grant.f_version IS 'CAS 版本，撤销时递增';
COMMENT ON COLUMN tb_platform_rule_test_grant.f_deleted IS '逻辑删除标志，原请求键不会释放';
COMMENT ON COLUMN tb_platform_rule_test_grant.f_create_time IS '服务端创建时间';
COMMENT ON COLUMN tb_platform_rule_test_grant.f_update_time IS '服务端最近更新时间';

CREATE TABLE IF NOT EXISTS tb_platform_validation_run (
    f_id bigint PRIMARY KEY,
    f_scene_key varchar(128) NOT NULL,
    f_rule_bundle_id bigint NOT NULL,
    f_rule_hash varchar(64) NOT NULL,
    f_rule_version bigint NOT NULL,
    f_scene_version bigint NOT NULL,
    f_run_type varchar(32) NOT NULL,
    f_workspace_id bigint,
    f_platform_account_id bigint,
    f_package_version_id bigint,
    f_attempt_id bigint,
    f_receipt_id bigint,
    f_test_grant_id bigint,
    f_adapter_key varchar(128) NOT NULL,
    f_adapter_version integer,
    f_passed boolean NOT NULL,
    f_request_id varchar(36) NOT NULL,
    f_input_hash varchar(64) NOT NULL,
    f_result_json jsonb NOT NULL,
    f_create_user_id bigint NOT NULL,
    f_refresh_time bigint NOT NULL DEFAULT 0,
    f_version bigint NOT NULL DEFAULT 0,
    f_deleted smallint NOT NULL DEFAULT 0,
    f_create_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
    f_update_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP
);
COMMENT ON TABLE tb_platform_validation_run IS '规则离线检查与已有投递回执或受控异常的追加式关联；关联不等于规则已验证';
COMMENT ON COLUMN tb_platform_validation_run.f_id IS '全局验证记录 ID';
COMMENT ON COLUMN tb_platform_validation_run.f_scene_key IS '验证时的稳定场景键';
COMMENT ON COLUMN tb_platform_validation_run.f_rule_bundle_id IS '被检查的不可变规则版本 ID；草稿改动后原结论失效';
COMMENT ON COLUMN tb_platform_validation_run.f_rule_hash IS '被检查时的规范规则 SHA-256';
COMMENT ON COLUMN tb_platform_validation_run.f_rule_version IS '检查时规则 CAS';
COMMENT ON COLUMN tb_platform_validation_run.f_scene_version IS '检查时场景 CAS';
COMMENT ON COLUMN tb_platform_validation_run.f_run_type IS 'offline 离线检查，deliveryObservation 普通观察，controlledDraftReceipt 受控草稿，controlledSubmissionReceipt 受控投稿受理，controlledAttemptOutcome 受控失败/未知；关联本身不能授权上线';
COMMENT ON COLUMN tb_platform_validation_run.f_workspace_id IS '投递观察时的租户空间；离线记录为空';
COMMENT ON COLUMN tb_platform_validation_run.f_platform_account_id IS '投递观察时的账号 ID；离线记录为空';
COMMENT ON COLUMN tb_platform_validation_run.f_package_version_id IS '投递观察时的冻结包版本 ID；离线记录为空';
COMMENT ON COLUMN tb_platform_validation_run.f_attempt_id IS '投递观察时的正式 Attempt ID；离线记录为空';
COMMENT ON COLUMN tb_platform_validation_run.f_receipt_id IS '草稿、投稿受理或受控异常的回执 ID；离线记录为空，按记录类型去重';
COMMENT ON COLUMN tb_platform_validation_run.f_test_grant_id IS '受控成功或异常关联的原联调资格；普通观察与离线检查为空';
COMMENT ON COLUMN tb_platform_validation_run.f_adapter_key IS '检查时声明的适配器键';
COMMENT ON COLUMN tb_platform_validation_run.f_adapter_version IS '离线检查为当前 API 实例声明版本；投递观察为原 Attempt 执行 Worker 快照，旧记录可空';
COMMENT ON COLUMN tb_platform_validation_run.f_passed IS '仅离线样例检查结论；成功或异常回执关联固定为 false，不作为验证通过';
COMMENT ON COLUMN tb_platform_validation_run.f_request_id IS '原管理员范围内永久唯一的请求 UUID';
COMMENT ON COLUMN tb_platform_validation_run.f_input_hash IS '场景与规则 CAS 及样例输入的摘要；不存原始字段或密钥';
COMMENT ON COLUMN tb_platform_validation_run.f_result_json IS '脱敏离线检查结果或投递观察摘要，不含正文、凭据或远端回执原文';
COMMENT ON COLUMN tb_platform_validation_run.f_create_user_id IS '实际发起检查并登记的管理员';
COMMENT ON COLUMN tb_platform_validation_run.f_refresh_time IS '基础刷新时间戳';
COMMENT ON COLUMN tb_platform_validation_run.f_version IS '基础 CAS，记录创建后不得修改';
COMMENT ON COLUMN tb_platform_validation_run.f_deleted IS '逻辑删除标记，请求键即使删除也不可复用';
COMMENT ON COLUMN tb_platform_validation_run.f_create_time IS '服务端记录创建时间';
COMMENT ON COLUMN tb_platform_validation_run.f_update_time IS '服务端记录更新时间';

CREATE TABLE IF NOT EXISTS tb_platform_integration_submission (
    f_id bigint PRIMARY KEY,
    f_workspace_id bigint NOT NULL,
    f_scene_key varchar(128) NOT NULL,
    f_rule_bundle_id bigint NOT NULL,
    f_rule_hash varchar(64) NOT NULL,
    f_rule_version bigint NOT NULL,
    f_scene_version bigint NOT NULL,
    f_observation_run_id bigint NOT NULL,
    f_observation_type varchar(32) NOT NULL,
    f_attempt_id bigint NOT NULL,
    f_platform_account_id bigint NOT NULL,
    f_test_grant_id bigint NOT NULL,
    f_adapter_key varchar(128) NOT NULL,
    f_adapter_version integer,
    f_source_kind varchar(32) NOT NULL,
    f_reported_outcome varchar(32) NOT NULL,
    f_artifact_sha256 varchar(64) NOT NULL,
    f_artifact_reference varchar(128) NOT NULL,
    f_application_hash varchar(64) NOT NULL,
    f_device_scope varchar(32) NOT NULL,
    f_observed_at_utc timestamp NOT NULL,
    f_scope_note varchar(500) NOT NULL,
    f_request_id varchar(36) NOT NULL,
    f_input_hash varchar(64) NOT NULL,
    f_create_user_id bigint NOT NULL,
    f_refresh_time bigint NOT NULL DEFAULT 0,
    f_version bigint NOT NULL DEFAULT 0,
    f_deleted smallint NOT NULL DEFAULT 0,
    f_create_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
    f_update_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP
);
COMMENT ON TABLE tb_platform_integration_submission IS '受控 Attempt 的联调材料索引和人工声明；待独立核验，不是供应商结果或规则通过事实';
COMMENT ON COLUMN tb_platform_integration_submission.f_observation_run_id IS '同空间同规则的受控内部观察 ID，可追加不同原件补充材料';
COMMENT ON COLUMN tb_platform_integration_submission.f_observation_type IS 'controlledDraftReceipt、controlledSubmissionReceipt 或 controlledAttemptOutcome';
COMMENT ON COLUMN tb_platform_integration_submission.f_reported_outcome IS '人工观察，不是供应商最终状态';
COMMENT ON COLUMN tb_platform_integration_submission.f_artifact_sha256 IS '外部原件的提交者声明 SHA-256，尚需独立读取原件核验';
COMMENT ON COLUMN tb_platform_integration_submission.f_artifact_reference IS '提交者声明的待核验不透明索引，不保存公开 URL 或令牌';
COMMENT ON COLUMN tb_platform_integration_submission.f_application_hash IS '测试应用标识摘要，不能证明授权范围';
COMMENT ON COLUMN tb_platform_integration_submission.f_device_scope IS '人工申报的测试设备分类';
COMMENT ON COLUMN tb_platform_integration_submission.f_observed_at_utc IS '提交者声明的 UTC 观察时间';
COMMENT ON COLUMN tb_platform_integration_submission.f_scope_note IS '测试范围及待核对项，不含平台原始回执';
COMMENT ON COLUMN tb_platform_integration_submission.f_request_id IS '提交人范围内永久唯一的原请求 UUID';
COMMENT ON COLUMN tb_platform_integration_submission.f_input_hash IS '请求输入摘要，用于原请求恢复与冲突识别';

CREATE TABLE IF NOT EXISTS tb_platform_evidence_artifact (
    f_id bigint PRIMARY KEY,
    f_workspace_id bigint NOT NULL,
    f_storage_key varchar(256) NOT NULL,
    f_sha256 varchar(64) NOT NULL,
    f_size_bytes bigint NOT NULL,
    f_content_type varchar(64) NOT NULL,
    f_request_id varchar(36) NOT NULL,
    f_create_user_id bigint NOT NULL,
    f_refresh_time bigint NOT NULL DEFAULT 0,
    f_version bigint NOT NULL DEFAULT 0,
    f_deleted smallint NOT NULL DEFAULT 0,
    f_create_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
    f_update_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP
);
COMMENT ON TABLE tb_platform_evidence_artifact IS '独立 Bucket 的有界联调原件索引；原件不在普通素材目录或公开路径';
COMMENT ON COLUMN tb_platform_evidence_artifact.f_workspace_id IS '原件所属受控测试空间';
COMMENT ON COLUMN tb_platform_evidence_artifact.f_storage_key IS '服务端生成的私有对象 Key，不进入普通响应';
COMMENT ON COLUMN tb_platform_evidence_artifact.f_sha256 IS '上传时从实际原件字节计算的 SHA-256';
COMMENT ON COLUMN tb_platform_evidence_artifact.f_size_bytes IS '实际原件体量，单位字节';
COMMENT ON COLUMN tb_platform_evidence_artifact.f_content_type IS '按文件签名识别的 PNG、JPEG 或 PDF';
COMMENT ON COLUMN tb_platform_evidence_artifact.f_request_id IS '上传人原请求 UUID，永久幂等';
COMMENT ON COLUMN tb_platform_evidence_artifact.f_create_user_id IS '实际上传管理员 ID';

CREATE TABLE IF NOT EXISTS tb_platform_integration_assessment (
    f_id bigint PRIMARY KEY,
    f_workspace_id bigint NOT NULL,
    f_scene_key varchar(128) NOT NULL,
    f_rule_bundle_id bigint NOT NULL,
    f_rule_hash varchar(64) NOT NULL,
    f_rule_version bigint NOT NULL,
    f_scene_version bigint NOT NULL,
    f_submission_id bigint NOT NULL,
    f_observation_run_id bigint NOT NULL,
    f_attempt_id bigint NOT NULL,
    f_artifact_id bigint NOT NULL,
    f_artifact_sha256 varchar(64) NOT NULL,
    f_scope varchar(32) NOT NULL,
    f_decision varchar(32) NOT NULL,
    f_reason varchar(500) NOT NULL,
    f_request_id varchar(36) NOT NULL,
    f_input_hash varchar(64) NOT NULL,
    f_create_user_id bigint NOT NULL,
    f_refresh_time bigint NOT NULL DEFAULT 0,
    f_version bigint NOT NULL DEFAULT 0,
    f_deleted smallint NOT NULL DEFAULT 0,
    f_create_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
    f_update_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP
);
COMMENT ON TABLE tb_platform_integration_assessment IS '独立评审人逐份核对原件的追加式意见；corroborated 也不等于规则通过或平台验收';
COMMENT ON COLUMN tb_platform_integration_assessment.f_workspace_id IS '原受控测试空间';
COMMENT ON COLUMN tb_platform_integration_assessment.f_submission_id IS '被核对的外部材料提交索引 ID';
COMMENT ON COLUMN tb_platform_integration_assessment.f_observation_run_id IS '材料引用的原受控内部观察 ID';
COMMENT ON COLUMN tb_platform_integration_assessment.f_attempt_id IS '原受控 Attempt ID';
COMMENT ON COLUMN tb_platform_integration_assessment.f_artifact_id IS '服务器读回并重算摘要的私有原件 ID';
COMMENT ON COLUMN tb_platform_integration_assessment.f_artifact_sha256 IS '核对时原件实际 SHA-256，与提交快照一致';
COMMENT ON COLUMN tb_platform_integration_assessment.f_scope IS '本条意见针对的单一材料范围，不覆盖整个场景';
COMMENT ON COLUMN tb_platform_integration_assessment.f_decision IS 'corroborated/contradicted/inconclusive，仅为独立人工意见';
COMMENT ON COLUMN tb_platform_integration_assessment.f_reason IS '人工核对理由与缺口，不含正文、密钥或平台原始回执';
COMMENT ON COLUMN tb_platform_integration_assessment.f_request_id IS '评审人原请求 UUID，不随删除释放';
COMMENT ON COLUMN tb_platform_integration_assessment.f_input_hash IS '评审请求输入摘要，用于幂等冲突判定';
COMMENT ON COLUMN tb_platform_integration_assessment.f_create_user_id IS '独立于上传人、原操作者和规则编辑者的评审人';

CREATE TABLE IF NOT EXISTS tb_platform_rule_transition (
    f_id bigint PRIMARY KEY,
    f_workspace_id bigint NOT NULL,
    f_scene_key varchar(128) NOT NULL,
    f_rule_bundle_id bigint NOT NULL,
    f_rule_hash varchar(64) NOT NULL,
    f_scene_version bigint NOT NULL,
    f_rule_version_before bigint NOT NULL,
    f_rule_version_after bigint NOT NULL,
    f_before_status varchar(32) NOT NULL,
    f_after_status varchar(32) NOT NULL,
    f_review_id bigint NOT NULL,
    f_editor_user_id bigint,
    f_production_approval_id bigint,
    f_request_id varchar(36) NOT NULL,
    f_input_hash varchar(64) NOT NULL,
    f_reason varchar(500) NOT NULL,
    f_create_user_id bigint NOT NULL,
    f_refresh_time bigint NOT NULL DEFAULT 0,
    f_version bigint NOT NULL DEFAULT 0,
    f_deleted smallint NOT NULL DEFAULT 0,
    f_create_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
    f_update_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP
);
COMMENT ON TABLE tb_platform_rule_transition IS '规则生命周期追加式转移记录；进入审核中不代表验证、灰度或生产批准';
COMMENT ON COLUMN tb_platform_rule_transition.f_rule_version_before IS '证据引用的原规则 CAS，状态转移后不可按新 CAS 冒认旧材料';
COMMENT ON COLUMN tb_platform_rule_transition.f_rule_version_after IS '写入审核中状态后的规则 CAS';
COMMENT ON COLUMN tb_platform_rule_transition.f_review_id IS '转移时引用的当前独立规则评审建议';
COMMENT ON COLUMN tb_platform_rule_transition.f_editor_user_id IS '转移前最后编辑者身份；旧事件未知时不得据此完成正式验证';
COMMENT ON COLUMN tb_platform_rule_transition.f_request_id IS '发起人范围内永久唯一原请求键，不随删除释放';
COMMENT ON COLUMN tb_platform_rule_transition.f_input_hash IS '冻结输入摘要，用于重复请求条件冲突核对';

CREATE TABLE IF NOT EXISTS tb_platform_rule_verification (
    f_id bigint PRIMARY KEY,
    f_workspace_id bigint NOT NULL,
    f_scene_key varchar(128) NOT NULL,
    f_rule_bundle_id bigint NOT NULL,
    f_rule_hash varchar(64) NOT NULL,
    f_source_rule_version bigint NOT NULL,
    f_scene_version bigint NOT NULL,
    f_transition_id bigint NOT NULL,
    f_review_id bigint NOT NULL,
    f_official_evidence_id bigint NOT NULL,
    f_assessment_ids_json jsonb NOT NULL,
    f_platform_account_id bigint NOT NULL,
    f_application_hash varchar(64) NOT NULL,
    f_adapter_key varchar(128) NOT NULL,
    f_adapter_version integer NOT NULL,
    f_provider_status_receipt_id bigint,
    f_verified_at_utc timestamp NOT NULL,
    f_valid_until_utc timestamp NOT NULL,
    f_scope_note varchar(500) NOT NULL,
    f_reason varchar(500) NOT NULL,
    f_request_id varchar(36) NOT NULL,
    f_input_hash varchar(64) NOT NULL,
    f_create_user_id bigint NOT NULL,
    f_refresh_time bigint NOT NULL DEFAULT 0,
    f_version bigint NOT NULL DEFAULT 0,
    f_deleted smallint NOT NULL DEFAULT 0,
    f_create_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
    f_update_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP
);
COMMENT ON TABLE tb_platform_rule_verification IS '独立核对人签署原规则 CAS 的验证证据与有效期；不授予场景发布资格';
COMMENT ON COLUMN tb_platform_rule_verification.f_transition_id IS 'draft 进入 inReview 的冻结事件 ID';
COMMENT ON COLUMN tb_platform_rule_verification.f_source_rule_version IS '转移前证据引用的规则 CAS；不按 validated 状态后的 CAS 冒认';
COMMENT ON COLUMN tb_platform_rule_verification.f_assessment_ids_json IS '五类范围各选一条受控原件的独立意见 ID';
COMMENT ON COLUMN tb_platform_rule_verification.f_application_hash IS '同一受控应用标识摘要，不是凭据或权限令牌';
COMMENT ON COLUMN tb_platform_rule_verification.f_platform_account_id IS '所选受控联调账号 ID；不扩大至其他账号';
COMMENT ON COLUMN tb_platform_rule_verification.f_provider_status_receipt_id IS '投稿专用最新已认证 public 审核回执 ID；草稿为空，测试模拟审核不代表真实平台';
COMMENT ON COLUMN tb_platform_rule_verification.f_verified_at_utc IS '验证签署时间，UTC';
COMMENT ON COLUMN tb_platform_rule_verification.f_valid_until_utc IS '本次证据签署失效时间，UTC；到期不能据此激活';
COMMENT ON COLUMN tb_platform_rule_verification.f_scope_note IS '人工核对的账号、应用、媒体、异常与 Worker 范围，不含敏感内容';
COMMENT ON COLUMN tb_platform_rule_verification.f_reason IS '独立签署理由与局限';
COMMENT ON COLUMN tb_platform_rule_verification.f_request_id IS '验证人范围内永久唯一请求键';
COMMENT ON COLUMN tb_platform_rule_verification.f_input_hash IS '原请求条件摘要，用于幂等冲突检测';
COMMENT ON COLUMN tb_platform_rule_verification.f_create_user_id IS '独立于编辑、提交、原评审和材料核对者的签署人';

CREATE TABLE IF NOT EXISTS tb_platform_rule_canary (
    f_id bigint PRIMARY KEY,
    f_scene_key varchar(128) NOT NULL,
    f_workspace_id bigint NOT NULL,
    f_platform_account_id bigint NOT NULL,
    f_rule_bundle_id bigint NOT NULL,
    f_rule_hash varchar(64) NOT NULL,
    f_verification_id bigint NOT NULL,
    f_test_grant_id bigint NOT NULL,
    f_application_hash varchar(64) NOT NULL,
    f_identity_version integer NOT NULL,
    f_auth_version integer NOT NULL,
    f_credential_version bigint NOT NULL,
    f_adapter_version integer NOT NULL,
    f_valid_until_utc timestamp NOT NULL,
    f_scene_version bigint NOT NULL,
    f_status varchar(32) NOT NULL,
    f_request_id varchar(36) NOT NULL,
    f_input_hash varchar(64) NOT NULL,
    f_reason varchar(500) NOT NULL,
    f_create_user_id bigint NOT NULL,
    f_update_user_id bigint NOT NULL,
    f_refresh_time bigint NOT NULL DEFAULT 0,
    f_version bigint NOT NULL DEFAULT 0,
    f_deleted smallint NOT NULL DEFAULT 0,
    f_create_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
    f_update_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP
);
COMMENT ON TABLE tb_platform_rule_canary IS '按场景及指定空间账号持久灰度；验证签署不能自动扩大到同空间其他账号';
COMMENT ON COLUMN tb_platform_rule_canary.f_scene_key IS '稳定发布场景，和场景灰度指针共同决定选择';
COMMENT ON COLUMN tb_platform_rule_canary.f_workspace_id IS '实际灰度 Workspace 边界';
COMMENT ON COLUMN tb_platform_rule_canary.f_platform_account_id IS '唯一获准受众账号，不按 Workspace 自动扩散';
COMMENT ON COLUMN tb_platform_rule_canary.f_rule_bundle_id IS '不可变灰度规则版本 ID';
COMMENT ON COLUMN tb_platform_rule_canary.f_rule_hash IS '冻结规则 SHA-256 摘要';
COMMENT ON COLUMN tb_platform_rule_canary.f_verification_id IS '原账号与应用范围的独立验证记录 ID';
COMMENT ON COLUMN tb_platform_rule_canary.f_test_grant_id IS '原受控草稿对应的联调资格 ID，撤销后灰度随即失效';
COMMENT ON COLUMN tb_platform_rule_canary.f_application_hash IS '验证时应用标识摘要，运行时重新计算，不保存 AppID/Secret';
COMMENT ON COLUMN tb_platform_rule_canary.f_identity_version IS '激活时已核实账号身份业务版本';
COMMENT ON COLUMN tb_platform_rule_canary.f_auth_version IS '激活时账号授权业务版本';
COMMENT ON COLUMN tb_platform_rule_canary.f_credential_version IS '原受控测试资格的凭据版本，换 Secret 后必须失效';
COMMENT ON COLUMN tb_platform_rule_canary.f_adapter_version IS '经验证且本实例已部署的投递执行器版本';
COMMENT ON COLUMN tb_platform_rule_canary.f_valid_until_utc IS '不得超过原签署期限，过期立即拒绝新提交';
COMMENT ON COLUMN tb_platform_rule_canary.f_scene_version IS '灰度指针写入后的场景 CAS，漂移则阻断灰度';
COMMENT ON COLUMN tb_platform_rule_canary.f_status IS 'active/revoked，历史不删除';
COMMENT ON COLUMN tb_platform_rule_canary.f_request_id IS '批准人范围内永久唯一原请求键';
COMMENT ON COLUMN tb_platform_rule_canary.f_input_hash IS '原请求输入摘要，拒绝同键不同条件';
COMMENT ON COLUMN tb_platform_rule_canary.f_reason IS '独立批准范围和理由，不含秘密';
COMMENT ON COLUMN tb_platform_rule_canary.f_create_user_id IS '独立灰度批准人';
COMMENT ON COLUMN tb_platform_rule_canary.f_update_user_id IS '最近执行撤销的管理员';
COMMENT ON COLUMN tb_platform_rule_canary.f_refresh_time IS '刷新时间戳';
COMMENT ON COLUMN tb_platform_rule_canary.f_version IS '灰度行 CAS';
COMMENT ON COLUMN tb_platform_rule_canary.f_deleted IS '逻辑删除标记，历史记录不复用';
COMMENT ON COLUMN tb_platform_rule_canary.f_create_time IS '创建时间';
COMMENT ON COLUMN tb_platform_rule_canary.f_update_time IS '更新时间';

CREATE UNIQUE INDEX IF NOT EXISTS ux_tb_social_platform_key ON tb_social_platform (f_platform_key);
CREATE INDEX IF NOT EXISTS idx_tb_social_platform_status ON tb_social_platform (f_status, f_platform_key) WHERE f_deleted = 0;
CREATE INDEX IF NOT EXISTS idx_tb_social_platform_stage ON tb_social_platform (f_catalog_stage, f_platform_key) WHERE f_deleted = 0;
CREATE UNIQUE INDEX IF NOT EXISTS ux_tb_platform_application_key
    ON tb_platform_application (f_platform_key, f_application_key) WHERE f_deleted = 0;
CREATE INDEX IF NOT EXISTS idx_tb_platform_application_platform
    ON tb_platform_application (f_platform_key, f_status, f_application_key) WHERE f_deleted = 0;
CREATE INDEX IF NOT EXISTS idx_tb_platform_dictionary_platform_scene_key
    ON tb_platform_dictionary_snapshot (f_platform_key, f_scene_key, f_dictionary_key, f_id DESC)
    WHERE f_deleted = 0;
CREATE INDEX IF NOT EXISTS idx_tb_platform_dictionary_status_expiry
    ON tb_platform_dictionary_snapshot (f_platform_key, f_dictionary_key, f_status, f_expires_at DESC)
    WHERE f_deleted = 0;
CREATE UNIQUE INDEX IF NOT EXISTS ux_tb_platform_dictionary_refresh_request
    ON tb_platform_dictionary_refresh_run (f_request_id) WHERE f_deleted = 0;
CREATE INDEX IF NOT EXISTS idx_tb_platform_dictionary_refresh_target
    ON tb_platform_dictionary_refresh_run (f_platform_key, f_scene_key, f_dictionary_key, f_started_at DESC)
    WHERE f_deleted = 0;
CREATE INDEX IF NOT EXISTS idx_tb_platform_media_policy_scene_rule
    ON tb_platform_media_policy (f_scene_key, f_rule_bundle_id, f_role, f_id DESC)
    WHERE f_deleted = 0;
CREATE UNIQUE INDEX IF NOT EXISTS ux_tb_platform_media_policy_scene_rule_role
    ON tb_platform_media_policy (f_scene_key, f_rule_bundle_id, f_role)
    WHERE f_deleted = 0 AND f_rule_bundle_id IS NOT NULL;
CREATE UNIQUE INDEX IF NOT EXISTS ux_tb_platform_media_policy_scene_default_role
    ON tb_platform_media_policy (f_scene_key, f_role)
    WHERE f_deleted = 0 AND f_rule_bundle_id IS NULL;
CREATE INDEX IF NOT EXISTS idx_tb_platform_style_template_scene_key_version
    ON tb_platform_style_template (f_scene_key, f_template_key, f_template_version DESC)
    WHERE f_deleted = 0;
CREATE UNIQUE INDEX IF NOT EXISTS ux_tb_platform_style_template_scene_key_version
    ON tb_platform_style_template (f_scene_key, f_template_key, f_template_version)
    WHERE f_deleted = 0;
CREATE UNIQUE INDEX IF NOT EXISTS ux_tb_platform_scene_key ON tb_platform_scene (f_scene_key);
CREATE INDEX IF NOT EXISTS idx_tb_platform_scene_platform ON tb_platform_scene (f_platform_key, f_scene_key) WHERE f_deleted = 0;
CREATE UNIQUE INDEX IF NOT EXISTS ux_tb_platform_rule_scene_version ON tb_platform_rule_bundle (f_scene_key, f_version_no);
CREATE INDEX IF NOT EXISTS idx_tb_platform_rule_scene_status ON tb_platform_rule_bundle (f_scene_key, f_status, f_version_no DESC) WHERE f_deleted = 0;
CREATE UNIQUE INDEX IF NOT EXISTS ux_tb_platform_rule_test_grant_request
    ON tb_platform_rule_test_grant (f_create_user_id, f_request_id);
CREATE UNIQUE INDEX IF NOT EXISTS ux_tb_platform_rule_test_grant_issued_target
    ON tb_platform_rule_test_grant (f_workspace_id, f_platform_account_id, f_operator_user_id, f_rule_bundle_id)
    WHERE f_status = 'issued';
CREATE INDEX IF NOT EXISTS idx_tb_platform_rule_test_grant_workspace_rule
    ON tb_platform_rule_test_grant (f_workspace_id, f_scene_key, f_rule_bundle_id, f_id DESC)
    WHERE f_deleted = 0;
CREATE INDEX IF NOT EXISTS idx_tb_platform_evidence_scene ON tb_platform_evidence (f_scene_key, f_id DESC) WHERE f_deleted = 0;
CREATE INDEX IF NOT EXISTS idx_tb_platform_evidence_rule ON tb_platform_evidence (f_rule_bundle_id, f_rule_hash) WHERE f_deleted = 0;
CREATE UNIQUE INDEX IF NOT EXISTS ux_tb_platform_rule_review_request
    ON tb_platform_rule_review (f_create_user_id, f_request_id);
CREATE INDEX IF NOT EXISTS idx_tb_platform_rule_review_workspace_rule
    ON tb_platform_rule_review (f_workspace_id, f_scene_key, f_rule_bundle_id, f_id DESC) WHERE f_deleted = 0;
CREATE UNIQUE INDEX IF NOT EXISTS ux_tb_platform_validation_run_request
    ON tb_platform_validation_run (f_create_user_id, f_request_id);
CREATE INDEX IF NOT EXISTS idx_tb_platform_validation_run_rule
    ON tb_platform_validation_run (f_scene_key, f_rule_bundle_id, f_id DESC) WHERE f_deleted = 0;
CREATE UNIQUE INDEX IF NOT EXISTS ux_tb_platform_validation_run_delivery_receipt
    ON tb_platform_validation_run (f_receipt_id)
    WHERE f_run_type = 'deliveryObservation' AND f_receipt_id IS NOT NULL;
CREATE UNIQUE INDEX IF NOT EXISTS ux_tb_platform_validation_run_controlled_receipt
    ON tb_platform_validation_run (f_receipt_id)
    WHERE f_run_type = 'controlledDraftReceipt' AND f_receipt_id IS NOT NULL;
CREATE INDEX IF NOT EXISTS idx_tb_platform_validation_run_controlled_workspace
    ON tb_platform_validation_run (f_workspace_id, f_scene_key, f_rule_bundle_id, f_id DESC)
    WHERE f_run_type = 'controlledDraftReceipt' AND f_deleted = 0;
CREATE UNIQUE INDEX IF NOT EXISTS ux_tb_platform_validation_run_controlled_submission_receipt
    ON tb_platform_validation_run (f_receipt_id)
    WHERE f_run_type = 'controlledSubmissionReceipt' AND f_receipt_id IS NOT NULL;
CREATE INDEX IF NOT EXISTS idx_tb_platform_validation_run_controlled_submission_workspace
    ON tb_platform_validation_run (f_workspace_id, f_scene_key, f_rule_bundle_id, f_id DESC)
    WHERE f_run_type = 'controlledSubmissionReceipt' AND f_deleted = 0;
CREATE UNIQUE INDEX IF NOT EXISTS ux_tb_platform_validation_run_controlled_outcome_attempt
    ON tb_platform_validation_run (f_attempt_id)
    WHERE f_run_type = 'controlledAttemptOutcome' AND f_attempt_id IS NOT NULL;
CREATE INDEX IF NOT EXISTS idx_tb_platform_validation_run_controlled_outcome_workspace
    ON tb_platform_validation_run (f_workspace_id, f_scene_key, f_rule_bundle_id, f_id DESC)
    WHERE f_run_type = 'controlledAttemptOutcome' AND f_deleted = 0;
CREATE INDEX IF NOT EXISTS idx_tb_platform_validation_run_delivery_workspace
    ON tb_platform_validation_run (f_workspace_id, f_scene_key, f_rule_bundle_id, f_id DESC)
    WHERE f_run_type = 'deliveryObservation' AND f_deleted = 0;
CREATE UNIQUE INDEX IF NOT EXISTS ux_tb_platform_integration_submission_request
    ON tb_platform_integration_submission (f_create_user_id, f_request_id);
CREATE UNIQUE INDEX IF NOT EXISTS ux_tb_platform_integration_submission_artifact
    ON tb_platform_integration_submission (f_observation_run_id, f_artifact_sha256);
CREATE INDEX IF NOT EXISTS idx_tb_platform_integration_submission_workspace
    ON tb_platform_integration_submission (f_workspace_id, f_scene_key, f_rule_bundle_id, f_id DESC)
    WHERE f_deleted = 0;
CREATE UNIQUE INDEX IF NOT EXISTS ux_tb_platform_evidence_artifact_request
    ON tb_platform_evidence_artifact (f_create_user_id, f_request_id);
CREATE UNIQUE INDEX IF NOT EXISTS ux_tb_platform_evidence_artifact_storage
    ON tb_platform_evidence_artifact (f_storage_key);
CREATE UNIQUE INDEX IF NOT EXISTS ux_tb_platform_integration_assessment_request
    ON tb_platform_integration_assessment (f_create_user_id, f_request_id);
CREATE INDEX IF NOT EXISTS idx_tb_platform_integration_assessment_workspace
    ON tb_platform_integration_assessment (f_workspace_id, f_scene_key, f_rule_bundle_id, f_id DESC)
    WHERE f_deleted = 0;
CREATE INDEX IF NOT EXISTS idx_tb_platform_integration_assessment_submission
    ON tb_platform_integration_assessment (f_submission_id, f_scope, f_id DESC) WHERE f_deleted = 0;
CREATE UNIQUE INDEX IF NOT EXISTS ux_tb_platform_rule_transition_request
    ON tb_platform_rule_transition (f_create_user_id, f_request_id);
CREATE UNIQUE INDEX IF NOT EXISTS ux_tb_platform_rule_transition_review_stage
    ON tb_platform_rule_transition (f_rule_bundle_id, f_after_status) WHERE f_after_status = 'inReview';
CREATE INDEX IF NOT EXISTS idx_tb_platform_rule_transition_workspace
    ON tb_platform_rule_transition (f_workspace_id, f_scene_key, f_rule_bundle_id, f_id DESC) WHERE f_deleted = 0;
CREATE UNIQUE INDEX IF NOT EXISTS ux_tb_platform_rule_verification_request
    ON tb_platform_rule_verification (f_create_user_id, f_request_id);
CREATE UNIQUE INDEX IF NOT EXISTS ux_tb_platform_rule_verification_rule
    ON tb_platform_rule_verification (f_rule_bundle_id);
CREATE INDEX IF NOT EXISTS idx_tb_platform_rule_verification_workspace
    ON tb_platform_rule_verification (f_workspace_id, f_scene_key, f_rule_bundle_id, f_id DESC) WHERE f_deleted = 0;
CREATE UNIQUE INDEX IF NOT EXISTS ux_tb_platform_rule_canary_request
    ON tb_platform_rule_canary (f_create_user_id, f_request_id);
CREATE UNIQUE INDEX IF NOT EXISTS ux_tb_platform_rule_canary_scene_active
    ON tb_platform_rule_canary (f_scene_key) WHERE f_status = 'active' AND f_deleted = 0;
CREATE INDEX IF NOT EXISTS idx_tb_platform_rule_canary_target
    ON tb_platform_rule_canary (f_scene_key, f_workspace_id, f_platform_account_id)
    WHERE f_status = 'active' AND f_deleted = 0;

CREATE TABLE IF NOT EXISTS tb_platform_config_import (
    f_id bigint PRIMARY KEY,
    f_create_user_id bigint NOT NULL,
    f_request_id varchar(36) NOT NULL,
    f_request_hash varchar(64) NOT NULL,
    f_package_hash varchar(64) NOT NULL,
    f_platform_key varchar(64) NOT NULL,
    f_reason varchar(500) NOT NULL,
    f_package_json jsonb NOT NULL,
    f_result_json jsonb,
    f_refresh_time bigint NOT NULL DEFAULT 0,
    f_version bigint NOT NULL DEFAULT 0,
    f_deleted smallint NOT NULL DEFAULT 0,
    f_create_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
    f_update_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP
);
COMMENT ON TABLE tb_platform_config_import IS '全局平台配置导入永久回执，不是平台目录或租户发布包';
COMMENT ON COLUMN tb_platform_config_import.f_id IS '导入回执 ID';
COMMENT ON COLUMN tb_platform_config_import.f_create_user_id IS '原管理员 ID，同时为永久幂等与恢复查询范围';
COMMENT ON COLUMN tb_platform_config_import.f_request_id IS '原管理员范围内永久唯一的小写 UUID，不因停用或逻辑删除复用';
COMMENT ON COLUMN tb_platform_config_import.f_request_hash IS '包摘要、原预览摘要、接受缺口与导入原因的 SHA-256';
COMMENT ON COLUMN tb_platform_config_import.f_package_hash IS '规范化清单 SHA-256，不是签名或真实联调证明';
COMMENT ON COLUMN tb_platform_config_import.f_platform_key IS '真实发布平台稳定身份';
COMMENT ON COLUMN tb_platform_config_import.f_reason IS '导入原因，最多 500 字符，不得包含秘密或私人内容';
COMMENT ON COLUMN tb_platform_config_import.f_package_json IS '原始规范配置封套，仅作导入溯源，不是生效规则来源';
COMMENT ON COLUMN tb_platform_config_import.f_result_json IS '同事务写入的不可变提交回执；仅未提交占位期间为空';
COMMENT ON COLUMN tb_platform_config_import.f_refresh_time IS '基础刷新时间戳';
COMMENT ON COLUMN tb_platform_config_import.f_version IS '基础 CAS，只在同事务完成回执时推进';
COMMENT ON COLUMN tb_platform_config_import.f_deleted IS '逻辑删除标记，不释放永久请求键';
COMMENT ON COLUMN tb_platform_config_import.f_create_time IS '导入创建时间';
COMMENT ON COLUMN tb_platform_config_import.f_update_time IS '回执完成时间';

CREATE UNIQUE INDEX IF NOT EXISTS ux_tb_platform_config_import_request
    ON tb_platform_config_import (f_create_user_id, f_request_id);
CREATE INDEX IF NOT EXISTS idx_tb_platform_config_import_platform
    ON tb_platform_config_import (f_platform_key, f_id DESC);

CREATE TABLE IF NOT EXISTS tb_platform_account (
    f_id bigint NOT NULL, -- 主键 ID
    f_workspace_id bigint NOT NULL, -- 工作空间 ID
    f_platform_key varchar(64), -- 平台标识
    f_account_name varchar(255), -- 平台账号名称
    f_display_name varchar(255), -- 展示名称
    f_external_account_id varchar(255), -- 外部平台账号 ID
    f_identity_binding varchar(32) NOT NULL DEFAULT 'unknown',
    f_identity_version integer NOT NULL DEFAULT 1,
    f_verified_external_identity varchar(255),
    f_auth_version integer NOT NULL DEFAULT 1,
    f_scopes_json text NOT NULL DEFAULT '[]',
    f_auth_expires_at timestamp,
    f_connection_verified_at timestamp,
    f_connection_valid_until timestamp,
    f_connection_strategy_key varchar(128),
    f_connection_binding_json text,
    f_author_name varchar(128), -- 默认作者署名
    f_auth_status varchar(32) DEFAULT 'unconfigured', -- 授权状态
    f_credential_ref varchar(255), -- 凭据引用标识
    f_last_auth_time timestamp, -- 最近授权时间
    f_active boolean NOT NULL DEFAULT false, -- 是否当前激活账号
    f_status varchar(32) DEFAULT 'active', -- 账号状态
    f_meta_json text DEFAULT '{}', -- 扩展元数据 JSON
    f_create_user_id bigint DEFAULT 0, -- 创建用户 ID
    f_update_user_id bigint DEFAULT 0, -- 更新用户 ID
    f_refresh_time bigint NOT NULL DEFAULT 0, -- 刷新时间戳
    f_version bigint NOT NULL DEFAULT 0, -- 乐观锁版本号
    f_deleted smallint NOT NULL DEFAULT 0, -- 逻辑删除标记
    f_create_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP, -- 创建时间
    f_update_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP, -- 更新时间
    PRIMARY KEY (f_id)
);

ALTER TABLE tb_platform_account
    ADD COLUMN IF NOT EXISTS f_identity_binding varchar(32) NOT NULL DEFAULT 'unknown',
    ADD COLUMN IF NOT EXISTS f_identity_version integer NOT NULL DEFAULT 1,
    ADD COLUMN IF NOT EXISTS f_verified_external_identity varchar(255),
    ADD COLUMN IF NOT EXISTS f_auth_version integer NOT NULL DEFAULT 1,
    ADD COLUMN IF NOT EXISTS f_scopes_json text NOT NULL DEFAULT '[]',
    ADD COLUMN IF NOT EXISTS f_auth_expires_at timestamp,
    ADD COLUMN IF NOT EXISTS f_connection_verified_at timestamp,
    ADD COLUMN IF NOT EXISTS f_connection_valid_until timestamp,
    ADD COLUMN IF NOT EXISTS f_connection_strategy_key varchar(128),
    ADD COLUMN IF NOT EXISTS f_connection_binding_json text;

COMMENT ON TABLE tb_platform_account IS 'Workspace 内平台账号和授权状态表';
COMMENT ON COLUMN tb_platform_account.f_id IS '主键 ID';
COMMENT ON COLUMN tb_platform_account.f_workspace_id IS '工作空间 ID';
COMMENT ON COLUMN tb_platform_account.f_platform_key IS '平台标识';
COMMENT ON COLUMN tb_platform_account.f_account_name IS '平台账号名称';
COMMENT ON COLUMN tb_platform_account.f_display_name IS '展示名称';
COMMENT ON COLUMN tb_platform_account.f_external_account_id IS '外部平台账号 ID';
COMMENT ON COLUMN tb_platform_account.f_identity_binding IS '身份依据 unknown/userReported/providerVerified，不将历史配置视为平台验证';
COMMENT ON COLUMN tb_platform_account.f_identity_version IS '身份业务版本，身份或证据级别变化时递增';
COMMENT ON COLUMN tb_platform_account.f_verified_external_identity IS '平台核实的实际身份，用户表单不能写入，未知时为空';
COMMENT ON COLUMN tb_platform_account.f_auth_version IS '授权业务版本，身份、凭据或授权事实变化时递增';
COMMENT ON COLUMN tb_platform_account.f_scopes_json IS '服务端已核实的授权范围 JSON 数组，不能从场景需求自动补齐';
COMMENT ON COLUMN tb_platform_account.f_auth_expires_at IS '已核实授权的有效期，UTC，未知时为空';
COMMENT ON COLUMN tb_platform_account.f_connection_verified_at IS '实际接口凭据验证时间，UTC，不等于授权授予时间';
COMMENT ON COLUMN tb_platform_account.f_connection_valid_until IS '本次接口凭据有效截止时间，UTC，不等于外部授权期限';
COMMENT ON COLUMN tb_platform_account.f_connection_strategy_key IS '服务端连接策略引用，可空，不是 URL 或秘密';
COMMENT ON COLUMN tb_platform_account.f_connection_binding_json IS '服务端冻结的原协议绑定，无秘密，fixed 历史可空';
COMMENT ON COLUMN tb_platform_account.f_author_name IS '默认作者署名';
COMMENT ON COLUMN tb_platform_account.f_auth_status IS '连接与授权状态；credential_verified 仅证明接口凭据，authorized 另有已核实授权证据';
COMMENT ON COLUMN tb_platform_account.f_credential_ref IS '凭据引用标识';
COMMENT ON COLUMN tb_platform_account.f_last_auth_time IS '最近授权时间';
COMMENT ON COLUMN tb_platform_account.f_active IS '是否当前激活账号';
COMMENT ON COLUMN tb_platform_account.f_status IS '账号状态';
COMMENT ON COLUMN tb_platform_account.f_meta_json IS '扩展元数据 JSON';
COMMENT ON COLUMN tb_platform_account.f_create_user_id IS '创建用户 ID';
COMMENT ON COLUMN tb_platform_account.f_update_user_id IS '更新用户 ID';
COMMENT ON COLUMN tb_platform_account.f_refresh_time IS '刷新时间戳';
COMMENT ON COLUMN tb_platform_account.f_version IS '乐观锁版本号';
COMMENT ON COLUMN tb_platform_account.f_deleted IS '逻辑删除标记';
COMMENT ON COLUMN tb_platform_account.f_create_time IS '创建时间';
COMMENT ON COLUMN tb_platform_account.f_update_time IS '更新时间';


CREATE TABLE IF NOT EXISTS tb_account_profile (
    f_id bigint NOT NULL, -- 主键 ID
    f_workspace_id bigint NOT NULL, -- 工作空间 ID
    f_platform_account_id bigint NOT NULL, -- 平台账号 ID
    f_profile_version integer NOT NULL DEFAULT 1,
    f_profile_schema_version integer NOT NULL DEFAULT 1,
    f_profile_source varchar(32) NOT NULL DEFAULT 'legacy',
    f_language_tag varchar(64) NOT NULL DEFAULT '',
    f_ip_positioning text, -- IP 定位
    f_domain varchar(128), -- 领域
    f_content_columns_json text DEFAULT '[]', -- 主题方向 JSON
    f_target_audience text, -- 目标读者
    f_persona varchar(128), -- 写作人格
    f_writing_style text, -- 写作风格说明
    f_visual_style text, -- 视觉风格
    f_constraint_json text DEFAULT '{}', -- 表达约束 JSON
    f_meta_json text DEFAULT '{}', -- 扩展元数据 JSON
    f_create_user_id bigint DEFAULT 0, -- 创建用户 ID
    f_update_user_id bigint DEFAULT 0, -- 更新用户 ID
    f_refresh_time bigint NOT NULL DEFAULT 0, -- 刷新时间戳
    f_version bigint NOT NULL DEFAULT 0, -- 乐观锁版本号
    f_deleted smallint NOT NULL DEFAULT 0, -- 逻辑删除标记
    f_create_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP, -- 创建时间
    f_update_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP, -- 更新时间
    PRIMARY KEY (f_id)
);

ALTER TABLE tb_account_profile
    ADD COLUMN IF NOT EXISTS f_profile_version integer NOT NULL DEFAULT 1,
    ADD COLUMN IF NOT EXISTS f_profile_schema_version integer NOT NULL DEFAULT 1,
    ADD COLUMN IF NOT EXISTS f_profile_source varchar(32) NOT NULL DEFAULT 'legacy',
    ADD COLUMN IF NOT EXISTS f_language_tag varchar(64) NOT NULL DEFAULT '';

COMMENT ON TABLE tb_account_profile IS '平台账号定位、受众、栏目和表达风格表';
COMMENT ON COLUMN tb_account_profile.f_id IS '主键 ID';
COMMENT ON COLUMN tb_account_profile.f_workspace_id IS '工作空间 ID';
COMMENT ON COLUMN tb_account_profile.f_platform_account_id IS '平台账号 ID';
COMMENT ON COLUMN tb_account_profile.f_profile_version IS '画像业务版本；冻结 Brief 保存对应版本及值，画像表不是历史版本表';
COMMENT ON COLUMN tb_account_profile.f_profile_schema_version IS '画像格式版本，独立于 CAS 与画像业务版本';
COMMENT ON COLUMN tb_account_profile.f_profile_source IS '画像来源 legacy/userConfirmed，迁移不伪造用户新确认';
COMMENT ON COLUMN tb_account_profile.f_language_tag IS 'BCP 47 语言偏好，可空，不自动推断受众语言';
COMMENT ON COLUMN tb_account_profile.f_ip_positioning IS 'IP 定位';
COMMENT ON COLUMN tb_account_profile.f_domain IS '领域';
COMMENT ON COLUMN tb_account_profile.f_content_columns_json IS '主题方向 JSON';
COMMENT ON COLUMN tb_account_profile.f_target_audience IS '目标读者';
COMMENT ON COLUMN tb_account_profile.f_persona IS '写作人格';
COMMENT ON COLUMN tb_account_profile.f_writing_style IS '写作风格说明';
COMMENT ON COLUMN tb_account_profile.f_visual_style IS '视觉风格';
COMMENT ON COLUMN tb_account_profile.f_constraint_json IS '表达约束 JSON';
COMMENT ON COLUMN tb_account_profile.f_meta_json IS '扩展元数据 JSON';
COMMENT ON COLUMN tb_account_profile.f_create_user_id IS '创建用户 ID';
COMMENT ON COLUMN tb_account_profile.f_update_user_id IS '更新用户 ID';
COMMENT ON COLUMN tb_account_profile.f_refresh_time IS '刷新时间戳';
COMMENT ON COLUMN tb_account_profile.f_version IS '乐观锁版本号';
COMMENT ON COLUMN tb_account_profile.f_deleted IS '逻辑删除标记';
COMMENT ON COLUMN tb_account_profile.f_create_time IS '创建时间';
COMMENT ON COLUMN tb_account_profile.f_update_time IS '更新时间';


CREATE TABLE IF NOT EXISTS tb_publish_preference (
    f_id bigint NOT NULL, -- 主键 ID
    f_workspace_id bigint NOT NULL, -- 工作空间 ID
    f_platform_account_id bigint NOT NULL, -- 平台账号 ID
    f_publish_mode varchar(64) DEFAULT 'wechat_draft', -- 发布模式
    f_frequency_rule varchar(128), -- 发布频率规则
    f_auto_publish_enabled boolean NOT NULL DEFAULT false, -- 是否启用自动发布
    f_require_confirmation boolean NOT NULL DEFAULT true, -- 是否需要确认
    f_risk_rule_json text DEFAULT '{}', -- 风险规则 JSON
    f_time_window_json text DEFAULT '{}', -- 发布时间窗口 JSON
    f_meta_json text DEFAULT '{}', -- 扩展元数据 JSON
    f_create_user_id bigint DEFAULT 0, -- 创建用户 ID
    f_update_user_id bigint DEFAULT 0, -- 更新用户 ID
    f_refresh_time bigint NOT NULL DEFAULT 0, -- 刷新时间戳
    f_version bigint NOT NULL DEFAULT 0, -- 乐观锁版本号
    f_deleted smallint NOT NULL DEFAULT 0, -- 逻辑删除标记
    f_create_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP, -- 创建时间
    f_update_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP, -- 更新时间
    PRIMARY KEY (f_id)
);

COMMENT ON TABLE tb_publish_preference IS '平台账号发布偏好、确认策略和风控规则表';
COMMENT ON COLUMN tb_publish_preference.f_id IS '主键 ID';
COMMENT ON COLUMN tb_publish_preference.f_workspace_id IS '工作空间 ID';
COMMENT ON COLUMN tb_publish_preference.f_platform_account_id IS '平台账号 ID';
COMMENT ON COLUMN tb_publish_preference.f_publish_mode IS '发布模式';
COMMENT ON COLUMN tb_publish_preference.f_frequency_rule IS '发布频率规则';
COMMENT ON COLUMN tb_publish_preference.f_auto_publish_enabled IS '是否启用自动发布';
COMMENT ON COLUMN tb_publish_preference.f_require_confirmation IS '是否需要确认';
COMMENT ON COLUMN tb_publish_preference.f_risk_rule_json IS '风险规则 JSON';
COMMENT ON COLUMN tb_publish_preference.f_time_window_json IS '发布时间窗口 JSON';
COMMENT ON COLUMN tb_publish_preference.f_meta_json IS '扩展元数据 JSON';
COMMENT ON COLUMN tb_publish_preference.f_create_user_id IS '创建用户 ID';
COMMENT ON COLUMN tb_publish_preference.f_update_user_id IS '更新用户 ID';
COMMENT ON COLUMN tb_publish_preference.f_refresh_time IS '刷新时间戳';
COMMENT ON COLUMN tb_publish_preference.f_version IS '乐观锁版本号';
COMMENT ON COLUMN tb_publish_preference.f_deleted IS '逻辑删除标记';
COMMENT ON COLUMN tb_publish_preference.f_create_time IS '创建时间';
COMMENT ON COLUMN tb_publish_preference.f_update_time IS '更新时间';


CREATE TABLE IF NOT EXISTS tb_workspace_credential (
    f_id bigint NOT NULL, -- 主键 ID
    f_workspace_id bigint NOT NULL, -- 工作空间 ID
    f_credential_ref varchar(255) NOT NULL, -- 凭据引用标识
    f_credential_type varchar(64), -- 凭据类型
    f_credential_name varchar(255), -- 凭据名称
    f_secret_value text, -- 认证加密密文，历史明文只允许显式迁移
    f_platform_account_id bigint, -- 账号绑定；历史未迁移时可空
    f_cipher_format varchar(32) NOT NULL DEFAULT 'legacy_plaintext', -- 存储协议，不靠正文前缀猜测
    f_key_id varchar(64), -- 非秘密密钥版本标识
    f_last_maintenance_command_id bigint DEFAULT 0, -- 最近成功存储维护 Command
    f_status varchar(32) DEFAULT 'active', -- 凭据状态
    f_meta_json text DEFAULT '{}', -- 扩展元数据 JSON
    f_create_user_id bigint DEFAULT 0, -- 创建用户 ID
    f_update_user_id bigint DEFAULT 0, -- 更新用户 ID
    f_refresh_time bigint NOT NULL DEFAULT 0, -- 刷新时间戳
    f_version bigint NOT NULL DEFAULT 0, -- 乐观锁版本号
    f_deleted smallint NOT NULL DEFAULT 0, -- 逻辑删除标记
    f_create_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP, -- 创建时间
    f_update_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP, -- 更新时间
    PRIMARY KEY (f_id)
);

ALTER TABLE tb_workspace_credential
    ADD COLUMN IF NOT EXISTS f_platform_account_id bigint,
    ADD COLUMN IF NOT EXISTS f_cipher_format varchar(32) NOT NULL DEFAULT 'legacy_plaintext',
    ADD COLUMN IF NOT EXISTS f_key_id varchar(64),
    ADD COLUMN IF NOT EXISTS f_last_maintenance_command_id bigint DEFAULT 0;

COMMENT ON TABLE tb_workspace_credential IS 'Workspace 内第三方凭据引用和状态表';
COMMENT ON COLUMN tb_workspace_credential.f_id IS '主键 ID';
COMMENT ON COLUMN tb_workspace_credential.f_workspace_id IS '工作空间 ID';
COMMENT ON COLUMN tb_workspace_credential.f_credential_ref IS '凭据引用标识';
COMMENT ON COLUMN tb_workspace_credential.f_credential_type IS '凭据类型';
COMMENT ON COLUMN tb_workspace_credential.f_credential_name IS '凭据名称';
COMMENT ON COLUMN tb_workspace_credential.f_secret_value IS '认证加密密文；legacy_plaintext 只允许显式确认迁移，不参与发送读取';
COMMENT ON COLUMN tb_workspace_credential.f_platform_account_id IS '绑定的平台账号 ID，参与认证加密上下文；历史迁移前可空';
COMMENT ON COLUMN tb_workspace_credential.f_cipher_format IS '存储协议：legacy_plaintext 或 aes256_gcm_v1；未知协议拒绝读取';
COMMENT ON COLUMN tb_workspace_credential.f_key_id IS '部署密钥版本标识，不存储加密密钥本身';
COMMENT ON COLUMN tb_workspace_credential.f_last_maintenance_command_id IS '最近成功的迁移或轮换 Command ID，供重试回查，不代表外部授权';
COMMENT ON COLUMN tb_workspace_credential.f_status IS '凭据状态';
COMMENT ON COLUMN tb_workspace_credential.f_meta_json IS '扩展元数据 JSON';
COMMENT ON COLUMN tb_workspace_credential.f_create_user_id IS '创建用户 ID';
COMMENT ON COLUMN tb_workspace_credential.f_update_user_id IS '更新用户 ID';
COMMENT ON COLUMN tb_workspace_credential.f_refresh_time IS '刷新时间戳';
COMMENT ON COLUMN tb_workspace_credential.f_version IS '乐观锁版本号';
COMMENT ON COLUMN tb_workspace_credential.f_deleted IS '逻辑删除标记';
COMMENT ON COLUMN tb_workspace_credential.f_create_time IS '创建时间';
COMMENT ON COLUMN tb_workspace_credential.f_update_time IS '更新时间';


CREATE INDEX IF NOT EXISTS idx_tb_platform_account_workspace ON tb_platform_account (f_workspace_id, f_active, f_status, f_deleted);

CREATE INDEX IF NOT EXISTS idx_tb_account_profile_workspace_account ON tb_account_profile (f_workspace_id, f_platform_account_id, f_deleted);

CREATE INDEX IF NOT EXISTS idx_tb_publish_preference_workspace_account ON tb_publish_preference (f_workspace_id, f_platform_account_id, f_deleted);

CREATE UNIQUE INDEX IF NOT EXISTS ux_tb_workspace_credential_ref ON tb_workspace_credential (f_workspace_id, f_credential_ref) WHERE f_deleted = 0;
CREATE INDEX IF NOT EXISTS idx_tb_workspace_credential_key
    ON tb_workspace_credential (f_key_id, f_workspace_id, f_id) WHERE f_deleted = 0;

-- 账号选择器的物理分页和平台聚合；旧库升级前先按开发计划确认目标环境。
CREATE INDEX IF NOT EXISTS idx_tb_platform_account_workspace_page
    ON tb_platform_account (f_workspace_id, f_status, f_id DESC) WHERE f_deleted = 0;
CREATE INDEX IF NOT EXISTS idx_tb_platform_account_workspace_platform_page
    ON tb_platform_account (f_workspace_id, f_platform_key, f_status, f_id DESC) WHERE f_deleted = 0;
CREATE INDEX IF NOT EXISTS idx_tb_account_profile_workspace_domain_account
    ON tb_account_profile (f_workspace_id, f_domain, f_platform_account_id) WHERE f_deleted = 0;
CREATE UNIQUE INDEX IF NOT EXISTS ux_tb_account_verified_identity
    ON tb_platform_account (f_workspace_id, f_platform_key, f_verified_external_identity)
    WHERE f_deleted = 0 AND f_status = 'active' AND f_identity_binding = 'providerVerified'
      AND f_verified_external_identity IS NOT NULL;
CREATE UNIQUE INDEX IF NOT EXISTS ux_tb_account_profile_workspace_account
    ON tb_account_profile (f_workspace_id, f_platform_account_id) WHERE f_deleted = 0;
CREATE UNIQUE INDEX IF NOT EXISTS ux_tb_publish_preference_workspace_account
    ON tb_publish_preference (f_workspace_id, f_platform_account_id) WHERE f_deleted = 0;

-- 正式规则激活需要独立的扩大账号范围与执行集群部署批准；历史事件不得自动补批准。
COMMENT ON COLUMN tb_platform_rule_transition.f_production_approval_id IS '真实平台激活/回滚消费的正式上线批准；测试或历史事件为 NULL';
CREATE TABLE IF NOT EXISTS tb_platform_production_approval (
    f_id bigint PRIMARY KEY,
    f_workspace_id bigint NOT NULL,
    f_scene_key varchar(128) NOT NULL,
    f_rule_bundle_id bigint NOT NULL,
    f_rule_hash varchar(64) NOT NULL,
    f_rule_version bigint NOT NULL,
    f_scene_version bigint NOT NULL,
    f_verification_id bigint NOT NULL,
    f_adapter_version integer NOT NULL,
    f_artifact_id bigint NOT NULL,
    f_artifact_hash varchar(64) NOT NULL,
    f_artifact_uploader_id bigint NOT NULL,
    f_account_coverage_note varchar(1000) NOT NULL,
    f_worker_deployment_note varchar(1000) NOT NULL,
    f_valid_until_utc timestamp NOT NULL,
    f_request_id varchar(36) NOT NULL,
    f_input_hash varchar(64) NOT NULL,
    f_reason varchar(500) NOT NULL,
    f_create_user_id bigint NOT NULL,
    f_refresh_time bigint NOT NULL DEFAULT 0,
    f_version bigint NOT NULL DEFAULT 0,
    f_deleted smallint NOT NULL DEFAULT 0,
    f_create_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
    f_update_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP
);
COMMENT ON TABLE tb_platform_production_approval IS '独立人工签署全部兼容且各自授权账号的正式开放范围，不替代供应商事实';
COMMENT ON COLUMN tb_platform_production_approval.f_workspace_id IS '原件及单账号验证的受控空间；不授予跨空间读取权';
COMMENT ON COLUMN tb_platform_production_approval.f_artifact_id IS '另一管理员提交的私有覆盖/部署原件';
COMMENT ON COLUMN tb_platform_production_approval.f_account_coverage_note IS '实际核对的账号/应用/授权类别样本与范围限制';
COMMENT ON COLUMN tb_platform_production_approval.f_worker_deployment_note IS '集群部署、容量、滚动兼容和回退证据；本地注册不等于全部 Worker 已部署';
COMMENT ON COLUMN tb_platform_production_approval.f_valid_until_utc IS '批准使用截止 UTC；不追溯撤销已完成上线';
COMMENT ON COLUMN tb_platform_production_approval.f_rule_version IS '批准待激活/回滚规则的原 CAS，下一轮回滚须重新批准';
CREATE UNIQUE INDEX IF NOT EXISTS ux_tb_platform_production_approval_request
    ON tb_platform_production_approval (f_create_user_id, f_request_id);
CREATE INDEX IF NOT EXISTS idx_tb_platform_production_approval_scope
    ON tb_platform_production_approval (f_workspace_id, f_scene_key, f_rule_bundle_id, f_id DESC) WHERE f_deleted = 0;

COMMIT;
